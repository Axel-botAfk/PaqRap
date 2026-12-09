package com.paqrap.planificador.ruteo;

import com.paqrap.modelo.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MarcoMapaTest {
    private final EnrutadorBloqueos router = new EnrutadorBloqueos(MapaBloqueos.vacio());
    private final LocalDateTime ahora = LocalDateTime.of(2026, 9, 1, 8, 0);
    @Test void entreDosClientesDelLimiteSeEntraALasCallesInteriores() {
        for (var extremos : List.of(List.of(new Ubicacion(0, 5), new Ubicacion(0, 15)),
                List.of(new Ubicacion(70, 5), new Ubicacion(70, 15)),
                List.of(new Ubicacion(5, 0), new Ubicacion(15, 0)),
                List.of(new Ubicacion(5, 50), new Ubicacion(15, 50)))) {
            var camino = router.camino(extremos.get(0), extremos.get(1), ahora, 40);
            assertEquals(13, camino.size());
            assertEquals(12, router.calcularKm(extremos.get(0), extremos.get(1), ahora, 40));
            for (int i = 1; i < camino.size() - 1; i++) {
                var p = camino.get(i);
                assertTrue(p.x() > 0 && p.x() < 70 && p.y() > 0 && p.y() < 50);
            }
        }
    }
    @Test void losClientesEnLasCuatroEsquinasSiguenSiendoAccesibles() {
        for (var esquina : List.of(new Ubicacion(0, 0), new Ubicacion(0, 50), new Ubicacion(70, 0), new Ubicacion(70, 50))) {
            var camino = router.camino(new Ubicacion(27, 14), esquina, ahora, 40);
            assertEquals(esquina, camino.get(camino.size() - 1));
            assertEquals(camino.size() - 1, router.calcularKm(new Ubicacion(27, 14), esquina, ahora, 40));
            assertFalse(router.camino(esquina, new Ubicacion(27, 14), ahora, 40).isEmpty());
        }
    }
}
