package com.paqrap.api;

import com.paqrap.api.ApiModels.ArchivoBaseVista;
import com.paqrap.api.ApiModels.CargaBaseVista;
import com.paqrap.api.ApiModels.EstadoBaseVista;
import com.paqrap.api.ApiModels.LineaRechazadaVista;
import com.paqrap.api.ApiModels.VaciadoBaseVista;
import com.paqrap.modelo.Ubicacion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLIntegrityConstraintViolationException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Escritura de las entradas del problema (ventas y bloqueos) en MySQL desde la pantalla de
 * carga masiva. Es la única clase del backend que modifica la base, y solo toca estas tablas:
 * {@code archivo_fuente}, {@code pedido}, {@code bloqueo}, {@code bloqueo_vertice},
 * {@code cliente} y {@code ubicacion} (más las tablas de corridas al vaciar).
 *
 * Cada operación es una única transacción: o queda completa o la base queda como estaba.
 * Un mes de ventas o de bloqueos se guarda siempre bajo el mismo nombre de archivo
 * ({@code ventas.AAAAMM.txt}, {@code bloqueo.AAMM.txt}), así que volver a cargar un mes lo
 * reemplaza en lugar de duplicarlo. El planificador no cambia: sigue leyendo la base con
 * {@link MysqlDatosService}, que no guarda copias y por eso ve de inmediato lo cargado.
 */
@Service
@Profile("mysql")
final class CargasEnBase {
    static final String VENTAS = "VENTAS";
    static final String BLOQUEOS = "BLOQUEOS";
    static final String MANTENIMIENTO = "MANTENIMIENTO";
    /** Texto exacto que la pantalla pide escribir para vaciar la base. */
    static final String CONFIRMACION = "ELIMINAR";

    private static final Logger LOG = LoggerFactory.getLogger(CargasEnBase.class);
    private static final int LOTE = 500;
    private static final int MAX_ERRORES_INFORMADOS = 50;

    /** Tablas de corridas, de la más dependiente a la menos: se vacían antes que las entradas. */
    private static final List<String> TABLAS_DE_CORRIDAS = List.of(
            "pedido_vencido", "entrega", "plan_pedido_no_asignado", "ruta_parada", "ruta",
            "medicion_planificacion", "plan", "resumen_dia", "resumen_simulacion", "averia",
            "pedido_parte", "ejecucion_almacen", "ejecucion_vehiculo", "ejecucion_tipo_vehiculo",
            "ejecucion_archivo", "ejecucion");

    private final DataSource dataSource;
    private final CargasDePedidos cargasEnMemoria;
    private final PedidosManuales manuales;

    CargasEnBase(DataSource dataSource, CargasDePedidos cargasEnMemoria, PedidosManuales manuales) {
        this.dataSource = dataSource;
        this.cargasEnMemoria = cargasEnMemoria;
        this.manuales = manuales;
    }

    // ---------------------------------------------------------------- consulta

    EstadoBaseVista estado() {
        try (Connection c = dataSource.getConnection()) {
            Map<Long, Resumen> pedidos = resumen(c,
                    "SELECT archivo_id, COUNT(*), MIN(registrado_en), MAX(registrado_en) "
                            + "FROM pedido GROUP BY archivo_id", false);
            Map<Long, Resumen> bloqueos = resumen(c,
                    "SELECT archivo_id, COUNT(*), MIN(inicio), MAX(fin) "
                            + "FROM bloqueo GROUP BY archivo_id", false);
            Map<Long, Resumen> mantenimiento = resumen(c,
                    "SELECT archivo_id, COUNT(*), MIN(fecha), MAX(fecha) "
                            + "FROM mantenimiento_programado GROUP BY archivo_id", true);
            List<ArchivoBaseVista> archivos = new ArrayList<>();
            try (PreparedStatement s = c.prepareStatement(
                    "SELECT id, tipo, nombre, periodo_inicio, periodo_fin FROM archivo_fuente "
                            + "ORDER BY periodo_inicio, tipo, nombre");
                 ResultSet filas = s.executeQuery()) {
                while (filas.next()) {
                    long id = filas.getLong("id");
                    String tipo = filas.getString("tipo");
                    Resumen r = (switch (tipo) {
                        case VENTAS -> pedidos;
                        case BLOQUEOS -> bloqueos;
                        default -> mantenimiento;
                    }).getOrDefault(id, Resumen.VACIO);
                    archivos.add(new ArchivoBaseVista(id, tipo, filas.getString("nombre"),
                            filas.getDate("periodo_inicio").toLocalDate(),
                            filas.getDate("periodo_fin").toLocalDate(),
                            r.cantidad(), r.primero(), r.ultimo()));
                }
            }
            return new EstadoBaseVista(true, "MYSQL", suma(pedidos), suma(bloqueos),
                    suma(mantenimiento), manuales.todos().size(), cargasEnMemoria.todas().size(),
                    List.copyOf(archivos));
        } catch (SQLException e) {
            throw traducir(e, "consultar el estado de la base");
        }
    }

