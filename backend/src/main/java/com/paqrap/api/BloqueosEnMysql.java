package com.paqrap.api;

import com.paqrap.api.CargasDeBloqueos.Carga;
import com.paqrap.api.CargasDeBloqueos.Linea;
import com.paqrap.api.CargasDeBloqueos.Validacion;
import com.paqrap.modelo.Bloqueo;
import com.paqrap.modelo.Ubicacion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.sql.Connection;
import java.sql.Date;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/**
 * Con el perfil {@code mysql}, los bloqueos cargados se escriben en la base, en una sola
 * transacción: un {@code archivo_fuente} de tipo {@code BLOQUEOS}, una fila de {@code bloqueo}
 * por línea aceptada y su poligonal ordenada en {@code bloqueo_vertice}; las ubicaciones que
 * falten se agregan a {@code ubicacion}.
 *
 * El archivo se nombra {@code carga.bloqueos.aaaamm:<nombre original>}. Ese prefijo separa lo
 * cargado desde la pantalla de los archivos oficiales: {@link MysqlDatosService} no lo lee como
 * base, y {@link DatosConCargas} lo pone en lugar de los bloqueos oficiales de ese mes. Así,
 * quitar la carga devuelve el mes a sus datos originales sin haber borrado nada de ellos.
 *
 * Requiere que el usuario de la aplicación pueda escribir en esas tablas; ver
 * {@code database/docker/05-app-permisos.sql}.
 */
@Component
@Profile("mysql")
final class BloqueosEnMysql implements RepositorioBloqueos {
    static final String PREFIJO = "carga.bloqueos.";
    private static final int MAX_NOMBRE = 120;
    private static final Logger LOG = LoggerFactory.getLogger(BloqueosEnMysql.class);

    private final DataSource dataSource;

    BloqueosEnMysql(DataSource dataSource) { this.dataSource = dataSource; }

    @Override public String destino() { return "MYSQL"; }

    @Override
    public Optional<Carga> de(YearMonth periodo) {
        try (Connection conexion = dataSource.getConnection()) {
            return archivos(conexion, patron(periodo)).stream().findFirst()
                    .map(a -> leer(conexion, a));
        } catch (SQLException e) { throw errorLectura(e); }
    }

    @Override
    public List<Carga> todas() {
        try (Connection conexion = dataSource.getConnection()) {
            return archivos(conexion, PREFIJO + "%").stream().map(a -> leer(conexion, a)).toList();
        } catch (SQLException e) { throw errorLectura(e); }
    }

    @Override
    public Carga guardar(YearMonth periodo, String nombre, String texto, Validacion validacion) {
        try (Connection conexion = dataSource.getConnection()) {
            boolean autocommit = conexion.getAutoCommit();
            conexion.setAutoCommit(false);
            try {
                borrar(conexion, periodo);
                long archivo = insertarArchivo(conexion, periodo, nombre, texto);
                Map<Ubicacion, Long> ubicaciones = ubicaciones(conexion, validacion.lineas());
                insertarBloqueos(conexion, archivo, validacion.lineas(), ubicaciones);
                conexion.commit();
            } catch (SQLException | RuntimeException e) {
                conexion.rollback();
                throw e;
            } finally {
                conexion.setAutoCommit(autocommit);
            }
        } catch (SQLException e) { throw errorEscritura(e); }
        return new Carga(periodo, nombre,
                validacion.lineas().stream().map(Linea::bloqueo).toList(), validacion.leidas(),
                validacion.errores(), LocalDateTime.now(), true);
    }

    @Override
    public boolean eliminar(YearMonth periodo) {
        try (Connection conexion = dataSource.getConnection()) {
            boolean autocommit = conexion.getAutoCommit();
            conexion.setAutoCommit(false);
            try {
                int borrados = borrar(conexion, periodo);
                conexion.commit();
                return borrados > 0;
            } catch (SQLException | RuntimeException e) {
                conexion.rollback();
                throw e;
            } finally {
                conexion.setAutoCommit(autocommit);
            }
        } catch (SQLException e) { throw errorEscritura(e); }
    }

    private record Archivo(long id, String nombre, YearMonth periodo) { }

    private static List<Archivo> archivos(Connection conexion, String patron) throws SQLException {
        try (PreparedStatement sentencia = conexion.prepareStatement(
                "SELECT id, nombre, periodo_inicio FROM archivo_fuente "
                        + "WHERE tipo = 'BLOQUEOS' AND nombre LIKE ? ORDER BY periodo_inicio, id")) {
            sentencia.setString(1, patron);
            try (ResultSet filas = sentencia.executeQuery()) {
                List<Archivo> archivos = new ArrayList<>();
                while (filas.next()) {
                    archivos.add(new Archivo(filas.getLong("id"), filas.getString("nombre"),
                            YearMonth.from(filas.getDate("periodo_inicio").toLocalDate())));
                }
                return archivos;
            }
        }
    }

