package com.paqrap.planificador.ruteo;

import com.paqrap.modelo.Ciudad;
import com.paqrap.modelo.Ubicacion;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * El mapa se puede cambiar con el sistema andando: el mismo enrutador, creado antes del cambio,
 * tiene que pasar a usar la retícula nueva en la siguiente consulta, sin reiniciar nada.
 */
class MapaEnCalienteTest {
    private final LocalDateTime ahora = LocalDateTime.of(2026, 12, 1, 8, 0);

    @AfterEach
    void volverAlMapaDelCaso() {
        Ciudad.restablecer();
    }

    @Test
    void elMapaPorDefectoEsElDelCaso() {
        assertEquals(70, Ciudad.anchoKm());
        assertEquals(50, Ciudad.altoKm());
    }

    @Test
    void unEnrutadorYaCreadoAdoptaElMapaMasGrandeEnLaSiguienteConsulta() {
        EnrutadorBloqueos enrutador = new EnrutadorBloqueos(MapaBloqueos.vacio());
        Ubicacion origen = new Ubicacion(10, 10);
        assertEquals(60, enrutador.calcularKm(origen, new Ubicacion(70, 10), ahora, 40));

        assertTrue(Ciudad.establecer(100, 80));

        assertEquals(90, enrutador.calcularKm(origen, new Ubicacion(100, 10), ahora, 40));
        assertEquals(160, enrutador.calcularKm(origen, new Ubicacion(100, 80), ahora, 40));
        List<Ubicacion> camino = enrutador.camino(origen, new Ubicacion(100, 80), ahora, 40);
        assertEquals(161, camino.size());
        assertEquals(new Ubicacion(100, 80), camino.get(camino.size() - 1));
    }

    @Test
    void despuesDeAgrandarSeSigueCalculandoLoYaCalculado() {
        EnrutadorBloqueos enrutador = new EnrutadorBloqueos(MapaBloqueos.vacio());
        Ubicacion a = new Ubicacion(3, 4);
        Ubicacion b = new Ubicacion(20, 30);
        double antes = enrutador.calcularKm(a, b, ahora, 40);
        Ciudad.establecer(120, 90);
        assertEquals(antes, enrutador.calcularKm(a, b, ahora, 40));
        Ciudad.restablecer();
        assertEquals(antes, enrutador.calcularKm(a, b, ahora, 40));
    }

    @Test
    void alReducirElMapaLasEsquinasNuevasSonLasDelMapaNuevo() {
        EnrutadorBloqueos enrutador = new EnrutadorBloqueos(MapaBloqueos.vacio());
        Ubicacion origen = new Ubicacion(5, 5);
        assertEquals(10, enrutador.calcularKm(origen, new Ubicacion(15, 5), ahora, 40));

        Ciudad.establecer(30, 20);

        assertEquals(10, enrutador.calcularKm(origen, new Ubicacion(15, 5), ahora, 40));
        assertEquals(40, enrutador.calcularKm(origen, new Ubicacion(30, 20), ahora, 40));
        // El marco del mapa nuevo no es calle de tránsito: de (0,10) a (0,15) se entra por dentro.
        assertEquals(7, enrutador.calcularKm(new Ubicacion(0, 10), new Ubicacion(0, 15), ahora, 40));
    }

    @Test
    void unNodoFueraDelMapaReducidoNoTieneCaminoPeroNoRompe() {
        EnrutadorBloqueos enrutador = new EnrutadorBloqueos(MapaBloqueos.vacio());
        Ubicacion lejano = new Ubicacion(60, 40);
        Ciudad.establecer(30, 20);
        assertEquals(Double.POSITIVE_INFINITY,
                enrutador.calcularKm(new Ubicacion(5, 5), lejano, ahora, 40));
        assertTrue(enrutador.camino(new Ubicacion(5, 5), lejano, ahora, 40).isEmpty());
    }

    @Test
    void lasUbicacionesSeValidanContraElMapaVigente() {
        assertThrows(IllegalArgumentException.class, () -> new Ubicacion(90, 10));
        Ciudad.establecer(100, 50);
        assertEquals(90, new Ubicacion(90, 10).x());
        Ciudad.restablecer();
        assertThrows(IllegalArgumentException.class, () -> new Ubicacion(90, 10));
    }

    @Test
    void ladosFueraDeRangoSeRechazanYNoCambianNada() {
        assertThrows(IllegalArgumentException.class, () -> Ciudad.establecer(0, 50));
        assertThrows(IllegalArgumentException.class, () -> Ciudad.establecer(70, 256));
        assertEquals(70, Ciudad.anchoKm());
        assertEquals(50, Ciudad.altoKm());
    }

    @Test
    void repetirLasMismasDimensionesNoCuentaComoCambio() {
        int version = Ciudad.version();
        assertFalse(Ciudad.establecer(70, 50));
        assertEquals(version, Ciudad.version());
        assertTrue(Ciudad.establecer(71, 50));
        assertEquals(version + 1, Ciudad.version());
    }

    @Test
    void unBloqueoFueraDelMapaReducidoNoAfectaLosRecorridos() {
        MapaBloqueos mapa = MapaBloqueos.vacio();
        EnrutadorBloqueos enrutador = new EnrutadorBloqueos(mapa);
        Ciudad.establecer(30, 20);
        assertEquals(10, enrutador.calcularKm(new Ubicacion(5, 5), new Ubicacion(15, 5), ahora, 40));
    }
}
