package com.paqrap.simulacion;

import com.paqrap.modelo.*;
import com.paqrap.planificador.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RetornoAutomaticoTest {
    private final LocalDateTime inicio = LocalDateTime.of(2026, 9, 1, 8, 0);
    private final Almacen central = Almacen.central("CENTRAL", new Ubicacion(0, 0));

    private List<Vehiculo> correr(Almacen intermedio, List<Trayecto> observados,
            List<Map<String, String>> retornos, List<Vehiculo> flota, List<Pedido> pedidos) {
        return correr(intermedio, observados, retornos, flota, pedidos, Duration.ofMinutes(30));
    }

    private List<Vehiculo> correr(Almacen intermedio, List<Trayecto> observados,
            List<Map<String, String>> retornos, List<Vehiculo> flota, List<Pedido> pedidos,
            Duration intervalo) {
        List<Almacen> almacenes = intermedio == null ? List.of(central) : List.of(central, intermedio);
        List<Vehiculo> ultima = new ArrayList<>();
        var simulador = new Simulador((estado, parametros) -> {
            Solucion solucion = new Solucion();
            if (!estado.getPedidos().isEmpty()) {
                Vehiculo disponible = estado.getVehiculos().get(0);
                Ruta ruta = new Ruta("R1", central, disponible, disponible.getCargaABordo() > 0);
                ruta.insertarPedido(0, estado.getPedidos().get(0));
                solucion.agregarRuta(ruta);
            }
            return solucion;
        }, (a, b, salida, velocidad) -> Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()),
                almacenes, new Parametros(1, .3, 42), intervalo, false)
                .observadoPor(new Observador() {
                    public void alPlanificar(LocalDateTime reloj, EstadoOperacion estado,
                            Solucion plan, MedicionDePlanificacion medicion, AvanceDeLaOperacion avance) { }
                    public void alEjecutar(LocalDateTime desde, LocalDateTime hasta, List<Trayecto> trayectos) {
                        observados.addAll(trayectos);
                    }
                    public void alRetornos(Map<String, String> destinos) { retornos.add(destinos); }
                    public void alAvanzar(LocalDateTime reloj, List<Vehiculo> vehiculos) {
                        ultima.clear(); ultima.addAll(vehiculos);
                    }
                });
        simulador.correr(inicio, Duration.ofHours(4), pedidos, flota);
        return ultima;
    }

    @Test void unidadVaciaVuelveAlIntermedioConStockYPublicaSuRecorrido() {
        List<Trayecto> pasos = new ArrayList<>();
        List<Map<String, String>> retornos = new ArrayList<>();
        Pedido pedido = new Pedido("P1", "c1", new Ubicacion(2, 0), 1, inicio, 8);
        Vehiculo unidad = new Vehiculo("TA01", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE,
                central.getUbicacion());
        List<Vehiculo> finalizadas = correr(Almacen.intermedio("I", new Ubicacion(3, 0), 10),
                pasos, retornos, List.of(unidad), List.of(pedido));
        assertEquals(new Ubicacion(3, 0), finalizadas.get(0).getUbicacion());
        assertEquals(0, finalizadas.get(0).getCargaABordo());
        assertTrue(pasos.stream().flatMap(t -> t.pasos().stream())
                .anyMatch(p -> p.hito() == Trayecto.Hito.INICIO_RETORNO));
        assertTrue(pasos.stream().flatMap(t -> t.pasos().stream())
                .anyMatch(p -> p.hito() == Trayecto.Hito.FIN_RETORNO
                        && p.ubicacion().equals(new Ubicacion(3, 0))));
    }

    @Test void sinStockIntermedioRegresaAlCentralYUnaUnidadSinEntregasNoSeMueve() {
        Pedido pedido = new Pedido("P1", "c1", new Ubicacion(2, 0), 1, inicio, 8);
        Vehiculo unidad = new Vehiculo("TA01", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE,
                central.getUbicacion());
        List<Vehiculo> finalizadas = correr(Almacen.intermedio("I", new Ubicacion(3, 0), 0),
                new ArrayList<>(), new ArrayList<>(), List.of(unidad), List.of(pedido));
        assertEquals(central.getUbicacion(), finalizadas.get(0).getUbicacion());
        Vehiculo sinEntregas = new Vehiculo("TA02", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE,
                new Ubicacion(5, 5));
        assertEquals(sinEntregas.getUbicacion(), correr(null, new ArrayList<>(), new ArrayList<>(),
                List.of(sinEntregas), List.of()).get(0).getUbicacion());
    }

    @Test void entregaSobreAlmacenPublicaLlegadaSinKmDeRetornoInventados() {
        Almacen intermedio = Almacen.intermedio("I", new Ubicacion(2, 0), 10);
        List<Trayecto> trayectos = new ArrayList<>();
        List<Vehiculo> finales = correr(intermedio, trayectos, new ArrayList<>(),
                List.of(new Vehiculo("TA01", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE,
                        central.getUbicacion())),
                List.of(new Pedido("P1", "c1", intermedio.getUbicacion(), 1, inicio, 8)));
        assertEquals(intermedio.getUbicacion(), finales.get(0).getUbicacion());
        assertTrue(trayectos.stream().flatMap(t -> t.pasos().stream())
                .anyMatch(p -> p.hito() == Trayecto.Hito.FIN_RETORNO
                        && p.ubicacion().equals(intermedio.getUbicacion())));
        assertFalse(trayectos.stream().flatMap(t -> t.pasos().stream())
                .anyMatch(p -> p.hito() == Trayecto.Hito.INICIO_RETORNO));
    }

    @Test void nuevaCargaEnOtroAlmacenRecibeElSobranteSoloAlLlegar() {
        Almacen intermedio = Almacen.intermedio("I", new Ubicacion(2, 0), 10);
        Pedido pedido = new Pedido("P1", "c1", new Ubicacion(3, 0), 1, inicio, 8);
        Vehiculo unidad = new Vehiculo("TA01", TipoVehiculo.AUTO,
                EstadoVehiculo.DISPONIBLE, central.getUbicacion())
                .tras(central.getUbicacion(), inicio, 1);
        List<Trayecto> trayectos = new ArrayList<>();
        int[] stockFinal = {-1};
        var simulador = new Simulador((estado, parametros) -> {
            Solucion solucion = new Solucion();
            if (!estado.getPedidos().isEmpty()) {
                Ruta ruta = new Ruta("R1", intermedio, estado.getVehiculos().get(0));
                ruta.insertarPedido(0, estado.getPedidos().get(0));
                solucion.agregarRuta(ruta);
            }
            return solucion;
        }, (a, b, salida, velocidad) -> Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()),
                List.of(central, intermedio), new Parametros(1, .3, 42),
                Duration.ofMinutes(30), false).observadoPor(new Observador() {
                    public void alPlanificar(LocalDateTime reloj, EstadoOperacion estado,
                            Solucion plan, MedicionDePlanificacion medicion, AvanceDeLaOperacion avance) { }
                    public void alEjecutar(LocalDateTime desde, LocalDateTime hasta, List<Trayecto> pasos) {
                        trayectos.addAll(pasos);
                    }
                    public void alActualizarInventario(LocalDateTime reloj, List<Almacen> almacenes) {
                        stockFinal[0] = almacenes.stream().filter(a -> a.getId().equals("I"))
                                .findFirst().orElseThrow().getStockInicial();
                    }
                });
        simulador.correr(inicio, Duration.ofHours(4), List.of(pedido), List.of(unidad));

        assertEquals(10, stockFinal[0]); // 10 inicial + 1 recibido - 1 cargado.
        assertTrue(trayectos.stream().flatMap(t -> t.pasos().stream())
                .anyMatch(p -> p.hito() == Trayecto.Hito.ALMACEN && p.cargaAbordo() == 0));
    }

    @Test void conservaSobranteHastaLlegarYLoDevuelveSinDuplicarInventario() {
        Almacen origen = Almacen.intermedio("I", new Ubicacion(0, 0), 10);
        Almacen centralLejano = Almacen.central("CENTRAL", new Ubicacion(20, 0));
        Vehiculo unidad = new Vehiculo("TA01", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE,
                origen.getUbicacion());
        Pedido primero = new Pedido("P1", "c1", new Ubicacion(2, 0), 1, inicio, 8);
        Pedido segundo = new Pedido("P2", "c2", new Ubicacion(30, 0), 1, inicio, 8);
        List<Vehiculo> finales = new ArrayList<>();
        List<Almacen> inventarioFinal = new ArrayList<>();
        List<Trayecto> trayectos = new ArrayList<>();
        int[] llamadas = {0};
        var simulador = new Simulador((estado, parametros) -> {
            Solucion solucion = new Solucion();
            if (llamadas[0]++ == 0) {
                Ruta ruta = new Ruta("R1", origen, estado.getVehiculos().get(0));
                ruta.insertarPedido(0, primero);
                ruta.insertarPedido(1, segundo);
                solucion.agregarRuta(ruta);
            }
            return solucion;
        }, (a, b, salida, velocidad) -> Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()),
                List.of(centralLejano, origen), new Parametros(1, .3, 42), Duration.ofMinutes(30), false)
                .observadoPor(new Observador() {
                    public void alPlanificar(LocalDateTime reloj, EstadoOperacion estado,
                            Solucion plan, MedicionDePlanificacion medicion, AvanceDeLaOperacion avance) { }
                    public void alEjecutar(LocalDateTime desde, LocalDateTime hasta, List<Trayecto> pasos) {
                        trayectos.addAll(pasos);
                    }
                    public void alAvanzar(LocalDateTime reloj, List<Vehiculo> vehiculos) {
                        finales.clear(); finales.addAll(vehiculos);
                    }
                    public void alActualizarInventario(LocalDateTime reloj, List<Almacen> almacenes) {
                        inventarioFinal.clear(); inventarioFinal.addAll(almacenes);
                    }
                });
        ResumenSimulacion resumen = simulador.correr(inicio, Duration.ofHours(4),
                List.of(primero, segundo), List.of(unidad));
        assertEquals(1, resumen.pedidosEntregados());
        assertEquals(origen.getUbicacion(), finales.get(0).getUbicacion());
        assertEquals(0, finales.get(0).getCargaABordo());
        assertEquals(9, inventarioFinal.stream().filter(a -> a.getId().equals("I"))
                .findFirst().orElseThrow().getStockInicial());
        assertTrue(trayectos.stream().flatMap(t -> t.pasos().stream())
                .anyMatch(p -> p.hito() == Trayecto.Hito.INICIO_RETORNO && p.cargaAbordo() == 1));
        assertTrue(trayectos.stream().flatMap(t -> t.pasos().stream())
                .anyMatch(p -> p.hito() == Trayecto.Hito.FIN_RETORNO && p.cargaAbordo() == 0));
        assertEquals(4.0, resumen.distanciaTotalKm(), 0.001);
        assertEquals(4.0 * unidad.getCostoPorKm(), resumen.costoTotal(), 0.001);
    }

    @Test void retornoLargoPublicaDestinoYAvanzaEntreCortes() {
        List<Trayecto> trayectos = new ArrayList<>();
        List<Map<String, String>> retornos = new ArrayList<>();
        Pedido pedido = new Pedido("P1", "c1", new Ubicacion(20, 0), 1, inicio, 8);
        Vehiculo unidad = new Vehiculo("TA01", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE,
                central.getUbicacion());
        List<Vehiculo> finales = correr(null, trayectos, retornos, List.of(unidad),
                List.of(pedido), Duration.ofMinutes(10));
        assertTrue(retornos.stream().anyMatch(m -> "CENTRAL".equals(m.get("TA01"))));
        assertTrue(trayectos.stream().anyMatch(t ->
                t.pasos().stream().anyMatch(p -> p.hito() == Trayecto.Hito.INICIO_RETORNO)
                && t.pasos().stream().anyMatch(p -> p.hito() == Trayecto.Hito.CORTE
                        && p.ubicacion().x() > 0 && p.ubicacion().x() < 20)));
        assertEquals(central.getUbicacion(), finales.get(0).getUbicacion());
    }

    @Test void sinCaminoDeRegresoNoInventaMovimiento() {
        List<Trayecto> trayectos = new ArrayList<>();
        List<Vehiculo> finales = new ArrayList<>();
        Pedido pedido = new Pedido("P1", "c1", new Ubicacion(2, 0), 1, inicio, 8);
        Vehiculo unidad = new Vehiculo("TA01", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE,
                central.getUbicacion());
        var simulador = new Simulador((estado, parametros) -> {
            Solucion solucion = new Solucion();
            if (!estado.getPedidos().isEmpty()) {
                Ruta ruta = new Ruta("R1", central, estado.getVehiculos().get(0));
                ruta.insertarPedido(0, estado.getPedidos().get(0));
                solucion.agregarRuta(ruta);
            }
            return solucion;
        }, (a, b, salida, velocidad) -> a.x() > 0 && b.x() == 0
                ? Double.POSITIVE_INFINITY : Math.abs(a.x() - b.x()) + Math.abs(a.y() - b.y()),
                List.of(central), new Parametros(1, .3, 42), Duration.ofMinutes(30), false)
                .observadoPor(new Observador() {
                    public void alPlanificar(LocalDateTime reloj, EstadoOperacion estado,
                            Solucion plan, MedicionDePlanificacion medicion, AvanceDeLaOperacion avance) { }
                    public void alEjecutar(LocalDateTime desde, LocalDateTime hasta, List<Trayecto> pasos) {
                        trayectos.addAll(pasos);
                    }
                    public void alAvanzar(LocalDateTime reloj, List<Vehiculo> vehiculos) {
                        finales.clear(); finales.addAll(vehiculos);
                    }
                });
        simulador.correr(inicio, Duration.ofHours(3), List.of(pedido), List.of(unidad));
        assertEquals(pedido.getDestino(), finales.get(0).getUbicacion());
        assertFalse(trayectos.stream().flatMap(t -> t.pasos().stream())
                .anyMatch(p -> p.hito() == Trayecto.Hito.INICIO_RETORNO));
    }

    @Test void nuevaAsignacionInterrumpeRetornoSinPerderLaEntrega() {
        List<Trayecto> trayectos = new ArrayList<>();
        List<Map<String, String>> retornos = new ArrayList<>();
        Pedido primero = new Pedido("P1", "c1", new Ubicacion(20, 0), 1, inicio, 8);
        Pedido nuevo = new Pedido("P2", "c2", new Ubicacion(22, 0), 1,
                inicio.plusMinutes(105), 8);
        Vehiculo unidad = new Vehiculo("TA01", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE,
                central.getUbicacion());
        correr(null, trayectos, retornos, List.of(unidad), List.of(primero, nuevo),
                Duration.ofMinutes(10));
        int retornoActivo = -1;
        for (int i = 0; i < retornos.size(); i++) {
            if ("CENTRAL".equals(retornos.get(i).get("TA01"))) { retornoActivo = i; break; }
        }
        assertTrue(retornoActivo >= 0);
        assertTrue(retornos.subList(retornoActivo + 1, retornos.size()).stream()
                .anyMatch(Map::isEmpty));
        assertTrue(trayectos.stream().flatMap(t -> t.pasos().stream())
                .anyMatch(p -> p.hito() == Trayecto.Hito.ENTREGA && "P2".equals(p.pedidoId())));
    }
}