    // ------------------------------------------------------------------ ventas

    synchronized CargaBaseVista cargarVentas(YearMonth periodo, String nombre, String contenido) {
        TextoDeCarga.comprobarPeriodoDelNombre(nombre, periodo);
        String texto = TextoDeCarga.normalizar(contenido);
        ValidacionDeVentas.Resultado validacion = ValidacionDeVentas.validar(texto, periodo);
        if (validacion.registros().isEmpty()) {
            throw TextoDeCarga.invalido("Ninguna línea del archivo es un pedido válido para "
                    + periodo + "; revise el formato y el periodo.");
        }
        String nombreGuardado = "ventas." + TextoDeCarga.aaaamm(periodo) + ".txt";
        String huella = TextoDeCarga.sha256(texto);

        boolean reemplazo = enTransaccion("guardar las ventas", c -> {
            boolean habia = borrarArchivos(c, VENTAS, periodo, nombreGuardado);
            long archivoId = insertarArchivo(c, VENTAS, nombreGuardado, periodo, huella);

            Set<Ubicacion> destinos = new LinkedHashSet<>();
            Set<String> clientes = new LinkedHashSet<>();
            for (ValidacionDeVentas.Registro r : validacion.registros()) {
                destinos.add(r.pedido().getDestino());
                clientes.add(r.pedido().getClienteId());
            }
            Map<Ubicacion, Long> ids = asegurarUbicaciones(c, destinos);
            asegurarClientes(c, clientes);

            List<Object[]> filas = new ArrayList<>(validacion.registros().size());
            for (ValidacionDeVentas.Registro r : validacion.registros()) {
                var p = r.pedido();
                filas.add(new Object[]{archivoId, r.numeroLinea(), p.getId(), p.getClienteId(),
                        ids.get(p.getDestino()), p.getCantidad(), p.getFechaRegistro(),
                        p.getHorasPlazo(), p.getFechaLimite(), r.texto()});
            }
            insertarPorLotes(c, "INSERT INTO pedido (archivo_id, numero_linea, codigo, cliente_id, "
                    + "destino_id, cantidad, registrado_en, plazo_horas, limite_en, registro_original)",
                    10, filas);
            limpiarHuerfanos(c);
            return habia;
        });
        // Si ese mes se había cargado antes solo en memoria taparía lo que acaba de guardarse.
        cargasEnMemoria.eliminar(periodo);

        var fechas = validacion.registros().stream().map(r -> r.pedido().getFechaRegistro()).sorted().toList();
        return new CargaBaseVista(archivoDe(VENTAS, nombreGuardado), VENTAS,
                TextoDeCarga.aaaamm(periodo), nombreGuardado, validacion.leidas(),
                validacion.registros().size(), validacion.errores().size(),
                vistaDeErrores(validacion.errores()), fechas.get(0), fechas.get(fechas.size() - 1),
                reemplazo);
    }

    // ---------------------------------------------------------------- bloqueos

