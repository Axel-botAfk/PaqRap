package com.paqrap.api;

import com.paqrap.api.ParametrosVistas.AveriaVista;
import com.paqrap.api.ParametrosVistas.ParametrosVista;
import com.paqrap.api.ParametrosVistas.UmbralVista;
import com.paqrap.modelo.Ciudad;
import com.paqrap.modelo.ConfiguracionAverias;
import com.paqrap.modelo.TipoAveria;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfEnvironmentVariable;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Integración de los parámetros del sistema contra MySQL. Modifica las tres tablas de parámetros
 * (y las deja en sus valores por defecto al terminar), así que apúntela a una base de pruebas.
 * Requiere haber ejecutado {@code database/parametros_sistema.sql} y usa la cuenta de la
 * aplicación para comprobar de paso que sus permisos alcanzan (UPDATE sí, DELETE no):
 *
 * <pre>
 * PAQRAP_IT_PARAMETROS=SI PAQRAP_IT_URL=jdbc:mysql://127.0.0.1:3307/paqrap
 * PAQRAP_IT_APP_USER=paqrap_app PAQRAP_IT_APP_PASSWORD=...
 * mvn -Pmysql -Dtest=ParametrosDelSistemaIT test
 * </pre>
 */
@EnabledIfEnvironmentVariable(named = "PAQRAP_IT_PARAMETROS", matches = "SI")
class ParametrosDelSistemaIT {
    private static String url() { return System.getenv("PAQRAP_IT_URL"); }
    private static String usuario() { return System.getenv("PAQRAP_IT_APP_USER"); }
    private static String clave() { return System.getenv("PAQRAP_IT_APP_PASSWORD"); }

    private final DataSource dataSource = new DataSource() {
        public Connection getConnection() throws SQLException { return DriverManager.getConnection(url(), usuario(), clave()); }
        public Connection getConnection(String u, String p) throws SQLException { return DriverManager.getConnection(url(), u, p); }
        public PrintWriter getLogWriter() { return null; }
        public void setLogWriter(PrintWriter out) { }
        public void setLoginTimeout(int seconds) { }
        public int getLoginTimeout() { return 0; }
        public Logger getParentLogger() { return Logger.getGlobal(); }
        public <T> T unwrap(Class<T> type) throws SQLException { throw new SQLException("no soportado"); }
        public boolean isWrapperFor(Class<?> type) { return false; }
    };
    private final ParametrosDelSistema servicio = new ParametrosDelSistema(dataSource);

    @BeforeEach
    void partirDeLosValoresPorDefecto() {
        servicio.restablecer("todo");
    }

    @AfterEach
    void dejarTodoComoEstaba() {
        servicio.restablecer("todo");
        ConfiguracionAverias.restablecer();
        System.clearProperty(DimensionesDelMapaAlArrancar.ANCHO);
        System.clearProperty(DimensionesDelMapaAlArrancar.ALTO);
        Ciudad.restablecer();
    }

    private static AveriaVista averia(ParametrosVista v, String codigo) {
        return v.averias().stream().filter(a -> a.codigo().equals(codigo)).findFirst().orElseThrow();
    }

    private static UmbralVista umbral(ParametrosVista v, String tipo) {
        return v.semaforo().stream().filter(u -> u.tipo().equals(tipo)).findFirst().orElseThrow();
    }

    private static ApiException error(Runnable accion) {
        return assertThrows(ApiException.class, accion::run);
    }

