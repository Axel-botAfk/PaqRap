package com.paqrap.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationEnvironmentPreparedEvent;
import org.springframework.context.ApplicationListener;
import org.springframework.core.env.Profiles;

import java.nio.file.Path;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;

/**
 * Lee las dimensiones del mapa guardadas en {@code parametro_mapa} y las publica como propiedades
 * del sistema ({@code paqrap.mapa.ancho_km} y {@code alto_km}) <b>antes</b> de que se cree el
 * contexto de Spring, que es cuando {@code Ciudad} lee su valor inicial. Desde ahí el mapa puede
 * cambiarse en caliente desde la pantalla Parámetros ({@link ParametrosDelSistema}), sin reiniciar.
 *
 * Solo actúa con el perfil {@code mysql}. Si las propiedades ya vienen indicadas explícitamente
 * (por ejemplo {@code -Dpaqrap.mapa.ancho_km=80}) se respetan, y si la base o la tabla no están
 * disponibles se sigue con 70 × 50, el mapa del caso. Se registra en {@link PaqRapApplication#main}.
 */
final class DimensionesDelMapaAlArrancar implements ApplicationListener<ApplicationEnvironmentPreparedEvent> {
    static final String ANCHO = "paqrap.mapa.ancho_km";
    static final String ALTO = "paqrap.mapa.alto_km";

    private static final Logger LOG = LoggerFactory.getLogger(DimensionesDelMapaAlArrancar.class);

    @Override
    public void onApplicationEvent(ApplicationEnvironmentPreparedEvent evento) {
        if (!evento.getEnvironment().acceptsProfiles(Profiles.of("mysql"))) return;
        if (System.getProperty(ANCHO) != null || System.getProperty(ALTO) != null) {
            LOG.info("Dimensiones del mapa indicadas por propiedad del sistema; no se leen de la base.");
            return;
        }
        try {
            String ubicacion = System.getenv().getOrDefault("PAQRAP_DB_CONFIG", "db.properties");
            var datos = MysqlConnectionConfig.load(Path.of(ubicacion), System.getenv("PAQRAP_DB_KEY"));
            try (Connection c = DriverManager.getConnection(datos.url(), datos.user(), datos.password())) {
                publicar(c);
            }
        } catch (Exception e) {
            LOG.warn("No se pudieron leer las dimensiones del mapa de la base ({}); se usa el mapa del caso.",
                    e.getMessage());
        }
    }

    /** Publica lo guardado; devuelve falso si la tabla no tiene la fila. Separado para poder probarlo. */
    static boolean publicar(Connection c) throws SQLException {
        try (Statement s = c.createStatement();
             ResultSet f = s.executeQuery("SELECT ancho_km, alto_km FROM parametro_mapa WHERE id = 1")) {
            if (!f.next()) return false;
            System.setProperty(ANCHO, Integer.toString(f.getInt(1)));
            System.setProperty(ALTO, Integer.toString(f.getInt(2)));
            LOG.info("Mapa de {} × {} km leído de la base.", f.getInt(1), f.getInt(2));
            return true;
        }
    }
}