    synchronized CargaBaseVista cargarBloqueos(YearMonth periodo, String nombre, String contenido) {
        TextoDeCarga.comprobarPeriodoDelNombre(nombre, periodo);
        String texto = TextoDeCarga.normalizar(contenido);
        ValidacionDeBloqueos.Resultado validacion = ValidacionDeBloqueos.validar(texto, periodo);
        if (validacion.registros().isEmpty()) {
            throw TextoDeCarga.invalido("Ninguna línea del archivo es un bloqueo válido para "
                    + periodo + "; revise el formato y el periodo.");
        }
        String nombreGuardado = String.format("bloqueo.%02d%02d.txt", periodo.getYear() % 100,
                periodo.getMonthValue());
        String huella = TextoDeCarga.sha256(texto);

        boolean reemplazo = enTransaccion("guardar los bloqueos", c -> {
            boolean habia = borrarArchivos(c, BLOQUEOS, periodo, nombreGuardado);
            long archivoId = insertarArchivo(c, BLOQUEOS, nombreGuardado, periodo, huella);

            Set<Ubicacion> vertices = new LinkedHashSet<>();
            validacion.registros().forEach(r -> vertices.addAll(r.vertices()));
            Map<Ubicacion, Long> ids = asegurarUbicaciones(c, vertices);

            List<Object[]> filas = new ArrayList<>(validacion.registros().size());
            for (ValidacionDeBloqueos.Registro r : validacion.registros()) {
                filas.add(new Object[]{archivoId, r.numeroLinea(), r.bloqueo().inicio(),
                        r.bloqueo().fin(), r.texto()});
            }
            insertarPorLotes(c, "INSERT INTO bloqueo (archivo_id, numero_linea, inicio, fin, "
                    + "registro_original)", 5, filas);

            Map<Integer, Long> bloqueoPorLinea = new HashMap<>();
            try (PreparedStatement s = c.prepareStatement(
                    "SELECT id, numero_linea FROM bloqueo WHERE archivo_id = ?")) {
                s.setLong(1, archivoId);
                try (ResultSet rs = s.executeQuery()) {
                    while (rs.next()) bloqueoPorLinea.put(rs.getInt("numero_linea"), rs.getLong("id"));
                }
            }
            List<Object[]> vertice = new ArrayList<>();
            for (ValidacionDeBloqueos.Registro r : validacion.registros()) {
                long bloqueoId = bloqueoPorLinea.get(r.numeroLinea());
                int orden = 1;
                for (Ubicacion u : r.vertices()) {
                    vertice.add(new Object[]{bloqueoId, orden++, ids.get(u)});
                }
            }
            insertarPorLotes(c, "INSERT INTO bloqueo_vertice (bloqueo_id, orden, ubicacion_id)",
                    3, vertice);
            limpiarHuerfanos(c);
            return habia;
        });

        var inicios = validacion.registros().stream().map(r -> r.bloqueo().inicio()).sorted().toList();
        var fines = validacion.registros().stream().map(r -> r.bloqueo().fin()).sorted().toList();
        return new CargaBaseVista(archivoDe(BLOQUEOS, nombreGuardado), BLOQUEOS,
                TextoDeCarga.aaaamm(periodo), nombreGuardado, validacion.leidas(),
                validacion.registros().size(), validacion.errores().size(),
                vistaDeErrores(validacion.errores()), inicios.get(0), fines.get(fines.size() - 1),
                reemplazo);
    }

    // ---------------------------------------------------------------- borrado

    /** Elimina un archivo cargado (con todos sus pedidos o bloqueos). */
    synchronized void eliminarArchivo(long id) {
        enTransaccion("eliminar el archivo", c -> {
            String tipo = null;
            try (PreparedStatement s = c.prepareStatement(
                    "SELECT tipo FROM archivo_fuente WHERE id = ? FOR UPDATE")) {
                s.setLong(1, id);
                try (ResultSet rs = s.executeQuery()) {
                    if (rs.next()) tipo = rs.getString(1);
                }
            }
            if (tipo == null) {
                throw new ApiException(HttpStatus.NOT_FOUND, "ARCHIVO_NO_ENCONTRADO",
                        "El archivo ya no está en la base.");
            }
            borrarContenido(c, id, tipo);
            limpiarHuerfanos(c);
            return null;
        });
    }