    private static Carga leer(Connection conexion, Archivo archivo) {
        try (PreparedStatement sentencia = conexion.prepareStatement(
                "SELECT b.id, b.inicio, b.fin, u.x, u.y FROM bloqueo b "
                        + "JOIN bloqueo_vertice v ON v.bloqueo_id = b.id "
                        + "JOIN ubicacion u ON u.id = v.ubicacion_id "
                        + "WHERE b.archivo_id = ? ORDER BY b.inicio, b.id, v.orden")) {
            sentencia.setLong(1, archivo.id());
            try (ResultSet filas = sentencia.executeQuery()) {
                Map<Long, LocalDateTime[]> vigencias = new LinkedHashMap<>();
                Map<Long, List<Ubicacion>> vertices = new HashMap<>();
                while (filas.next()) {
                    long id = filas.getLong("id");
                    if (!vigencias.containsKey(id)) {
                        vigencias.put(id, new LocalDateTime[] {
                                filas.getTimestamp("inicio").toLocalDateTime(),
                                filas.getTimestamp("fin").toLocalDateTime() });
                    }
                    vertices.computeIfAbsent(id, k -> new ArrayList<>())
                            .add(new Ubicacion(filas.getInt("x"), filas.getInt("y")));
                }
                List<Bloqueo> bloqueos = new ArrayList<>();
                vigencias.forEach((id, v) -> bloqueos.add(Bloqueo.dePoligonal(v[0], v[1], vertices.get(id))));
                int separador = archivo.nombre().indexOf(':');
                String nombre = separador < 0 ? archivo.nombre() : archivo.nombre().substring(separador + 1);
                return new Carga(archivo.periodo(), nombre, List.copyOf(bloqueos), bloqueos.size(),
                        List.of(), null, true);
            }
        } catch (SQLException e) { throw errorLectura(e); }
    }

    /** Quita la carga anterior del mes, con sus bloqueos y vértices. */
    private static int borrar(Connection conexion, YearMonth periodo) throws SQLException {
        String patron = patron(periodo);
        ejecutar(conexion, "DELETE v FROM bloqueo_vertice v JOIN bloqueo b ON b.id = v.bloqueo_id "
                + "JOIN archivo_fuente f ON f.id = b.archivo_id "
                + "WHERE f.tipo = 'BLOQUEOS' AND f.nombre LIKE ?", patron);
        ejecutar(conexion, "DELETE b FROM bloqueo b JOIN archivo_fuente f ON f.id = b.archivo_id "
                + "WHERE f.tipo = 'BLOQUEOS' AND f.nombre LIKE ?", patron);
        ejecutar(conexion, "DELETE e FROM ejecucion_archivo e JOIN archivo_fuente f ON f.id = e.archivo_id "
                + "WHERE f.tipo = 'BLOQUEOS' AND f.nombre LIKE ?", patron);
        return ejecutar(conexion, "DELETE FROM archivo_fuente WHERE tipo = 'BLOQUEOS' AND nombre LIKE ?",
                patron);
    }

    private static int ejecutar(Connection conexion, String sql, String patron) throws SQLException {
        try (PreparedStatement sentencia = conexion.prepareStatement(sql)) {
            sentencia.setString(1, patron);
            return sentencia.executeUpdate();
        }
    }

