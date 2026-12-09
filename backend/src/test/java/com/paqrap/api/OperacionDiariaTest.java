package com.paqrap.api;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.paqrap.api.ApiModels.Algoritmo;
import com.paqrap.api.ApiModels.CrearEjecucionRequest;
import com.paqrap.api.ApiModels.EjecucionVista;
import com.paqrap.api.ApiModels.Escenario;
import com.paqrap.api.ApiModels.Estado;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

/**
 * La operación día a día: se abre sola, corre a tiempo real con Sa = Sc = 20 s, empieza vacía y
 * replanifica en el corte siguiente a cada pedido o bloqueo que se registra.
 */
class OperacionDiariaTest {
    /** 2031-07-01 08:00 en Lima. */
    private static final long INICIO_MS = LocalDateTime.of(2031, 7, 1, 8, 0)
            .atZone(EjecucionesService.ZONA_POR_DEFECTO).toInstant().toEpochMilli();

    @TempDir Path carpeta;
    EjecucionesService servicio;
    PedidosManuales pedidos;
    final RelojAcelerado reloj = new RelojAcelerado(INICIO_MS + 7_000);

    @BeforeEach
    void preparar() throws Exception {
        // El catálogo tiene ventas y bloqueos de ese mes: la operación no debe tomar ninguno.
        Files.writeString(carpeta.resolve("ventas.203107.txt"), "01d08h05m:27,15,cCatalogo,1,36\n");
        Files.writeString(carpeta.resolve("bloqueo.3107.txt"), "01d08h00m-01d20h00m:10,10,10,20\n");
        servicio = new EjecucionesService(new DatosService(carpeta.toString()),
                new EventosWebSocket(new ObjectMapper()), reloj);
        pedidos = new PedidosManuales("");
    }

    @AfterEach
    void cerrar() { servicio.detener(); }

    @Test
    void seAbreATiempoRealSinDatosDelCatalogoYNoSeConfigura() throws Exception {
        EjecucionVista operacion = servicio.abrirOperacionDiaria();
        assertEquals(Escenario.OPERACION_DIARIA, operacion.escenario());
        assertEquals(LocalDateTime.of(2031, 7, 1, 8, 0, 20), operacion.inicio(),
                "arranca en el siguiente múltiplo de Sa del reloj de pared");
        assertEquals(operacion.id(), servicio.abrirOperacionDiaria().id(), "solo hay una");
        assertEquals(operacion.id(), servicio.activas(Escenario.OPERACION_DIARIA).get(0).id());
        assertEquals("OPERACION_AUTOMATICA", assertThrows(ApiException.class, () ->
                servicio.crear(new CrearEjecucionRequest(Escenario.OPERACION_DIARIA, Algoritmo.TABU,
                        LocalDateTime.of(2031, 7, 1, 0, 0), null, 7L))).codigo());

        esperar(() -> servicio.consultar(operacion.id()).ritmo().ventana() >= 3);
        var vista = servicio.consultar(operacion.id());
        assertEquals(Estado.EN_CURSO, vista.estado());
        assertEquals(20_000, vista.ritmo().saMs());
        assertEquals(20.0 / 60, vista.ritmo().minutosPorVentana(), 1e-9);
        assertEquals(1, vista.ritmo().velocidad());
        assertTrue(servicio.planes(operacion.id(), 0).planes().isEmpty(),
                "sin pedidos registrados no hay nada que planificar");
        assertTrue(servicio.bloqueos(operacion.id()).isEmpty());
        assertEquals("OPERACION_SIN_PAUSA", assertThrows(ApiException.class,
                () -> servicio.pausar(operacion.id())).codigo());
    }