    /**
     * Deja la base sin pedidos, bloqueos ni resultados de corridas, y quita también las cargas
     * en memoria y los pedidos manuales, que viven fuera de la base y de otro modo seguirían
     * apareciendo en la simulación. Conserva el esquema, la flota, los almacenes y el catálogo
     * de tipos de vehículo. El mantenimiento programado solo se elimina si se pide.
     */
    synchronized VaciadoBaseVista vaciar(boolean incluirMantenimiento) {
        int[] contadores = enTransaccion("vaciar la base", c -> {
            for (String tabla : TABLAS_DE_CORRIDAS) borrarTodo(c, tabla);
            borrarTodo(c, "bloqueo_vertice");
            int bloqueos = borrarTodo(c, "bloqueo");
            int mantenimientos = incluirMantenimiento ? borrarTodo(c, "mantenimiento_programado") : 0;
            int pedidos = borrarTodo(c, "pedido");
            int archivos = ejecutar(c, incluirMantenimiento
                    ? "DELETE FROM archivo_fuente"
                    : "DELETE FROM archivo_fuente WHERE tipo <> 'MANTENIMIENTO'");
            limpiarHuerfanos(c);
            return new int[]{pedidos, bloqueos, mantenimientos, archivos};
        });
        int meses = cargasEnMemoria.eliminarTodas();
        int manualesQuitados = manuales.vaciar();
        LOG.info("Base vaciada: {} pedidos, {} bloqueos, {} mantenimientos, {} archivos, "
                        + "{} meses en memoria, {} pedidos manuales",
                contadores[0], contadores[1], contadores[2], contadores[3], meses, manualesQuitados);
        return new VaciadoBaseVista(contadores[0], contadores[1], contadores[2], contadores[3],
                meses, manualesQuitados);
    }

    // ------------------------------------------------------------- utilidades

    private record Resumen(int cantidad, LocalDateTime primero, LocalDateTime ultimo) {
        static final Resumen VACIO = new Resumen(0, null, null);
    }

    private static int suma(Map<Long, Resumen> porArchivo) {
        return porArchivo.values().stream().mapToInt(Resumen::cantidad).sum();
    }

    private static Map<Long, Resumen> resumen(Connection c, String consulta, boolean fechas)
            throws SQLException {
        Map<Long, Resumen> mapa = new LinkedHashMap<>();
        try (PreparedStatement s = c.prepareStatement(consulta); ResultSet rs = s.executeQuery()) {
            while (rs.next()) {
                mapa.put(rs.getLong(1), new Resumen(rs.getInt(2),
                        instante(rs, 3, fechas), instante(rs, 4, fechas)));
            }
        }
        return mapa;
    }

    private static LocalDateTime instante(ResultSet rs, int columna, boolean soloFecha) throws SQLException {
        if (soloFecha) {
            java.sql.Date d = rs.getDate(columna);
            return d == null ? null : d.toLocalDate().atStartOfDay();
        }
        Timestamp t = rs.getTimestamp(columna);
        return t == null ? null : t.toLocalDateTime();
    }

    private static List<LineaRechazadaVista> vistaDeErrores(List<CargasDePedidos.ErrorDeLinea> errores) {
        return errores.stream().limit(MAX_ERRORES_INFORMADOS)
                .map(e -> new LineaRechazadaVista(e.numero(), e.linea(), e.motivo())).toList();
    }

