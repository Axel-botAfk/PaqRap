package com.paqrap.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Prueba de integración de la carga y el borrado en MySQL. <b>Es destructiva</b>: vacía pedidos,
 * bloqueos y corridas de la base indicada, así que solo corre si se declara explícitamente y
 * debe apuntar a una base de pruebas, nunca a la de la entrega. Requiere el esquema de
 * {@code database/paqrap_mysql.sql}, los permisos de {@code database/permisos_carga.sql} y el
 * driver (perfil {@code -Pmysql}):
 *
 * <pre>
 * PAQRAP_IT_DESTRUCTIVA=SI PAQRAP_IT_URL=jdbc:mysql://127.0.0.1:3307/paqrap
 * PAQRAP_IT_APP_USER=paqrap_app PAQRAP_IT_APP_PASSWORD=...   (cuenta con permisos_carga.sql)
 * mvn -Pmysql -Dtest=CargasEnBaseIT test
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "PAQRAP_IT_DESTRUCTIVA", matches = "SI")
class CargasEnBaseIT {
    private static final YearMonth DIC = YearMonth.of(2026, 12);
    private static final String VENTAS = "01d00h27m:67,02,c5975,20,36\n01d00h52m:24,36,c7043,18,36\n"
            + "basura\n01d01h10m:24,36,C7043,2,4\n";
    private static final String BLOQUEOS = "01d01h10m-31d23h40m:23,17,28,17\n"
            + "01d00h00m-01d24h00m:10,10,10,20,15,20\n01d00h00m-01d01h00m:10,10,20,30\n";

    private static DataSource conexion(String usuario, String clave) {
        String url = System.getenv("PAQRAP_IT_URL");
        return new DataSource() {
            public Connection getConnection() throws SQLException { return DriverManager.getConnection(url, usuario, clave); }
            public Connection getConnection(String u, String p) throws SQLException { return DriverManager.getConnection(url, u, p); }
            public PrintWriter getLogWriter() { return null; }
            public void setLogWriter(PrintWriter out) { }
            public void setLoginTimeout(int seconds) { }
            public int getLoginTimeout() { return 0; }
            public Logger getParentLogger() { return Logger.getGlobal(); }
            public <T> T unwrap(Class<T> type) throws SQLException { throw new SQLException("no soportado"); }
            public boolean isWrapperFor(Class<?> type) { return false; }
        };
    }

    private static long contar(Connection c, String tabla) throws SQLException {
        try (Statement s = c.createStatement(); ResultSet r = s.executeQuery("SELECT COUNT(*) FROM " + tabla)) {
            r.next();
            return r.getLong(1);
        }
    }

    @Test void cargarReemplazarEliminarYVaciarDejanLaBaseCoherente() throws Exception {
        DataSource app = conexion(System.getenv("PAQRAP_IT_APP_USER"), System.getenv("PAQRAP_IT_APP_PASSWORD"));
        var carpeta = Files.createTempDirectory("paqrap-it");
        var base = new CargasEnBase(app, new CargasDePedidos(carpeta.toString()), new PedidosManuales(carpeta.toString()));
        var lector = new MysqlDatosService(app);
        base.vaciar(false);

        var ventas = base.cargarVentas(DIC, "ventas.202612.txt", VENTAS);
        assertEquals(3, ventas.registros());
        assertEquals(1, ventas.descartados());
        assertEquals(false, ventas.reemplazo());
        var leidos = lector.cargar(LocalDateTime.of(2026, 12, 1, 0, 0), 31).ventas();
        assertEquals(3, leidos.size());
        assertEquals(LocalDateTime.of(2026, 12, 1, 0, 27), leidos.get(0).getFechaRegistro());

        var bloqueos = base.cargarBloqueos(DIC, "bloqueo.2612.txt", BLOQUEOS);
        assertEquals(2, bloqueos.registros());
        assertEquals(1, bloqueos.descartados());
        assertEquals(2, lector.entorno(DIC).bloqueos().size());

        assertTrue(base.cargarVentas(DIC, "otro.202612.txt", VENTAS).reemplazo());
        try (Connection c = app.getConnection()) {
            assertEquals(3, contar(c, "pedido"));
            assertEquals(2, contar(c, "bloqueo"));
        }

        long id = base.estado().archivos().stream().filter(a -> a.tipo().equals("BLOQUEOS")).findFirst().get().id();
        base.eliminarArchivo(id);
        assertEquals(404, assertThrows(ApiException.class, () -> base.eliminarArchivo(id)).status().value());
        assertEquals(0, lector.entorno(DIC).bloqueos().size());

        var vaciado = base.vaciar(false);
        assertEquals(3, vaciado.pedidos());
        try (Connection c = app.getConnection()) {
            assertEquals(0, contar(c, "pedido"));
            assertEquals(0, contar(c, "cliente"));
            assertEquals(3, contar(c, "ubicacion"));
        }
    }
}
