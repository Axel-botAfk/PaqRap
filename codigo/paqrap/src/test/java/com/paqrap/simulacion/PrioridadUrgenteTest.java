package com.paqrap.simulacion;

import com.paqrap.modelo.*;
import com.paqrap.planificador.*;
import com.paqrap.planificador.ruteo.*;
import com.paqrap.planificador.tabu.BusquedaTabu;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Un grupo urgente que llega cuando la flota ya salió hacia pedidos holgados tiene que poder
 * llevarse unidades: partido a la medida de la flota desde que llega, y desviando a las que van
 * cargadas hacia clientes que todavía tienen tiempo.
 */
class PrioridadUrgenteTest {
    private static final LocalDateTime INICIO = LocalDateTime.of(2026, 12, 8, 12, 0);
    private static final Almacen CENTRAL = Almacen.central("CENTRAL", new Ubicacion(27, 14));
    private static final CalculadorDistancia DISTANCIA = new EnrutadorBloqueos(MapaBloqueos.vacio());

    @Test void unPedidoMasGrandeQueCualquierUnidadEntraPartidoASuMedida() {
        List<List<Pedido>> vistos = new ArrayList<>();
        Planificador mira = (estado, parametros) -> {
            vistos.add(estado.getPedidos());
            Solucion s = new Solucion();
            s.agregarPedidosNoAsignados(estado.getPedidos());
            return s;
        };
        Pedido grande = new Pedido("P1", "C1", new Ubicacion(40, 20), 90, INICIO, 36);
        new Simulador(mira, DISTANCIA, List.of(CENTRAL), new Parametros(1, .3, 7),
                Duration.ofMinutes(30), false)
                .correr(INICIO, Duration.ofMinutes(10), List.of(grande), List.of(auto("TA01")));

        List<Integer> cantidades = vistos.get(0).stream().map(Pedido::getCantidad).toList();
        assertEquals(List.of(24, 24, 24, 18), cantidades);
        assertTrue(vistos.get(0).stream().allMatch(p -> p.getIdOriginal().equals("P1")));
    }

    @Test void cadaUnidadLibreDaParaUnaSolaParticionPorCorte() {
        // Cinco pedidos de ocho que nadie toma y una sola bicicleta libre (el auto lleva los ocho
        // enteros, así que no da motivo para partir): partirlos todos a la medida de la bicicleta
        // solo multiplicaba la cola, porque ella se lleva una parte y nada más.
        List<Integer> colas = new ArrayList<>();
        Planificador nadieToma = (estado, parametros) -> {
            colas.add(estado.getPedidos().size());
            Solucion s = new Solucion();
            s.agregarPedidosNoAsignados(estado.getPedidos());
            return s;
        };
        List<Pedido> pedidos = new ArrayList<>();
        for (int i = 1; i <= 5; i++) {
            pedidos.add(new Pedido("P" + i, "C" + i, new Ubicacion(30, 14 + i), 8, INICIO, 36));
        }
        new Simulador(nadieToma, DISTANCIA, List.of(CENTRAL), new Parametros(1, .3, 7),
                Duration.ofMinutes(30), false)
                .correr(INICIO, Duration.ofMinutes(50), pedidos, List.of(auto("TA01"),
                        new Vehiculo("TB01", TipoVehiculo.BICICLETA, EstadoVehiculo.DISPONIBLE,
                                CENTRAL.getUbicacion())));

        assertEquals(List.of(5, 6), colas);
    }

    @Test void loUrgenteDesviaALaUnidadQueIbaCargadaHaciaLoHolgado() {
        // Los dos autos salen cargados hacia el este, cada uno con 24 productos de 36 horas. A los veinte
        // minutos entra un pedido de cuatro horas en el otro extremo: terminando lo del este y
        // volviendo a cargar ya no llegan, así que solo se atiende si uno se desvía.
        Pedido holgado = new Pedido("P1", "C1", new Ubicacion(67, 14), 24, INICIO, 36);
        Pedido otroHolgado = new Pedido("P3", "C3", new Ubicacion(67, 15), 24, INICIO, 36);
        Pedido urgente = new Pedido("P2", "C2", new Ubicacion(1, 49), 24, INICIO.plusMinutes(20), 4);
        Evaluador evaluador = new Evaluador(DISTANCIA);
        ResumenSimulacion resumen = new Simulador(new BusquedaTabu(evaluador), DISTANCIA,
                List.of(CENTRAL), Parametros.constructor(4, .3, 7).iteracionesTabu(30).construir(),
                Duration.ofMinutes(30), false)
                .conIntervaloMinimo(Duration.ofMinutes(15))
                .correr(INICIO, Duration.ofHours(8), List.of(holgado, otroHolgado, urgente),
                        List.of(auto("TA01"), auto("TA02")));

        int urgenteEnPlazo = resumen.entregas().stream()
                .filter(e -> e.pedido().getIdOriginal().equals("P2") && e.enPlazo())
                .mapToInt(e -> e.pedido().getCantidad()).sum();
        assertEquals(24, urgenteEnPlazo);
        assertFalse(resumen.huboColapso());
    }

    private Vehiculo auto(String id) {
        return new Vehiculo(id, TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE, CENTRAL.getUbicacion());
    }
}