    @Test
    void losValoresPorDefectoSonLosQueElSistemaYaUsaba() {
        ParametrosVista v = servicio.ver();
        assertTrue(v.editable());
        assertEquals("MYSQL", v.fuente());
        assertEquals(70, v.mapa().anchoKm());
        assertEquals(50, v.mapa().altoKm());
        assertEquals(70, v.mapa().defectoAnchoKm());
        assertEquals(50, v.mapa().defectoAltoKm());
        assertEquals(40, umbral(v, "CARGA").corteBajo());
        assertEquals(70, umbral(v, "CARGA").corteAlto());
        assertEquals(20, umbral(v, "STOCK").corteBajo());
        assertEquals(60, umbral(v, "STOCK").corteAlto());
        assertEquals(3, v.averias().size());

        AveriaVista t1 = averia(v, "TIPO_1");
        assertEquals(120, t1.permanenciaMinutos());
        assertFalse(t1.regresaAlCentral());
        assertNull(t1.diasTaller());
        AveriaVista t2 = averia(v, "TIPO_2");
        assertEquals(240, t2.permanenciaMinutos());
        assertTrue(t2.regresaAlCentral());
        AveriaVista t3 = averia(v, "TIPO_3");
        assertEquals(240, t3.permanenciaMinutos());
        assertTrue(t3.regresaAlCentral());
        assertEquals(2, (int) t3.diasTaller());
        assertEquals(15, (int) t3.horaReingreso());
    }

    @Test
    void editarElSemaforoSeGuardaYRestablecerVuelveAlDefecto() {
        ParametrosVista v = servicio.actualizarSemaforo("carga", 30, 80);
        assertEquals(30, umbral(v, "CARGA").corteBajo());
        assertEquals(80, umbral(v, "CARGA").corteAlto());
        assertEquals(40, umbral(v, "CARGA").defectoBajo(), "el valor por defecto no se pierde");
        assertEquals(20, umbral(v, "STOCK").corteBajo(), "el otro indicador no cambia");
        assertEquals(30, umbral(servicio.ver(), "CARGA").corteBajo());

        v = servicio.restablecer("semaforo");
        assertEquals(40, umbral(v, "CARGA").corteBajo());
        assertEquals(70, umbral(v, "CARGA").corteAlto());
    }

    @Test
    void elSemaforoRechazaCortesInvalidosSinTocarNada() {
        assertEquals("PARAMETRO_INVALIDO", error(() -> servicio.actualizarSemaforo("CARGA", 70, 40)).codigo());
        assertEquals("PARAMETRO_INVALIDO", error(() -> servicio.actualizarSemaforo("CARGA", 50, 50)).codigo());
        assertEquals("PARAMETRO_INVALIDO", error(() -> servicio.actualizarSemaforo("CARGA", 0, 50)).codigo());
        assertEquals("PARAMETRO_INVALIDO", error(() -> servicio.actualizarSemaforo("CARGA", 10, 100)).codigo());
        assertEquals("PARAMETRO_DESCONOCIDO", error(() -> servicio.actualizarSemaforo("OTRO", 10, 50)).codigo());
        assertEquals(40, umbral(servicio.ver(), "CARGA").corteBajo());
    }

    @Test
    void editarUnaAveriaLaGuardaYLaAplicaALasAveriasNuevas() {
        ParametrosVista v = servicio.actualizarAveria("TIPO_1", 90, true, null, null);
        assertEquals(90, averia(v, "TIPO_1").permanenciaMinutos());
        assertTrue(averia(v, "TIPO_1").regresaAlCentral());
        assertEquals(120, averia(v, "TIPO_1").defectoPermanenciaMinutos());
        assertEquals(Duration.ofMinutes(90), TipoAveria.TIPO_1.permanenciaEnElLugar());
        assertTrue(TipoAveria.TIPO_1.regresaAlCentral());

        servicio.actualizarAveria("TIPO_3", 300, false, 3, 18);
        assertEquals(3, TipoAveria.TIPO_3.vigente().diasTaller());
        assertEquals(18, TipoAveria.TIPO_3.vigente().horaReingreso());
        assertFalse(TipoAveria.TIPO_3.regresaAlCentral());
        assertEquals(3, (int) averia(servicio.ver(), "TIPO_3").diasTaller());
    }

