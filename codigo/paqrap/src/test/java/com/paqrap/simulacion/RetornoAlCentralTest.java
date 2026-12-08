package com.paqrap.simulacion;

import com.paqrap.modelo.*;
import com.paqrap.planificador.*;
import com.paqrap.planificador.ruteo.CalculadorDistancia;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RetornoAlCentralTest {
    private static final LocalDateTime INICIO = LocalDateTime.of(2026, 9, 1, 8, 0);
    private static final Ubicacion BASE = new Ubicacion(0, 0);
    private static final Almacen CENTRAL = Almacen.central("CENTRAL", BASE);
    private static final CalculadorDistancia MANHATTAN = (a, b, t, v) -> Math.abs(a.x()-b.x()) + Math.abs(a.y()-b.y());

    @Test void vuelveAlCentralDespuesDeLaAtencionYCobraSoloLosKmRecorridos() {
        Registro r = correr(List.of(pedido("P1", 4)), MANHATTAN, TipoVehiculo.AUTO, PlanAverias.vacio());
        assertEquals(BASE, r.ultima().getUbicacion());
        assertEquals(1, r.resumen.pedidosEntregados());
        assertEquals(8.0, r.resumen.distanciaTotalKm(), .0001);
        assertEquals(64.0, r.resumen.costoTotal(), .0001);
        var retorno = r.pasos.stream().filter(p -> p.hito() == Trayecto.Hito.INICIO_RETORNO).findFirst().orElseThrow();
        assertEquals(INICIO.plusHours(1).plusMinutes(6), retorno.instante());
        assertTrue(r.pasos.stream().anyMatch(p -> p.hito() == Trayecto.Hito.FIN_RETORNO && p.ubicacion().equals(BASE)));
        assertEquals(0, r.ultima().getCargaABordo());
    }

    @Test void noVuelveEntreDosEntregasProgramadasNiConProductoABordo() {
        Registro r = correr(List.of(pedido("P1", 4), pedido("P2", 5)), MANHATTAN, TipoVehiculo.AUTO, PlanAverias.vacio());
        assertEquals(2, r.resumen.pedidosEntregados());
        assertEquals(10.0, r.resumen.distanciaTotalKm(), .0001);
        int entregasAntesDelRegreso = 0;
        for (Trayecto.Paso paso : r.pasos) {
            if (paso.hito() == Trayecto.Hito.ENTREGA) entregasAntesDelRegreso++;
            if (paso.hito() == Trayecto.Hito.INICIO_RETORNO) assertEquals(2, entregasAntesDelRegreso);
        }
        assertTrue(r.fotos.values().stream().anyMatch(v -> v.getCargaABordo() == 1));
        assertEquals(BASE, r.ultima().getUbicacion());
    }

    @Test void elRegresoSeParteEntreCortesSinTeletransporte() {
        Registro r = correr(List.of(pedido("P1", 30)), MANHATTAN, TipoVehiculo.AUTO, PlanAverias.vacio());
        assertEquals(new Ubicacion(30, 0), r.fotos.get(INICIO.plusHours(1)).getUbicacion());
        assertEquals(new Ubicacion(20, 0), r.fotos.get(INICIO.plusHours(2)).getUbicacion());
        assertEquals(BASE, r.fotos.get(INICIO.plusHours(2).plusMinutes(30)).getUbicacion());
        assertEquals(60.0, r.resumen.distanciaTotalKm(), .0001);
    }

    @Test void sinCaminoAlCentralEsperaYReintentaSinCobrarMovimientoFicticio() {
        CalculadorDistancia cierre = (a, b, t, v) -> b.equals(BASE) && !a.equals(BASE) && t.isBefore(INICIO.plusHours(2))
            ? Double.POSITIVE_INFINITY : MANHATTAN.calcularKm(a, b, t, v);
        Registro r = correr(List.of(pedido("P1", 4)), cierre, TipoVehiculo.AUTO, PlanAverias.vacio());
        assertEquals(new Ubicacion(4, 0), r.fotos.get(INICIO.plusHours(1).plusMinutes(30)).getUbicacion());
        assertEquals(BASE, r.ultima().getUbicacion());
        assertEquals(8.0, r.resumen.distanciaTotalKm(), .0001);
        assertTrue(r.pasos.stream().filter(p -> p.hito() == Trayecto.Hito.INICIO_RETORNO)
            .allMatch(p -> !p.instante().isBefore(INICIO.plusHours(2))));
    }

    @Test void noRegresaDuranteUnaAveria() {
        var averia = new Averia("TA01", INICIO.plusMinutes(30), TipoAveria.TIPO_1);
        Registro r = correr(List.of(pedido("P1", 4)), MANHATTAN, TipoVehiculo.AUTO, new PlanAverias(List.of(averia)));
        assertEquals(new Ubicacion(4, 0), r.fotos.get(INICIO.plusHours(2)).getUbicacion());
        assertEquals(EstadoVehiculo.AVERIADO, r.fotos.get(INICIO.plusHours(2)).getEstado());
        assertTrue(r.pasos.stream().filter(p -> p.hito() == Trayecto.Hito.INICIO_RETORNO)
            .noneMatch(p -> !p.instante().isBefore(averia.instante()) && p.instante().isBefore(averia.reingreso())));
        assertEquals(BASE, r.ultima().getUbicacion());
    }

    @Test void elRetornoTambienAplicaAMotos() {
        Registro r = correr(List.of(pedido("P1", 4)), MANHATTAN, TipoVehiculo.MOTO, PlanAverias.vacio());
        assertEquals(BASE, r.ultima().getUbicacion());
        assertEquals(8.0, r.resumen.distanciaTotalKm(), .0001);
        assertTrue(r.pasos.stream().anyMatch(p -> p.hito() == Trayecto.Hito.INICIO_RETORNO));
    }

    @Test void unPedidoNuevoPuedeAsignarseAlAutoQueEstabaRegresando() {
        Pedido nuevo = new Pedido("P2", "CLIENTE", new Ubicacion(2, 0), 1, INICIO.plusHours(2), 36);
        Registro r = correr(List.of(pedido("P1", 30), nuevo), MANHATTAN, TipoVehiculo.AUTO, PlanAverias.vacio());
        assertEquals(new Ubicacion(20, 0), r.planificadas.get(INICIO.plusHours(2)).getUbicacion());
        assertEquals(2, r.resumen.pedidosEntregados());
        assertTrue(r.pasos.stream().anyMatch(p -> p.hito() == Trayecto.Hito.ENTREGA && "P2".equals(p.pedidoId())));
    }

    @Test void elProductoSobranteRegresaSinDesaparecerNiContarComoEntregado() {
        Registro r = new Registro();
        Planificador planificador = (estado, parametros) -> {
            Solucion plan = new Solucion();
            if (estado.getReloj().isAfter(INICIO)) plan.agregarPedidosNoAsignados(estado.getPedidos());
            else {
                Ruta ruta = new Ruta("R1", CENTRAL, estado.getVehiculos().get(0));
                for (Pedido p : estado.getPedidos()) ruta.insertarPedido(ruta.getPedidos().size(), p);
                plan.agregarRuta(ruta);
            }
            return plan;
        };
        var motor = new Simulador(planificador, MANHATTAN, List.of(CENTRAL), new Parametros(1, .3, 42),
            Duration.ofMinutes(30), false).observadoPor(r);
        r.resumen = motor.correr(INICIO, Duration.ofHours(4), List.of(pedido("P1", 4), pedido("P2", 5)),
            List.of(new Vehiculo("TA01", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE, BASE)));
        assertEquals(BASE, r.ultima().getUbicacion());
        assertEquals(0, r.ultima().getCargaABordo());
        assertEquals(1, r.resumen.pedidosEntregados());
        assertEquals(1, r.resumen.pedidosPendientes());
        assertTrue(r.pasos.stream().filter(p -> p.hito() == Trayecto.Hito.INICIO_RETORNO)
                .anyMatch(p -> p.cargaAbordo() == 1));
        assertTrue(r.pasos.stream().filter(p -> p.hito() == Trayecto.Hito.FIN_RETORNO)
                .allMatch(p -> p.cargaAbordo() == 0));
    }

    @Test void noReposicionaUnAutoInicialQueTodaviaNoHaHechoEntregas() {
        Registro r = new Registro();
        var motor = new Simulador((e, p) -> new Solucion(), MANHATTAN, List.of(CENTRAL),
            new Parametros(1, .3, 42), Duration.ofMinutes(30), false).observadoPor(r);
        var inicioDeUnidad = new Ubicacion(4, 0);
        motor.correr(INICIO, Duration.ofHours(2), List.of(),
            List.of(new Vehiculo("TA01", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE, inicioDeUnidad)));
        assertEquals(inicioDeUnidad, r.ultima().getUbicacion());
        assertTrue(r.pasos.isEmpty());
    }

    @Test void retornoSeDetieneAlComenzarMantenimientoYReanudaAlDiaSiguiente() {
        LocalDateTime inicioNocturno = LocalDateTime.of(2026, 9, 1, 22, 0);
        LocalDateTime medianoche = LocalDateTime.of(2026, 9, 2, 0, 0);
        Pedido pedido = new Pedido("P1", "CLIENTE", new Ubicacion(30, 0), 1,
                inicioNocturno, 36);
        Registro registro = new Registro();
        Planificador planificador = (estado, parametros) -> {
            Solucion solucion = new Solucion();
            if (!estado.getPedidos().isEmpty() && !estado.getVehiculos().isEmpty()) {
                Ruta ruta = new Ruta("R1", CENTRAL, estado.getVehiculos().get(0),
                        estado.getVehiculos().get(0).getCargaABordo() > 0);
                ruta.insertarPedido(0, estado.getPedidos().get(0));
                solucion.agregarRuta(ruta);
            }
            return solucion;
        };
        var motor = new Simulador(planificador, MANHATTAN, List.of(CENTRAL),
                new Parametros(1, .3, 42), Duration.ofMinutes(30), false)
                .conMantenimiento(new PlanMantenimiento(Map.of(
                        medianoche.toLocalDate(), Set.of("TA01"))))
                .observadoPor(registro);
        registro.resumen = motor.correr(inicioNocturno, Duration.ofHours(27), List.of(pedido),
                List.of(new Vehiculo("TA01", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE, BASE)));

        Ubicacion posicionAlIniciar = registro.fotos.get(medianoche).getUbicacion();
        assertNotEquals(BASE, posicionAlIniciar);
        assertEquals(posicionAlIniciar, registro.fotos.get(medianoche.plusHours(12)).getUbicacion());
        assertEquals(BASE, registro.ultima().getUbicacion());
        assertEquals(60.0, registro.resumen.distanciaTotalKm(), .0001);
    }

    private Pedido pedido(String id, int x) {
        return new Pedido(id, "CLIENTE", new Ubicacion(x, 0), 1, INICIO, 36);
    }

    private Registro correr(List<Pedido> pedidos, CalculadorDistancia distancia, TipoVehiculo tipo, PlanAverias averias) {
        Registro registro = new Registro();
        Planificador planificador = (estado, parametros) -> {
            Solucion plan = new Solucion();
            Vehiculo unidad = estado.getVehiculos().get(0);
            registro.planificadas.put(estado.getReloj(), unidad);
            if (unidad.getEstado().admiteAsignacion()) {
                Ruta ruta = new Ruta("R1", CENTRAL, unidad, unidad.getCargaABordo() > 0);
                for (Pedido pedido : estado.getPedidos()) ruta.insertarPedido(ruta.getPedidos().size(), pedido);
                plan.agregarRuta(ruta);
            } else plan.agregarPedidosNoAsignados(estado.getPedidos());
            return plan;
        };
        var motor = new Simulador(planificador, distancia, List.of(CENTRAL),
            new Parametros(1, .3, 42), Duration.ofMinutes(30), false).conAverias(averias).observadoPor(registro);
        registro.resumen = motor.correr(INICIO, Duration.ofHours(4), pedidos,
            List.of(new Vehiculo(tipo.codigoUnidad(1), tipo, EstadoVehiculo.DISPONIBLE, BASE)));
        return registro;
    }

    private static class Registro implements Observador {
        final TreeMap<LocalDateTime, Vehiculo> fotos = new TreeMap<>();
        final Map<LocalDateTime, Vehiculo> planificadas = new HashMap<>();
        final List<Trayecto.Paso> pasos = new ArrayList<>();
        ResumenSimulacion resumen;
        Vehiculo ultima() { return fotos.lastEntry().getValue(); }
        public void alPlanificar(LocalDateTime t, EstadoOperacion e, Solucion s, MedicionDePlanificacion m, AvanceDeLaOperacion a) { }
        public void alAvanzar(LocalDateTime t, List<Vehiculo> unidades) { fotos.put(t, unidades.get(0)); }
        public void alEjecutar(LocalDateTime d, LocalDateTime h, List<Trayecto> trayectos) {
            for (Trayecto trayecto : trayectos) pasos.addAll(trayecto.pasos());
        }
    }
}