    @Test
    void unPedidoSinFechaEntraAlPlanDelCorteSiguiente() throws Exception {
        UUID id = servicio.abrirOperacionDiaria().id();
        esperar(() -> servicio.consultar(id).ritmo().ventana() >= 1);

        LocalDateTime antes = servicio.ahora().truncatedTo(ChronoUnit.MINUTES);
        var alta = servicio.registrarPedido(id, PedidosManualesTest.solicitud(UUID.randomUUID(), null, id), pedidos);
        assertTrue(!alta.fechaRegistro().isBefore(antes), "sin fecha se registra «ahora»");
        assertTrue(alta.fechaRegistro().isBefore(antes.plusMinutes(2)));

        var pasado = servicio.registrarPedido(id, PedidosManualesTest.solicitud(UUID.randomUUID(),
                LocalDateTime.of(2031, 6, 30, 9, 0), id), pedidos);
        assertTrue(!pasado.fechaRegistro().isBefore(antes), "una fecha pasada pasa a «ahora»");

        LocalDateTime futura = LocalDateTime.of(2031, 7, 1, 10, 0);
        var programado = servicio.registrarPedido(id, PedidosManualesTest.solicitud(UUID.randomUUID(),
                futura, id), pedidos);
        assertEquals(futura, programado.fechaRegistro(), "una fecha futura se respeta");

        // El reintento con la misma clave no duplica aunque «ahora» ya haya cambiado.
        var clave = UUID.randomUUID();
        var primera = servicio.registrarPedido(id, PedidosManualesTest.solicitud(clave, null, id), pedidos);
        reloj.avanzar(120_000);
        assertEquals(primera, servicio.registrarPedido(id, PedidosManualesTest.solicitud(clave, null, id), pedidos));

        esperar(() -> servicio.planes(id, 0).planes().stream().anyMatch(plan ->
                plan.rutas().stream().flatMap(r -> r.paradas().stream()).anyMatch(p -> p.id().equals(alta.id()))
                        || plan.noAsignados().stream().anyMatch(p -> p.id().equals(alta.id()))));
        var primerPlan = servicio.planes(id, 0).planes().get(0);
        assertTrue(Math.abs(ChronoUnit.SECONDS.between(alta.fechaRegistro(), primerPlan.reloj())) <= 80,
                "se planifica en el corte siguiente, no media hora después: " + primerPlan.reloj());
        assertTrue(servicio.planes(id, 0).planes().stream().flatMap(p -> p.rutas().stream())
                .flatMap(r -> r.paradas().stream()).noneMatch(p -> p.id().startsWith("P-")),
                "no se atienden ventas del catálogo");
        assertTrue(servicio.planes(id, 0).planes().stream()
                .filter(plan -> plan.reloj().isBefore(futura))
                .flatMap(p -> p.rutas().stream()).flatMap(r -> r.paradas().stream())
                .noneMatch(p -> p.id().equals(programado.id())), "el programado espera a su hora");
    }

    @Test
    void archivoDelCursoSeSumaSinDuplicarYBloqueoEnVivo() throws Exception {
        UUID id = servicio.abrirOperacionDiaria().id();
        esperar(() -> servicio.consultar(id).ritmo().ventana() >= 1);
        String archivo = """
                01d07h00m:20,20,c0001,3,8
                01d11h30m:30,25,c0002,2,12
                # comentario
                01d12h00m:30,25,c0003,2,24
                mal formado
                """;
        var carga = servicio.cargarPedidos(id, "ventas.203107.txt", archivo, pedidos);
        assertEquals(4, carga.leidas());
        assertEquals(2, carga.registrados());
        assertEquals(1, carga.ajustados(), "la línea de las 07:00 ya pasó y se registra ahora");
        assertEquals(2, carga.descartados(), "plazo de 24 h y línea mal formada");
        assertEquals(5, carga.errores().get(1).numero());
        assertEquals(LocalDateTime.of(2031, 7, 1, 11, 30), carga.ultimaRecepcion());

        var otraVez = servicio.cargarPedidos(id, "ventas.203107.txt", archivo, pedidos);
        assertEquals(0, otraVez.registrados());
        assertEquals(2, otraVez.repetidos());
        assertEquals(2, pedidos.todos().size());

        var bloqueos = servicio.registrarBloqueos(id, "bloqueo.3107.txt", """
                01d00h00m-01d01h00m:05,05,05,10
                01d09h00m-01d15h00m:15,10,15,30
                """);
        assertEquals(1, bloqueos.aceptados().size());
        assertEquals(1, bloqueos.rechazados().size(), "el que ya terminó no se aplica");
        assertEquals(21, servicio.bloqueos(id).get(0).nodos().size());
        assertTrue(servicio.eventosOperacion(id, 0).eventos().stream()
                .anyMatch(e -> e.tipo().equals("BLOQUEO_REGISTRADO")));
        assertThrows(ApiException.class, () -> servicio.registrarBloqueos(id, null, "01d00h00m-01d01h00m:05,05,05,10"));
        esperar(() -> !servicio.planes(id, 0).planes().isEmpty());
    }