    private static long insertarArchivo(Connection conexion, YearMonth periodo, String nombre,
                                        String texto) throws SQLException {
        String completo = PREFIJO + DatosConCargas.aaaamm(periodo) + ":" + nombre;
        if (completo.length() > MAX_NOMBRE) completo = completo.substring(0, MAX_NOMBRE);
        try (PreparedStatement sentencia = conexion.prepareStatement(
                "INSERT INTO archivo_fuente (tipo, nombre, periodo_inicio, periodo_fin, sha256) "
                        + "VALUES ('BLOQUEOS', ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            sentencia.setString(1, completo);
            sentencia.setDate(2, Date.valueOf(periodo.atDay(1)));
            sentencia.setDate(3, Date.valueOf(periodo.atEndOfMonth()));
            sentencia.setString(4, sha256(texto));
            sentencia.executeUpdate();
            try (ResultSet claves = sentencia.getGeneratedKeys()) {
                if (!claves.next()) throw new SQLException("La base no devolvió el id del archivo.");
                return claves.getLong(1);
            }
        }
    }

    /** Ids de todas las ubicaciones de las poligonales; agrega las que la base aún no tiene. */
    private static Map<Ubicacion, Long> ubicaciones(Connection conexion, List<Linea> lineas)
            throws SQLException {
        Map<Ubicacion, Long> ids = leerUbicaciones(conexion);
        Set<Ubicacion> faltantes = new LinkedHashSet<>();
        for (Linea linea : lineas) {
            for (Ubicacion u : linea.vertices()) if (!ids.containsKey(u)) faltantes.add(u);
        }
        if (faltantes.isEmpty()) return ids;
        try (PreparedStatement sentencia = conexion.prepareStatement(
                "INSERT INTO ubicacion (x, y) VALUES (?, ?)")) {
            for (Ubicacion u : faltantes) {
                sentencia.setInt(1, u.x());
                sentencia.setInt(2, u.y());
                sentencia.addBatch();
            }
            sentencia.executeBatch();
        }
        return leerUbicaciones(conexion);
    }

    private static Map<Ubicacion, Long> leerUbicaciones(Connection conexion) throws SQLException {
        try (PreparedStatement sentencia = conexion.prepareStatement("SELECT id, x, y FROM ubicacion");
             ResultSet filas = sentencia.executeQuery()) {
            Map<Ubicacion, Long> ids = new HashMap<>();
            while (filas.next()) ids.put(new Ubicacion(filas.getInt("x"), filas.getInt("y")), filas.getLong("id"));
            return ids;
        }
    }

    private static void insertarBloqueos(Connection conexion, long archivo, List<Linea> lineas,
                                         Map<Ubicacion, Long> ubicaciones) throws SQLException {
        List<Long> ids = new ArrayList<>(lineas.size());
        try (PreparedStatement sentencia = conexion.prepareStatement(
                "INSERT INTO bloqueo (archivo_id, numero_linea, inicio, fin, registro_original) "
                        + "VALUES (?, ?, ?, ?, ?)", Statement.RETURN_GENERATED_KEYS)) {
            for (Linea linea : lineas) {
                sentencia.setLong(1, archivo);
                sentencia.setInt(2, linea.numero());
                sentencia.setTimestamp(3, Timestamp.valueOf(linea.bloqueo().inicio()));
                sentencia.setTimestamp(4, Timestamp.valueOf(linea.bloqueo().fin()));
                sentencia.setString(5, linea.original());
                sentencia.addBatch();
            }
            sentencia.executeBatch();
            try (ResultSet claves = sentencia.getGeneratedKeys()) {
                while (claves.next()) ids.add(claves.getLong(1));
            }
        }
        if (ids.size() != lineas.size()) {
            throw new SQLException("La base devolvió " + ids.size() + " ids para "
                    + lineas.size() + " bloqueos.");
        }
        try (PreparedStatement sentencia = conexion.prepareStatement(
                "INSERT INTO bloqueo_vertice (bloqueo_id, orden, ubicacion_id) VALUES (?, ?, ?)")) {
            for (int i = 0; i < lineas.size(); i++) {
                List<Ubicacion> vertices = lineas.get(i).vertices();
                for (int orden = 0; orden < vertices.size(); orden++) {
                    sentencia.setLong(1, ids.get(i));
                    sentencia.setInt(2, orden + 1);
                    sentencia.setLong(3, ubicaciones.get(vertices.get(orden)));
                    sentencia.addBatch();
                }
            }
            sentencia.executeBatch();
        }
    }

    private static String patron(YearMonth periodo) {
        return PREFIJO + DatosConCargas.aaaamm(periodo) + ":%";
    }

    private static String sha256(String texto) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256")
                    .digest(texto.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) { throw new IllegalStateException(e); }
    }

    private static ApiException errorLectura(SQLException e) {
        LOG.warn("No se pudieron leer los bloqueos cargados", e);
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "BASE_NO_DISPONIBLE",
                "No se pudo consultar la base de datos.");
    }

    private static boolean sinPermiso(Throwable error) {
        for (Throwable t = error; t != null; t = t.getCause()) {
            if (t instanceof SQLException sql && (sql.getErrorCode() == 1142
                    || sql.getErrorCode() == 1044 || sql.getErrorCode() == 1227)) return true;
        }
        return false;
    }

    private static ApiException errorEscritura(SQLException e) {
        LOG.warn("No se pudieron escribir los bloqueos en la base", e);
        // 1142: comando denegado para la tabla (el usuario solo tiene SELECT).
        if (sinPermiso(e)) {
            return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "BASE_SOLO_LECTURA",
                    "El usuario de la base de datos no tiene permiso para guardar bloqueos. "
                            + "Otorgue INSERT y DELETE según database/docker/05-app-permisos.sql.");
        }
        return new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "BASE_NO_DISPONIBLE",
                "No se pudieron guardar los bloqueos en la base de datos; no se cambió nada.");
    }
}
