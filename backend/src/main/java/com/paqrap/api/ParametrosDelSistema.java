package com.paqrap.api;

import com.paqrap.api.ParametrosVistas.AveriaVista;
import com.paqrap.api.ParametrosVistas.MapaVista;
import com.paqrap.api.ParametrosVistas.ParametrosVista;
import com.paqrap.api.ParametrosVistas.UmbralVista;
import com.paqrap.modelo.Ciudad;
import com.paqrap.modelo.ConfiguracionAverias;
import com.paqrap.modelo.ReglaAveria;
import com.paqrap.modelo.TipoAveria;
import jakarta.annotation.PostConstruct;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Parámetros del sistema que antes estaban fijos en el código y ahora viven en MySQL
 * ({@code database/parametros_sistema.sql}): dimensiones del mapa, rangos del semáforo y
 * atributos de las averías tipo 1, 2 y 3. Cada fila guarda su valor actual y su valor por defecto,
 * así que "restablecer" nunca pierde el valor original del caso.
 *
 * Solo toca {@code parametro_mapa}, {@code umbral_semaforo} y {@code tipo_averia} (UPDATE; las filas
 * las crea el script). Las averías se cargan en {@link ConfiguracionAverias} al arrancar y al editar,
 * y cada avería nueva toma la regla vigente en ese momento. El mapa también se aplica en caliente:
 * apenas se confirma la base, {@link Ciudad#establecer} cambia la retícula y la operación día a día,
 * las validaciones y las corridas nuevas la usan en su siguiente consulta, sin reiniciar el servidor.
 * Reducirlo se rechaza si dejaría fuera datos guardados o unidades y pedidos de las corridas vivas.
 */
@Service
@Profile("mysql")
final class ParametrosDelSistema {
    static final Set<String> TIPOS_DE_SEMAFORO = Set.of("CARGA", "STOCK");

    private static final Logger LOG = LoggerFactory.getLogger(ParametrosDelSistema.class);
    private static final String SCRIPT = "database/parametros_sistema.sql";

    private final DataSource dataSource;
    private final ObjectProvider<EjecucionesService> ejecuciones;

    @Autowired
    ParametrosDelSistema(DataSource dataSource, ObjectProvider<EjecucionesService> ejecuciones) {
        this.dataSource = dataSource;
        this.ejecuciones = ejecuciones;
    }

    /** Sin corridas que consultar (pruebas de la base). */
    ParametrosDelSistema(DataSource dataSource) {
        this(dataSource, null);
    }

    /** Las averías y el mapa se leen al arrancar; si faltan las tablas se sigue con los valores del caso. */
    @PostConstruct
    void cargarAveriasAlArrancar() {
        try (Connection c = dataSource.getConnection()) {
            aplicarAverias(leerAverias(c));
            LOG.info("Atributos de averías cargados desde la base.");
            if (System.getProperty(DimensionesDelMapaAlArrancar.ANCHO) == null
                    && System.getProperty(DimensionesDelMapaAlArrancar.ALTO) == null) {
                MapaVista mapa = leerMapa(c);
                Ciudad.establecer(mapa.anchoKm(), mapa.altoKm());
            }
        } catch (SQLException | RuntimeException e) {
            LOG.warn("No se pudieron leer los parámetros de averías ({}); se usan los valores del caso. "
                    + "¿Se ejecutó {}?", e.getMessage(), SCRIPT);
        }
    }

    // ---------------------------------------------------------------- consulta

    ParametrosVista ver() {
        try (Connection c = dataSource.getConnection()) {
            return vista(c);
        } catch (SQLException e) {
            throw traducir(e, "consultar los parámetros");
        }
    }

    private ParametrosVista vista(Connection c) throws SQLException {
        return new ParametrosVista(true, "MYSQL", leerMapa(c), leerUmbrales(c),
                leerAverias(c).values().stream().map(FilaAveria::vista).toList());
    }

    // -------------------------------------------------------------------- mapa

    synchronized ParametrosVista actualizarMapa(int ancho, int alto) {
        if (ancho < 1 || ancho > Ciudad.LADO_MAXIMO_KM || alto < 1 || alto > Ciudad.LADO_MAXIMO_KM) {
            throw invalido("Cada lado del mapa debe estar entre 1 y " + Ciudad.LADO_MAXIMO_KM + " km.");
        }
        verificarQueNoQuedenUnidadesFuera(ancho, alto);
        ParametrosVista resultado = enTransaccion("guardar las dimensiones del mapa", c -> {
            int[] maximo = coordenadasMaximas(c);
            if (ancho < maximo[0] || alto < maximo[1]) {
                throw new ApiException(HttpStatus.CONFLICT, "MAPA_MENOR_QUE_LOS_DATOS",
                        "Hay ubicaciones cargadas hasta x=" + maximo[0] + ", y=" + maximo[1]
                                + "; el mapa no puede ser menor que " + maximo[0] + " × " + maximo[1]
                                + " km. Elimine esos datos antes de reducirlo.");
            }
            try (PreparedStatement s = c.prepareStatement(
                    "UPDATE parametro_mapa SET ancho_km = ?, alto_km = ? WHERE id = 1")) {
                s.setInt(1, ancho);
                s.setInt(2, alto);
                s.executeUpdate();
            }
            return vista(c);
        });
        // Confirmada la base, el mapa rige de inmediato; el enrutador de la operación día a día lo
        // adopta en su siguiente consulta.
        aplicarMapa(resultado.mapa());
        return ver(); // se relee: la vista armada dentro de la transacción aún mostraba el mapa anterior en uso
    }

    /** Un mapa menor no puede dejar fuera a una unidad ni a un pedido de una corrida que sigue viva. */
    private void verificarQueNoQuedenUnidadesFuera(int ancho, int alto) {
        EjecucionesService servicio = ejecuciones == null ? null : ejecuciones.getIfAvailable();
        if (servicio == null) return;
        int[] vivo = servicio.coordenadasMaximasEnCurso();
        if (ancho < vivo[0] || alto < vivo[1]) {
            throw new ApiException(HttpStatus.CONFLICT, "MAPA_MENOR_QUE_LAS_UNIDADES",
                    "Hay unidades o pedidos en curso hasta x=" + vivo[0] + ", y=" + vivo[1]
                            + "; el mapa no puede ser menor que " + vivo[0] + " × " + vivo[1]
                            + " km mientras estén ahí. Cancele esas corridas o espere a que terminen.");
        }
    }

    private static void aplicarMapa(MapaVista guardado) {
        if (Ciudad.establecer(guardado.anchoKm(), guardado.altoKm())) {
            LOG.info("Mapa aplicado en caliente: {} × {} km.", guardado.anchoKm(), guardado.altoKm());
        }
    }

    private MapaVista leerMapa(Connection c) throws SQLException {
        try (Statement s = c.createStatement();
             ResultSet f = s.executeQuery("SELECT ancho_km, alto_km, defecto_ancho_km, defecto_alto_km "
                     + "FROM parametro_mapa WHERE id = 1")) {
            if (!f.next()) throw faltaLaFila("parametro_mapa");
            int ancho = f.getInt(1);
            int alto = f.getInt(2);
            int[] minimo = coordenadasMaximas(c);
            EjecucionesService servicio = ejecuciones == null ? null : ejecuciones.getIfAvailable();
            if (servicio != null) {
                int[] vivo = servicio.coordenadasMaximasEnCurso();
                minimo = new int[] {Math.max(minimo[0], vivo[0]), Math.max(minimo[1], vivo[1])};
            }
            Ciudad.Dimensiones enUso = Ciudad.dimensiones();
            return new MapaVista(ancho, alto, enUso.ancho(), enUso.alto(), f.getInt(3), f.getInt(4),
                    Math.max(1, minimo[0]), Math.max(1, minimo[1]), Ciudad.LADO_MAXIMO_KM);
        }
    }

    /** Coordenadas x e y más lejanas entre las ubicaciones guardadas (0 si no hay ninguna). */
    private static int[] coordenadasMaximas(Connection c) throws SQLException {
        try (Statement s = c.createStatement();
             ResultSet f = s.executeQuery("SELECT COALESCE(MAX(x), 0), COALESCE(MAX(y), 0) FROM ubicacion")) {
            f.next();
            return new int[] {f.getInt(1), f.getInt(2)};
        }
    }

    // ---------------------------------------------------------------- semáforo

    synchronized ParametrosVista actualizarSemaforo(String tipo, int bajo, int alto) {
        String clave = tipoDeSemaforo(tipo);
        if (bajo < 1 || bajo >= alto || alto > 99) {
            throw invalido("Los cortes deben cumplir 1 ≤ corte bajo < corte alto ≤ 99 (en %).");
        }
        return enTransaccion("guardar los rangos del semáforo", c -> {
            try (PreparedStatement s = c.prepareStatement(
                    "UPDATE umbral_semaforo SET corte_bajo = ?, corte_alto = ? WHERE tipo = ?")) {
                s.setInt(1, bajo);
                s.setInt(2, alto);
                s.setString(3, clave);
                s.executeUpdate();
            }
            return vista(c);
        });
    }

    static String tipoDeSemaforo(String tipo) {
        String clave = tipo == null ? "" : tipo.trim().toUpperCase(java.util.Locale.ROOT);
        if (!TIPOS_DE_SEMAFORO.contains(clave)) {
            throw new ApiException(HttpStatus.NOT_FOUND, "PARAMETRO_DESCONOCIDO",
                    "El semáforo solo tiene los indicadores CARGA y STOCK.");
        }
        return clave;
    }

    private List<UmbralVista> leerUmbrales(Connection c) throws SQLException {
        List<UmbralVista> lista = new ArrayList<>();
        try (Statement s = c.createStatement();
             ResultSet f = s.executeQuery("SELECT tipo, corte_bajo, corte_alto, defecto_bajo, defecto_alto "
                     + "FROM umbral_semaforo ORDER BY tipo")) {
            while (f.next()) {
                lista.add(new UmbralVista(f.getString(1), f.getInt(2), f.getInt(3), f.getInt(4), f.getInt(5)));
            }
        }
        if (lista.size() < TIPOS_DE_SEMAFORO.size()) throw faltaLaFila("umbral_semaforo");
        return lista;
    }

    // ----------------------------------------------------------------- averías

    synchronized ParametrosVista actualizarAveria(String codigo, int permanenciaMinutos,
                                                  boolean regresaAlCentral, Integer diasTaller,
                                                  Integer horaReingreso) {
        TipoAveria tipo = tipoDeAveria(codigo);
        ReglaAveria regla;
        try {
            if (tipo.usaTaller() && (diasTaller == null || horaReingreso == null)) {
                throw new IllegalArgumentException("Indique los días de taller y la hora de reingreso.");
            }
            regla = new ReglaAveria(Duration.ofMinutes(permanenciaMinutos), regresaAlCentral,
                    tipo.usaTaller() ? diasTaller : 0, tipo.usaTaller() ? horaReingreso : 0);
            ConfiguracionAverias.validar(tipo, regla);
        } catch (IllegalArgumentException e) {
            throw invalido(e.getMessage());
        }
        ParametrosVista resultado = enTransaccion("guardar los atributos de la avería", c -> {
            try (PreparedStatement s = c.prepareStatement(
                    "UPDATE tipo_averia SET permanencia_minutos = ?, regresa_al_central = ?, "
                            + "dias_taller = ?, hora_reingreso = ? WHERE codigo = ?")) {
                s.setInt(1, permanenciaMinutos);
                s.setBoolean(2, regresaAlCentral);
                if (tipo.usaTaller()) {
                    s.setInt(3, regla.diasTaller());
                    s.setInt(4, regla.horaReingreso());
                } else {
                    s.setNull(3, java.sql.Types.TINYINT);
                    s.setNull(4, java.sql.Types.TINYINT);
                }
                s.setString(5, tipo.name());
                s.executeUpdate();
            }
            return vista(c);
        });
        // Tras confirmar la base: las averías que se registren desde ahora usan la regla nueva.
        ConfiguracionAverias.establecer(tipo, regla);
        return resultado;
    }

    static TipoAveria tipoDeAveria(String codigo) {
        try {
            return TipoAveria.valueOf(codigo == null ? "" : codigo.trim().toUpperCase(java.util.Locale.ROOT));
        } catch (IllegalArgumentException e) {
            throw new ApiException(HttpStatus.NOT_FOUND, "PARAMETRO_DESCONOCIDO",
                    "Tipo de avería desconocido; use TIPO_1, TIPO_2 o TIPO_3.");
        }
    }

    /** Fila leída de {@code tipo_averia}: la vista para la pantalla y la regla vigente. */
    private record FilaAveria(TipoAveria tipo, AveriaVista vista, ReglaAveria regla) { }

    private Map<TipoAveria, FilaAveria> leerAverias(Connection c) throws SQLException {
        Map<TipoAveria, FilaAveria> filas = new EnumMap<>(TipoAveria.class);
        try (Statement s = c.createStatement();
             ResultSet f = s.executeQuery("SELECT codigo, descripcion, permanencia_minutos, regresa_al_central, "
                     + "dias_taller, hora_reingreso, defecto_permanencia_minutos, defecto_regresa_al_central, "
                     + "defecto_dias_taller, defecto_hora_reingreso FROM tipo_averia ORDER BY codigo")) {
            while (f.next()) {
                TipoAveria tipo = TipoAveria.valueOf(f.getString("codigo"));
                Integer dias = enteroONulo(f, "dias_taller");
                Integer hora = enteroONulo(f, "hora_reingreso");
                int permanencia = f.getInt("permanencia_minutos");
                boolean regresa = f.getBoolean("regresa_al_central");
                ReglaAveria regla = new ReglaAveria(Duration.ofMinutes(permanencia), regresa,
                        dias == null ? 0 : dias, hora == null ? 0 : hora);
                AveriaVista vista = new AveriaVista(tipo.name(), f.getString("descripcion"), tipo.usaTaller(),
                        permanencia, regresa, dias, hora, f.getInt("defecto_permanencia_minutos"),
                        f.getBoolean("defecto_regresa_al_central"),
                        enteroONulo(f, "defecto_dias_taller"), enteroONulo(f, "defecto_hora_reingreso"));
                filas.put(tipo, new FilaAveria(tipo, vista, regla));
            }
        }
        if (filas.size() < TipoAveria.values().length) throw faltaLaFila("tipo_averia");
        return filas;
    }

    private static Integer enteroONulo(ResultSet f, String columna) throws SQLException {
        int valor = f.getInt(columna);
        return f.wasNull() ? null : valor;
    }

    private static void aplicarAverias(Map<TipoAveria, FilaAveria> filas) {
        filas.values().forEach(fila -> ConfiguracionAverias.establecer(fila.tipo(), fila.regla()));
    }

    // -------------------------------------------------------------- restablecer

    /** @param que {@code mapa}, {@code semaforo}, {@code averias} o {@code todo} */
    synchronized ParametrosVista restablecer(String que) {
        String parte = que == null || que.isBlank() ? "todo" : que.trim().toLowerCase(java.util.Locale.ROOT);
        if (!Set.of("mapa", "semaforo", "averias", "todo").contains(parte)) {
            throw invalido("Indique qué restablecer: mapa, semaforo, averias o todo.");
        }
        if (parte.equals("mapa") || parte.equals("todo")) {
            verificarQueNoQuedenUnidadesFuera(Ciudad.ANCHO_POR_DEFECTO_KM, Ciudad.ALTO_POR_DEFECTO_KM);
        }
        ParametrosVista resultado = enTransaccion("restablecer los valores por defecto", c -> {
            try (Statement s = c.createStatement()) {
                if (parte.equals("mapa") || parte.equals("todo")) {
                    s.executeUpdate("UPDATE parametro_mapa SET ancho_km = defecto_ancho_km, "
                            + "alto_km = defecto_alto_km WHERE id = 1");
                }
                if (parte.equals("semaforo") || parte.equals("todo")) {
                    s.executeUpdate("UPDATE umbral_semaforo SET corte_bajo = defecto_bajo, "
                            + "corte_alto = defecto_alto");
                }
                if (parte.equals("averias") || parte.equals("todo")) {
                    s.executeUpdate("UPDATE tipo_averia SET permanencia_minutos = defecto_permanencia_minutos, "
                            + "regresa_al_central = defecto_regresa_al_central, "
                            + "dias_taller = defecto_dias_taller, hora_reingreso = defecto_hora_reingreso");
                }
            }
            if (parte.equals("mapa") || parte.equals("todo")) {
                // El valor por defecto nunca puede dejar fuera datos que ya estaban dentro del mapa guardado.
                int[] maximo = coordenadasMaximas(c);
                try (Statement s = c.createStatement();
                     ResultSet f = s.executeQuery("SELECT defecto_ancho_km, defecto_alto_km FROM parametro_mapa WHERE id = 1")) {
                    if (f.next() && (f.getInt(1) < maximo[0] || f.getInt(2) < maximo[1])) {
                        throw new ApiException(HttpStatus.CONFLICT, "MAPA_MENOR_QUE_LOS_DATOS",
                                "Hay ubicaciones cargadas hasta x=" + maximo[0] + ", y=" + maximo[1]
                                        + ", fuera del mapa por defecto. Elimine esos datos antes de restablecerlo.");
                    }
                }
            }
            return vista(c);
        });
        if (parte.equals("mapa") || parte.equals("todo")) {
            aplicarMapa(resultado.mapa());
            resultado = ver();
        }
        if (parte.equals("averias") || parte.equals("todo")) {
            try (Connection c = dataSource.getConnection()) {
                aplicarAverias(leerAverias(c));
            } catch (SQLException e) {
                throw traducir(e, "aplicar las averías restablecidas");
            }
        }
        return resultado;
    }

    // ----------------------------------------------------------------- utilería

    private static ApiException invalido(String mensaje) {
        return new ApiException(HttpStatus.BAD_REQUEST, "PARAMETRO_INVALIDO", mensaje);
    }

    private static SQLException faltaLaFila(String tabla) {
        return new SQLException("La tabla " + tabla + " no tiene sus filas por defecto.", "02000", 1146);
    }

    @FunctionalInterface
    private interface Trabajo<T> {
        T ejecutar(Connection c) throws SQLException;
    }

    private <T> T enTransaccion(String accion, Trabajo<T> trabajo) {
        try (Connection c = dataSource.getConnection()) {
            boolean automatico = c.getAutoCommit();
            c.setAutoCommit(false);
            try {
                T resultado = trabajo.ejecutar(c);
                c.commit();
                return resultado;
            } catch (SQLException | RuntimeException e) {
                try { c.rollback(); } catch (SQLException r) { e.addSuppressed(r); }
                throw e;
            } finally {
                try { c.setAutoCommit(automatico); } catch (SQLException ignorada) { /* conexión ya cerrada */ }
            }
        } catch (SQLException e) {
            throw traducir(e, accion);
        }
    }

    static ApiException traducir(SQLException e, String accion) {
        LOG.error("Falló la base de datos al {}", accion, e);
        int codigo = e.getErrorCode();
        if (codigo == 1146 || codigo == 1051 || "42S02".equals(e.getSQLState())) {
            return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PARAMETROS_SIN_TABLAS",
                    "Faltan las tablas de parámetros en la base. Un administrador debe ejecutar "
                            + SCRIPT + ".");
        }
        if (codigo == 1142 || codigo == 1143 || codigo == 1044 || codigo == 1227) {
            return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "BASE_SIN_PERMISO_ESCRITURA",
                    "El usuario de la aplicación no puede modificar los parámetros. Un administrador "
                            + "debe ejecutar " + SCRIPT + " (incluye los permisos).");
        }
        if (codigo == 3819) { // CHECK de la tabla incumplido: ningún valor válido llega aquí
            return invalido("El valor indicado no cumple las reglas de la base de datos.");
        }
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "BASE_NO_DISPONIBLE",
                "No se pudo " + accion + ": la base de datos no respondió como se esperaba.");
    }
}