    /** Id del archivo recién guardado; la transacción ya terminó, así que se consulta por nombre. */
    private long archivoDe(String tipo, String nombre) {
        try (Connection c = dataSource.getConnection();
             PreparedStatement s = c.prepareStatement(
                     "SELECT id FROM archivo_fuente WHERE tipo = ? AND nombre = ?")) {
            s.setString(1, tipo);
            s.setString(2, nombre);
            try (ResultSet rs = s.executeQuery()) {
                return rs.next() ? rs.getLong(1) : 0L;
            }
        } catch (SQLException e) {
            throw traducir(e, "consultar el archivo guardado");
        }
    }

    /** Quita los archivos del mismo tipo y mes (o con el mismo nombre). Devuelve si había alguno. */
    private static boolean borrarArchivos(Connection c, String tipo, YearMonth periodo, String nombre)
            throws SQLException {
        List<Long> ids = new ArrayList<>();
        try (PreparedStatement s = c.prepareStatement(
                "SELECT id FROM archivo_fuente WHERE tipo = ? AND (periodo_inicio = ? OR nombre = ?) "
                        + "FOR UPDATE")) {
            s.setString(1, tipo);
            s.setDate(2, java.sql.Date.valueOf(periodo.atDay(1)));
            s.setString(3, nombre);
            try (ResultSet rs = s.executeQuery()) {
                while (rs.next()) ids.add(rs.getLong(1));
            }
        }
        for (long id : ids) borrarContenido(c, id, tipo);
        return !ids.isEmpty();
    }

    private static void borrarContenido(Connection c, long id, String tipo) throws SQLException {
        switch (tipo) {
            case VENTAS -> ejecutar(c, "DELETE FROM pedido WHERE archivo_id = ?", id);
            case BLOQUEOS -> {
                ejecutar(c, "DELETE v FROM bloqueo_vertice v JOIN bloqueo b ON b.id = v.bloqueo_id "
                        + "WHERE b.archivo_id = ?", id);
                ejecutar(c, "DELETE FROM bloqueo WHERE archivo_id = ?", id);
            }
            default -> ejecutar(c, "DELETE FROM mantenimiento_programado WHERE archivo_id = ?", id);
        }
        ejecutar(c, "DELETE FROM archivo_fuente WHERE id = ?", id);
    }