    @Test
    void detenerLaOperacionAbreOtraLimpia() throws Exception {
        UUID id = servicio.abrirOperacionDiaria().id();
        esperar(() -> servicio.consultar(id).ritmo().ventana() >= 1);
        servicio.registrarPedido(id, PedidosManualesTest.solicitud(UUID.randomUUID(), null, id), pedidos);
        servicio.registrarBloqueos(id, null, "01d09h00m-01d15h00m:15,10,15,30");
        assertEquals(Estado.CANCELADA, servicio.cancelar(id).estado());

        var activas = servicio.activas(Escenario.OPERACION_DIARIA);
        assertEquals(1, activas.size());
        UUID nueva = activas.get(0).id();
        assertNotEquals(id, nueva);
        esperar(() -> servicio.consultar(nueva).ritmo().ventana() >= 3);
        assertTrue(servicio.planes(nueva, 0).planes().isEmpty());
        assertTrue(servicio.bloqueos(nueva).isEmpty());
        assertNull(servicio.consultar(nueva).resumen());
    }

    @Test
    void trasEntregarLaUnidadRegresaAlCentralEnLaOperacion() throws Exception {
        UUID id = servicio.abrirOperacionDiaria().id();
        esperar(() -> servicio.consultar(id).ritmo().ventana() >= 1);
        var alta = servicio.registrarPedido(id, new ApiModels.NuevoPedidoRequest(UUID.randomUUID(), "c0001",
                new ApiModels.NodoPedidoRequest(31, 14), 24, 36, null, id), pedidos);

        // Con cortes de 20 s, más cortos que una cuadra, la unidad tiene que salir, entregar y volver.
        esperar(() -> todosLosPlanes(id).stream().filter(ApiModels.PlanVista::soloRetorno)
                .flatMap(p -> p.trayectos().stream())
                .anyMatch(t -> t.pasos().stream().anyMatch(p -> p.hito().equals("FIN_RETORNO"))), 6000);
        var regreso = todosLosPlanes(id).stream().filter(ApiModels.PlanVista::soloRetorno)
                .flatMap(p -> p.trayectos().stream())
                .filter(t -> t.pasos().stream().anyMatch(p -> p.hito().equals("FIN_RETORNO"))).findFirst().orElseThrow();
        assertTrue(regreso.vehiculoId().startsWith("TA"), "lo lleva un auto: " + regreso.vehiculoId());
        var entrega = todosLosPlanes(id).stream().flatMap(p -> p.trayectos().stream())
                .flatMap(t -> t.pasos().stream()).filter(p -> alta.id().equals(p.pedidoId())).findFirst();
        assertTrue(entrega.isPresent(), "la entrega aparece en los trayectos");
        esperar(() -> servicio.consultar(id).vehiculos().stream().anyMatch(v -> v.id().equals(regreso.vehiculoId())
                && !v.retornando() && v.ubicacion().equals(new ApiModels.Coordenada(27, 14))));
        var unidad = servicio.consultar(id).vehiculos().stream()
                .filter(v -> v.id().equals(regreso.vehiculoId())).findFirst().orElseThrow();
        assertEquals("ALM-CENTRAL", unidad.origenId());
        assertNull(unidad.retornoId());
        assertEquals(Estado.EN_CURSO, servicio.consultar(id).estado(), "la operación sigue abierta");
    }

