package com.paqrap.simulacion;

import com.paqrap.modelo.*;
import com.paqrap.planificador.*;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Antes de la primera recarga, un intermedio que ya despachó parte de su stock debe seguir
 * cargando lo que le queda. El planificador arma sus rutas con los almacenes que recibe en
 * el estado (la foto del corte), igual que GRASP, tabú y ALNS.
 */
class StockDelPrimerDiaTest {
    private final LocalDateTime inicio = LocalDateTime.of(2028, 7, 9, 8, 0);
    private final Almacen central = Almacen.central("CENTRAL", new Ubicacion(0, 0));
    private final Almacen intermedio = Almacen.intermedio("I", new Ubicacion(2, 0), 30);

    @Test void elIntermedioSigueCargandoLoQueLeQuedaElPrimerDia() {
        var simulador = new Simulador((estado, parametros) -> {
            Solucion solucion = new Solucion();
            if (!estado.getPedidos().isEmpty()) {
                Almacen foto = estado.getAlmacenes().stream()
                        .filter(a -> a.getId().equals("I")).findFirst().orElseThrow();
                Ruta ruta = new Ruta("R1", foto, estado.getVehiculos().get(0));
                ruta.insertarPedido(0, estado.getPedidos().get(0));
                solucion.agregarRuta(ruta);
            }
            return solucion;
        }, (a, b, salida, velocidad) -> Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()),
                List.of(central, intermedio), new Parametros(1, .3, 42),
                Duration.ofMinutes(30), false);

        List<Pedido> pedidos = List.of(
                new Pedido("P1", "c1", new Ubicacion(3, 0), 20, inicio, 8),
                new Pedido("P2", "c2", new Ubicacion(3, 0), 8, inicio.plusHours(1), 8));
        List<Vehiculo> flota = List.of(
                new Vehiculo("TA01", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE, intermedio.getUbicacion()),
                new Vehiculo("TA02", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE, intermedio.getUbicacion()));

        ResumenSimulacion resumen = simulador.correr(inicio, Duration.ofHours(4), pedidos, flota);

        // Quedaban 10 tras el primer despacho: el segundo, de 8, cabe.
        assertEquals(2, resumen.pedidosEntregados());
        assertTrue(resumen.vencidos().isEmpty());
    }
}