    private static long insertarArchivo(Connection c, String tipo, String nombre, YearMonth periodo,
                                        String huella) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(
                "INSERT INTO archivo_fuente (tipo, nombre, periodo_inicio, periodo_fin, sha256) "
                        + "VALUES (?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            s.setString(1, tipo);
            s.setString(2, nombre);
            s.setDate(3, java.sql.Date.valueOf(periodo.atDay(1)));
            s.setDate(4, java.sql.Date.valueOf(periodo.atEndOfMonth()));
            s.setString(5, huella);
            s.executeUpdate();
            try (ResultSet claves = s.getGeneratedKeys()) {
                if (!claves.next()) throw new SQLException("La base no devolvió el id del archivo.");
                return claves.getLong(1);
            }
        }
    }

    /** Garantiza una fila de {@code ubicacion} por nodo y devuelve su id. */
    private static Map<Ubicacion, Long> asegurarUbicaciones(Connection c, Collection<Ubicacion> usadas)
            throws SQLException {
        List<Object[]> filas = usadas.stream().map(u -> new Object[]{u.x(), u.y()}).toList();
        insertarPorLotes(c, "INSERT IGNORE INTO ubicacion (x, y)", 2, filas);
        Map<Ubicacion, Long> ids = new HashMap<>();
        try (PreparedStatement s = c.prepareStatement("SELECT id, x, y FROM ubicacion");
             ResultSet rs = s.executeQuery()) {
            while (rs.next()) ids.put(new Ubicacion(rs.getInt("x"), rs.getInt("y")), rs.getLong("id"));
        }
        for (Ubicacion u : usadas) {
            if (!ids.containsKey(u)) throw new SQLException("No se pudo registrar el nodo " + u + ".");
        }
        return ids;
    }

    private static void asegurarClientes(Connection c, Collection<String> clientes) throws SQLException {
        insertarPorLotes(c, "INSERT IGNORE INTO cliente (id)", 1,
                clientes.stream().map(id -> new Object[]{id}).toList());
    }

    /**
     * Inserción con varias filas por sentencia. Una sola instrucción por cada {@value #LOTE}
     * filas evita un viaje de red por pedido, que con la base en otra red tardaría minutos.
     */
    private static void insertarPorLotes(Connection c, String insertar, int columnas,
                                         List<Object[]> filas) throws SQLException {
        String marcas = "(" + String.join(", ", java.util.Collections.nCopies(columnas, "?")) + ")";
        for (int desde = 0; desde < filas.size(); desde += LOTE) {
            List<Object[]> lote = filas.subList(desde, Math.min(desde + LOTE, filas.size()));
            String sql = insertar + " VALUES " + String.join(", ", java.util.Collections.nCopies(lote.size(), marcas));
            try (PreparedStatement s = c.prepareStatement(sql)) {
                int i = 1;
                for (Object[] fila : lote) {
                    for (Object valor : fila) fijar(s, i++, valor);
                }
                s.executeUpdate();
            }
        }
    }

    private static void fijar(PreparedStatement s, int i, Object valor) throws SQLException {
        if (valor instanceof LocalDateTime t) s.setTimestamp(i, Timestamp.valueOf(t));
        else if (valor instanceof Long l) s.setLong(i, l);
        else if (valor instanceof Integer n) s.setInt(i, n);
        else if (valor instanceof String texto) s.setString(i, texto);
        else s.setObject(i, valor);
    }

    /** Quita clientes y nodos que ya no usa nada, para que vaciar deje la base realmente limpia. */
    private static void limpiarHuerfanos(Connection c) throws SQLException {
        ejecutar(c, "DELETE FROM cliente WHERE NOT EXISTS "
                + "(SELECT 1 FROM pedido p WHERE p.cliente_id = cliente.id)");
        ejecutar(c, "DELETE FROM ubicacion WHERE "
                + "NOT EXISTS (SELECT 1 FROM almacen a WHERE a.ubicacion_id = ubicacion.id) AND "
                + "NOT EXISTS (SELECT 1 FROM pedido p WHERE p.destino_id = ubicacion.id) AND "
                + "NOT EXISTS (SELECT 1 FROM bloqueo_vertice v WHERE v.ubicacion_id = ubicacion.id) AND "
                + "NOT EXISTS (SELECT 1 FROM ejecucion_vehiculo e WHERE e.ubicacion_id = ubicacion.id) AND "
                + "NOT EXISTS (SELECT 1 FROM averia a WHERE a.ubicacion_id = ubicacion.id)");
    }

    private static int borrarTodo(Connection c, String tabla) throws SQLException {
        return ejecutar(c, "DELETE FROM " + tabla);
    }

    private static int ejecutar(Connection c, String sql, long... parametros) throws SQLException {
        try (PreparedStatement s = c.prepareStatement(sql)) {
            for (int i = 0; i < parametros.length; i++) s.setLong(i + 1, parametros[i]);
            return s.executeUpdate();
        }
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

    private static ApiException traducir(SQLException e, String accion) {
        LOG.error("Falló la base de datos al {}", accion, e);
        if (e instanceof SQLIntegrityConstraintViolationException && e.getErrorCode() != 1062) {
            return new ApiException(HttpStatus.CONFLICT, "DATOS_RELACIONADOS",
                    "No se pudo " + accion + " porque hay resultados de corridas guardados que "
                            + "dependen de esos datos. Use «Eliminar todo».");
        }
        int codigo = e.getErrorCode();
        if (codigo == 1142 || codigo == 1143 || codigo == 1044 || codigo == 1227) {
            return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "BASE_SIN_PERMISO_ESCRITURA",
                    "El usuario de la aplicación no tiene permiso para escribir en la base. "
                            + "Un administrador debe ejecutar database/permisos_carga.sql.");
        }
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "BASE_NO_DISPONIBLE",
                "No se pudo " + accion + ": la base de datos no respondió como se esperaba.");
    }
}