    @Test
    void lasAveriasRechazanValoresInvalidosSinTocarNada() {
        assertEquals("PARAMETRO_INVALIDO", error(() -> servicio.actualizarAveria("TIPO_1", 0, false, null, null)).codigo());
        assertEquals("PARAMETRO_INVALIDO", error(() -> servicio.actualizarAveria("TIPO_1", 20000, false, null, null)).codigo());
        assertEquals("PARAMETRO_INVALIDO", error(() -> servicio.actualizarAveria("TIPO_3", 240, true, null, 15)).codigo());
        assertEquals("PARAMETRO_INVALIDO", error(() -> servicio.actualizarAveria("TIPO_3", 240, true, 0, 15)).codigo());
        assertEquals("PARAMETRO_INVALIDO", error(() -> servicio.actualizarAveria("TIPO_3", 240, true, 2, 24)).codigo());
        assertEquals("PARAMETRO_DESCONOCIDO", error(() -> servicio.actualizarAveria("TIPO_9", 240, true, null, null)).codigo());
        ParametrosVista v = servicio.ver();
        assertEquals(120, averia(v, "TIPO_1").permanenciaMinutos());
        assertEquals(2, (int) averia(v, "TIPO_3").diasTaller());
        assertEquals(Duration.ofHours(2), TipoAveria.TIPO_1.permanenciaEnElLugar());
    }

    @Test
    void losTiposSinTallerIgnoranDiasYHora() {
        ParametrosVista v = servicio.actualizarAveria("TIPO_2", 180, true, 9, 9);
        assertNull(averia(v, "TIPO_2").diasTaller());
        assertNull(averia(v, "TIPO_2").horaReingreso());
    }

    @Test
    void restablecerLasAveriasVuelveALosValoresDelCasoTambienEnMemoria() {
        servicio.actualizarAveria("TIPO_2", 500, false, null, null);
        assertEquals(Duration.ofMinutes(500), TipoAveria.TIPO_2.permanenciaEnElLugar());
        ParametrosVista v = servicio.restablecer("averias");
        assertEquals(240, averia(v, "TIPO_2").permanenciaMinutos());
        assertTrue(averia(v, "TIPO_2").regresaAlCentral());
        assertEquals(Duration.ofHours(4), TipoAveria.TIPO_2.permanenciaEnElLugar());
        assertEquals("PARAMETRO_INVALIDO", error(() -> servicio.restablecer("nada")).codigo());
    }

    @Test
    void alArrancarLasAveriasSeCarganDeLaBase() {
        servicio.actualizarAveria("TIPO_1", 45, false, null, null);
        ConfiguracionAverias.restablecer(); // como un servidor recién levantado
        assertEquals(Duration.ofHours(2), TipoAveria.TIPO_1.permanenciaEnElLugar());
        servicio.cargarAveriasAlArrancar();
        assertEquals(Duration.ofMinutes(45), TipoAveria.TIPO_1.permanenciaEnElLugar());
    }

