package com.paqrap.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.paqrap.api.ApiModels.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.time.LocalDateTime;
import java.util.ArrayList;
import static org.junit.jupiter.api.Assertions.*;

class RetornoApiTest {
    @TempDir Path carpeta;

    @Test @Timeout(30)
    void publicaElRegresoTambienSinPedidosEnLasSimulaciones() throws Exception {
        Files.writeString(carpeta.resolve("ventas.203009.txt"), "01d08h00m:31,14,c0001,24,36\n");
        Files.writeString(carpeta.resolve("bloqueo.3009.txt"), "");
        // La operación día a día no se crea así (se abre sola y sin catálogo): su regreso se prueba
        // en OperacionDiariaTest.
        for (Escenario escenario : new Escenario[] {Escenario.PERIODO_5_DIAS, Escenario.COLAPSO}) {
            var servicio = new EjecucionesService(new DatosService(carpeta.toString()),
                new EventosWebSocket(new ObjectMapper()), new RelojSimulado());
            try {
                var corrida = servicio.crear(new CrearEjecucionRequest(escenario, Algoritmo.TABU,
                    LocalDateTime.of(2030, 9, 1, 8, 0), escenario == Escenario.COLAPSO ? 1 : null, 7L));
                long finEspera = System.nanoTime() + 8_000_000_000L;
                do {
                    corrida = servicio.consultar(corrida.id());
                    if (corrida.estado() == Estado.TERMINADA || corrida.estado() == Estado.FALLIDA) break;
                    Thread.sleep(5);
                } while (System.nanoTime() < finEspera);
                assertEquals(Estado.TERMINADA, corrida.estado(), escenario.name());
                var historial = new ArrayList<PlanVista>();
                long desde = 0;
                while (true) {
                    var pagina = servicio.planes(corrida.id(), desde);
                    historial.addAll(pagina.planes());
                    if (pagina.planes().isEmpty()) break;
                    desde = pagina.siguiente();
                }
                var regreso = historial.stream().filter(PlanVista::soloRetorno).flatMap(p -> p.trayectos().stream())
                    .filter(t -> t.pasos().stream().anyMatch(p -> p.hito().equals("FIN_RETORNO"))).findFirst().orElseThrow();
                assertTrue(regreso.vehiculoId().startsWith("TA"));
                var unidad = corrida.vehiculos().stream().filter(v -> v.id().equals(regreso.vehiculoId())).findFirst().orElseThrow();
                assertEquals(new Coordenada(27, 14), unidad.ubicacion());
                assertEquals("ALM-CENTRAL", unidad.origenId());
                assertNull(unidad.retornoId());
                assertFalse(unidad.retornando());
                assertEquals(8.0, unidad.kmRecorridos(), .0001);
                assertEquals(8.0, corrida.resumen().distanciaTotalKm(), .0001);
                assertEquals(64.0, corrida.resumen().costoTotal(), .0001);
                assertEquals(1, corrida.resumen().pedidosOriginalesCompletos());
                assertTrue(historial.stream().filter(PlanVista::soloRetorno).allMatch(p -> p.rutas().isEmpty()));
            } finally { servicio.detener(); }
        }
    }

    @Test @Timeout(30)
    void alFinalizarEnUnIntermedioActualizaElAlmacenDeReferencia() throws Exception {
        Files.writeString(carpeta.resolve("ventas.203009.txt"), "01d08h00m:68,48,c0001,24,36\n");
        Files.writeString(carpeta.resolve("bloqueo.3009.txt"), "");
        var servicio = new EjecucionesService(new DatosService(carpeta.toString()),
                new EventosWebSocket(new ObjectMapper()), new RelojSimulado());
        try {
            var corrida = servicio.crear(new CrearEjecucionRequest(Escenario.COLAPSO,
                    Algoritmo.TABU, LocalDateTime.of(2030, 9, 1, 8, 0), 1, 7L));
            long finEspera = System.nanoTime() + 8_000_000_000L;
            do {
                corrida = servicio.consultar(corrida.id());
                if (corrida.estado() == Estado.TERMINADA || corrida.estado() == Estado.FALLIDA) break;
                Thread.sleep(5);
            } while (System.nanoTime() < finEspera);
            assertEquals(Estado.TERMINADA, corrida.estado());
            assertTrue(servicio.fotogramas(corrida.id(), 0).fotogramas().stream()
                    .flatMap(f -> f.vehiculos().stream())
                    .anyMatch(v -> v.retornando() && "ALM-ESTE".equals(v.retornoId())));
            var unidad = corrida.vehiculos().stream()
                    .filter(v -> v.ubicacion().equals(new Coordenada(57, 27)))
                    .findFirst().orElseThrow();
            assertEquals("ALM-ESTE", unidad.origenId());
            assertNull(unidad.retornoId());
            assertFalse(unidad.retornando());
        } finally { servicio.detener(); }
    }
}