    /** Las dos rondas de la prueba del curso: la segunda obliga a replanificar con plazo de 4 h. */
    @Test
    void enLaRondaUrgenteLasPartesSeAjustanALasMotosLibres() throws Exception {
        UUID id = servicio.abrirOperacionDiaria().id();
        esperar(() -> servicio.consultar(id).ritmo().ventana() >= 1);
        StringBuilder ronda1 = new StringBuilder();
        StringBuilder ronda2 = new StringBuilder();
        int[] columnas = {69, 68, 67, 66, 65, 64, 63, 62};
        for (int fila : new int[] {49, 47}) {
            for (int i = 0; i < 8; i++) {
                ronda1.append("01d08h01m:").append(columnas[i]).append(',').append(fila)
                        .append(",c99").append(fila).append(i).append(",90,36\n");
                ronda2.append("01d08h11m:").append(i + 1).append(',').append(fila)
                        .append(",c98").append(fila).append(i).append(",70,4\n");
            }
        }
        assertEquals(16, servicio.cargarPedidos(id, "ventas.203107.txt", ronda1.toString(), pedidos).registrados());
        assertEquals(16, servicio.cargarPedidos(id, "ventas.203107.txt", ronda2.toString(), pedidos).registrados());
        // Los autos no alcanzan solos la ronda urgente: sus partes se ajustan a las motos libres.
        esperar(() -> todosLosPlanes(id).stream().anyMatch(p -> p.rutas().stream()
                .filter(r -> r.vehiculoId().startsWith("TM"))
                .anyMatch(r -> r.paradas().stream().anyMatch(x -> x.destino().x() <= 8))), 12_000);
        var ultimo = servicio.consultar(id);
        assertTrue(ultimo.rutas().stream().filter(r -> r.paradas().stream().anyMatch(x -> x.destino().x() <= 8))
                .flatMap(r -> r.paradas().stream()).filter(x -> x.destino().x() <= 8)
                .allMatch(x -> x.cantidad() <= 24), "ninguna parte supera la capacidad de un auto");
    }

    private java.util.List<ApiModels.PlanVista> todosLosPlanes(UUID id) {
        var todos = new java.util.ArrayList<ApiModels.PlanVista>();
        long desde = 0;
        while (true) {
            var pagina = servicio.planes(id, desde);
            if (pagina.planes().isEmpty()) return todos;
            todos.addAll(pagina.planes());
            desde = pagina.siguiente();
        }
    }

    private static void esperar(BooleanSupplier condicion) throws InterruptedException {
        esperar(condicion, 1500);
    }

    private static void esperar(BooleanSupplier condicion, int intentos) throws InterruptedException {
        for (int i = 0; i < intentos; i++) {
            if (condicion.getAsBoolean()) return;
            Thread.sleep(10);
        }
        fail("La condición no se cumplió a tiempo.");
    }

    /** Avanza lo que se le pide dormir, pero solo espera un milisegundo real por llamada. */
    static final class RelojAcelerado implements Marcapasos.Reloj {
        private final AtomicLong ahora;
        RelojAcelerado(long inicio) { ahora = new AtomicLong(inicio); }
        @Override public long ahoraMs() { return ahora.get(); }
        @Override public void dormir(long ms) throws InterruptedException {
            Thread.sleep(1);
            ahora.addAndGet(ms);
        }
        void avanzar(long ms) { ahora.addAndGet(ms); }
    }
}
