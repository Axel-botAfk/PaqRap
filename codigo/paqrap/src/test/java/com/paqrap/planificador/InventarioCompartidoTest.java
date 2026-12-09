package com.paqrap.planificador;

import com.paqrap.modelo.*;
import com.paqrap.planificador.ruteo.*;
import org.junit.jupiter.api.Test;
import java.time.LocalDateTime;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;

/**
 * La inserción por holgura solo recalcula las opciones de los pedidos que tenían a la unidad
 * recién tocada entre sus candidatas, pero el stock de un almacén es de todas. Una opción
 * calculada antes de que otra unidad vaciara el almacén no se puede aplicar a ciegas.
 */
class InventarioCompartidoTest {
    private static final LocalDateTime RELOJ = LocalDateTime.of(2026, 12, 8, 12, 0);

    @Test void unaOpcionQueYaNoTieneStockSeRecalculaEnLugarDeReventar() {
        Almacen intermedio = Almacen.intermedio("INT", new Ubicacion(10, 10), 10);
        Almacen central = Almacen.central("CENTRAL", new Ubicacion(60, 40));
        // La bicicleta no puede llevar el pedido de ocho, así que ese pedido no la tiene entre
        // sus candidatas y no se recalcula cuando ella retira cuatro del intermedio.
        Vehiculo bici = new Vehiculo("TB01", TipoVehiculo.BICICLETA, EstadoVehiculo.DISPONIBLE,
                new Ubicacion(10, 10));
        Vehiculo auto = new Vehiculo("TA01", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE,
                new Ubicacion(10, 10));
        Pedido justo = new Pedido("P1", "C1", new Ubicacion(10, 14), 4, RELOJ, 1);
        Pedido holgado = new Pedido("P2", "C2", new Ubicacion(10, 16), 8, RELOJ, 8);
        EstadoOperacion estado = new EstadoOperacion(RELOJ, List.of(justo, holgado),
                List.of(intermedio, central), List.of(bici, auto));

        Solucion plan = assertDoesNotThrow(() -> new InsercionPorHolgura(
                new EnrutadorBloqueos(MapaBloqueos.vacio())).planificar(estado, new Parametros(1, .3, 7)));

        assertTrue(plan.getPedidosNoAsignados().isEmpty());
        Ruta delHolgado = plan.getRutas().stream()
                .filter(r -> r.getPedidos().contains(holgado)).findFirst().orElseThrow();
        assertEquals("CENTRAL", delHolgado.getAlmacen().getId());
    }
}
