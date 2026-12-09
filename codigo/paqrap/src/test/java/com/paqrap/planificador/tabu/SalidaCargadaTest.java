package com.paqrap.planificador.tabu;

import com.paqrap.datos.DatosCaso;
import com.paqrap.escenarios.Escenario;
import com.paqrap.modelo.Almacen;
import com.paqrap.modelo.TipoVehiculo;
import com.paqrap.modelo.Pedido;
import com.paqrap.modelo.Ruta;
import com.paqrap.modelo.Solucion;
import com.paqrap.planificador.Evaluador;
import com.paqrap.planificador.Parametros;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Al arrancar la operación toda la flota está en el almacén central, que tiene producto de sobra.
 * Ninguna unidad debe salir de ahí vacía para ir a cargar a un intermedio.
 *
 * Con distancia Manhattan, si el intermedio queda "de camino" entre el central y el cliente,
 * pasar por él mide exactamente lo mismo que ir directo: el costo y la hora de llegada empatan y
 * el objetivo no ve diferencia. La prueba pone clientes justo en esa sombra de cada intermedio.
 */
class SalidaCargadaTest {
    private static final LocalDateTime AHORA = LocalDateTime.of(2026, 9, 8, 8, 0);

    @Test
    void laFlotaQueEstaEnElCentralSaleCargadaDeAhi() {
        List<Pedido> pedidos = new ArrayList<>();
        int n = 0;
        // Detrás del almacén Este (57, 27), visto desde el central (27, 14).
        for (int[] p : new int[][] {{60, 35}, {62, 30}, {58, 40}, {65, 33}, {68, 45}, {59, 29}}) {
            pedidos.add(Escenario.pedido("E-" + (++n), p[0], p[1], 3, AHORA, 12));
        }
        // Detrás del almacén Nor Oeste (12, 38): al noroeste del central.
        for (int[] p : new int[][] {{10, 42}, {8, 40}, {5, 45}, {11, 48}, {3, 39}}) {
            pedidos.add(Escenario.pedido("N-" + (++n), p[0], p[1], 2, AHORA, 12));
        }
        // Y algunos cerca del central, que no deberían cambiar nada.
        for (int[] p : new int[][] {{30, 16}, {24, 10}, {35, 8}}) {
            pedidos.add(Escenario.pedido("C-" + (++n), p[0], p[1], 4, AHORA, 8));
        }

        Escenario escenario = Escenario.pequeno(AHORA)
                .conVehiculos(DatosCaso.flotaEn(DatosCaso.UBICACION_CENTRAL))
                .conPedidos(pedidos);
        Evaluador evaluador = new Evaluador(escenario.distancias());
        // Los mismos parámetros que usa la operación día a día en el servidor.
        Parametros parametros = Parametros.constructor(8, 0.30, 20260901L)
                .penalidadEspera(80.0)
                .iteracionesTabu(120)
                .tenenciaTabu(8)
                .tamanoMuestraVecindario(40)
                .iteracionesSinMejora(25)
                .construir();

        Solucion plan = new BusquedaTabu(evaluador).planificar(escenario.estado(), parametros);

        List<String> salidasVacias = new ArrayList<>();
        Set<String> conPrimerViaje = new HashSet<>();
        for (Ruta viaje : plan.getRutas()) {
            String unidad = viaje.getVehiculo().getId();
            if (!conPrimerViaje.add(unidad) || viaje.saleYaCargado()) {
                continue;
            }
            if (!viaje.getAlmacen().getId().equals(DatosCaso.ID_CENTRAL)) {
                salidasVacias.add(unidad + " sale del central vacía a cargar en "
                        + viaje.getAlmacen().getId());
            }
        }
        assertTrue(salidasVacias.isEmpty(), String.join("\n", salidasVacias));
    }

    /** Si donde está la unidad no queda stock, ir a cargar a otro almacén sigue siendo lo correcto. */
    @Test
    void siSuAlmacenNoTieneStockVaACargarAOtro() {
        Almacen vacio = Almacen.intermedio(DatosCaso.ID_NOR_OESTE, DatosCaso.UBICACION_NOR_OESTE, 0);
        Escenario escenario = Escenario.pequeno(AHORA)
                .conAlmacenes(List.of(DatosCaso.almacenes().get(0), vacio))
                .conVehiculos(List.of(Escenario.unidad(TipoVehiculo.AUTO, 1, DatosCaso.UBICACION_NOR_OESTE)))
                .conPedidos(List.of(Escenario.pedido("P-1", 15, 40, 3, AHORA, 18)));
        Evaluador evaluador = new Evaluador(escenario.distancias());

        Solucion plan = new BusquedaTabu(evaluador).planificar(escenario.estado(),
                Parametros.constructor(8, 0.30, 7L).iteracionesTabu(40).construir());

        assertEquals(1, plan.getRutas().size());
        assertEquals(DatosCaso.ID_CENTRAL, plan.getRutas().get(0).getAlmacen().getId());
        assertTrue(evaluador.evaluarPlan(plan, escenario.estado()).factible());
    }
}