    @Test
    void elMapaNoPuedeSerMenorQueLasUbicacionesYaCargadas() throws SQLException {
        int[] maximo;
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement();
             var f = s.executeQuery("SELECT COALESCE(MAX(x),0), COALESCE(MAX(y),0) FROM ubicacion")) {
            f.next();
            maximo = new int[] {f.getInt(1), f.getInt(2)};
        }
        if (maximo[0] > 1) {
            ApiException e = error(() -> servicio.actualizarMapa(maximo[0] - 1, 50));
            assertEquals("MAPA_MENOR_QUE_LOS_DATOS", e.codigo());
            assertEquals(409, e.status().value());
        }
        if (maximo[1] > 1) {
            assertEquals("MAPA_MENOR_QUE_LOS_DATOS", error(() -> servicio.actualizarMapa(70, maximo[1] - 1)).codigo());
        }
        assertEquals(70, servicio.ver().mapa().anchoKm(), "lo rechazado no cambia nada");
        assertEquals("PARAMETRO_INVALIDO", error(() -> servicio.actualizarMapa(0, 50)).codigo());
        assertEquals("PARAMETRO_INVALIDO", error(() -> servicio.actualizarMapa(70, 256)).codigo());
    }

    @Test
    void cambiarElMapaRigeDeInmediatoSinReiniciar() {
        assertEquals(70, Ciudad.anchoKm());
        ParametrosVista v = servicio.actualizarMapa(80, 60);
        assertEquals(80, v.mapa().anchoKm());
        assertEquals(60, v.mapa().altoKm());
        assertEquals(80, v.mapa().enUsoAnchoKm(), "el servidor ya usa el mapa nuevo");
        assertEquals(60, v.mapa().enUsoAltoKm());
        assertEquals(80, Ciudad.anchoKm());
        assertEquals(60, Ciudad.altoKm());
        assertEquals(80, new com.paqrap.modelo.Ubicacion(80, 60).x(), "un nodo de la ampliación ya es válido");
        assertEquals(70, v.mapa().defectoAnchoKm());

        v = servicio.restablecer("mapa");
        assertEquals(70, v.mapa().anchoKm());
        assertEquals(50, v.mapa().altoKm());
        assertEquals(70, v.mapa().enUsoAnchoKm());
        assertEquals(70, Ciudad.anchoKm());
        assertEquals(50, Ciudad.altoKm());
    }

    @Test
    void unEnrutadorAbiertoAdoptaElMapaNuevoEnLaSiguienteConsulta() {
        var enrutador = new com.paqrap.planificador.ruteo.EnrutadorBloqueos(
                com.paqrap.planificador.ruteo.MapaBloqueos.vacio());
        var salida = java.time.LocalDateTime.of(2026, 12, 1, 8, 0);
        assertEquals(60, enrutador.calcularKm(new com.paqrap.modelo.Ubicacion(10, 10),
                new com.paqrap.modelo.Ubicacion(70, 10), salida, 40));

        servicio.actualizarMapa(100, 60);

        assertEquals(90, enrutador.calcularKm(new com.paqrap.modelo.Ubicacion(10, 10),
                new com.paqrap.modelo.Ubicacion(100, 10), salida, 40));
    }

    @Test
    void lasAveriasYElSemaforoNoMuevenElMapa() {
        servicio.actualizarMapa(90, 55);
        servicio.actualizarSemaforo("CARGA", 30, 80);
        assertEquals(90, Ciudad.anchoKm());
        assertEquals(55, Ciudad.altoKm());
    }

    @Test
    void alArrancarElMapaSePublicaDesdeLaBase() throws SQLException {
        servicio.actualizarMapa(75, 55);
        try (Connection c = dataSource.getConnection()) {
            assertTrue(DimensionesDelMapaAlArrancar.publicar(c));
        }
        assertEquals("75", System.getProperty(DimensionesDelMapaAlArrancar.ANCHO));
        assertEquals("55", System.getProperty(DimensionesDelMapaAlArrancar.ALTO));
    }

    @Test
    void laCuentaDeLaAplicacionPuedeEditarPeroNoBorrarLosParametros() throws SQLException {
        try (Connection c = dataSource.getConnection(); Statement s = c.createStatement()) {
            for (String tabla : new String[] {"parametro_mapa", "umbral_semaforo", "tipo_averia"}) {
                SQLException e = assertThrows(SQLException.class, () -> s.executeUpdate("DELETE FROM " + tabla));
                assertTrue(e.getErrorCode() == 1142 || e.getErrorCode() == 1143, tabla + ": " + e.getMessage());
            }
        }
    }

    @Test
    void sinLasTablasLaRespuestaIndicaQueScriptEjecutar() {
        ApiException e = ParametrosDelSistema.traducir(new SQLException("no existe", "42S02", 1146), "probar");
        assertEquals("PARAMETROS_SIN_TABLAS", e.codigo());
        assertEquals(503, e.status().value());
        assertTrue(e.getMessage().contains("parametros_sistema.sql"));
    }
}
