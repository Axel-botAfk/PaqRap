package com.paqrap.simulacion;

import com.paqrap.modelo.*;
import com.paqrap.planificador.*;
import com.paqrap.planificador.ruteo.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ContinuidadEntregaTest {
    private static final LocalDateTime INICIO = LocalDateTime.of(2026, 9, 1, 8, 0);
    private static final Almacen CENTRAL = Almacen.central("CENTRAL", new Ubicacion(27, 14));
    private static final Pedido PEDIDO = new Pedido("P1", "C1", new Ubicacion(67, 14), 4, INICIO, 8);
    private static final CalculadorDistancia DISTANCIA = new EnrutadorBloqueos(MapaBloqueos.vacio());

    @Test void unCambioDePlanNoDejaInmovilAlVehiculoQueYaLlevaLaEntrega() {
        int[] llamadas = {0};
        Planificador cambiaDeOpinion = (estado, parametros) -> {
            Solucion s = new Solucion();
            if (llamadas[0]++ == 0) {
                Ruta r = new Ruta("R1", CENTRAL, estado.getVehiculos().get(0));
                r.insertarPedido(0, PEDIDO); s.agregarRuta(r);
            } else s.agregarPedidosNoAsignados(estado.getPedidos());
            return s;
        };
        List<Trayecto.Paso> pasos = new ArrayList<>();
        var resumen = motor(cambiaDeOpinion, PlanAverias.vacio(), pasos).correr(INICIO,
                Duration.ofHours(4), List.of(PEDIDO), List.of(auto("TA02")));
        assertEquals(1, resumen.pedidosEntregados());
        var entrega = pasos.stream().filter(p -> p.hito() == Trayecto.Hito.ENTREGA).findFirst().orElseThrow();
        assertEquals(INICIO.plusHours(1), entrega.instante());
        assertEquals(0, entrega.cargaAbordo());
        assertTrue(pasos.stream().anyMatch(p -> p.hito() == Trayecto.Hito.FIN_RETORNO));
    }

    @Test void unaAveriaLiberaElPedidoEnCursoParaOtraUnidad() {
        Planificador asignaDisponible = (estado, parametros) -> {
            Solucion s = new Solucion();
            var v = estado.getVehiculos().stream().filter(x -> x.getEstado().admiteAsignacion()).findFirst();
            if (v.isPresent()) {
                Ruta r = new Ruta("R1", CENTRAL, v.get(), v.get().getCargaABordo() >= PEDIDO.getCantidad());
                r.insertarPedido(0, PEDIDO); s.agregarRuta(r);
            } else s.agregarPedidosNoAsignados(estado.getPedidos());
            return s;
        };
        List<String> unidadesEntrega = new ArrayList<>();
        var motor = motor(asignaDisponible, new PlanAverias(List.of(
                new Averia("TA02", INICIO.plusMinutes(30), TipoAveria.TIPO_1))), new ArrayList<>());
        motor.observadoPor(new Observador() {
            public void alPlanificar(LocalDateTime t, EstadoOperacion e, Solucion s, MedicionDePlanificacion m, AvanceDeLaOperacion a) {}
            public void alEjecutar(LocalDateTime a, LocalDateTime b, List<Trayecto> ts) {
                for (var t : ts) if (t.pasos().stream().anyMatch(p -> p.hito() == Trayecto.Hito.ENTREGA)) unidadesEntrega.add(t.unidadId());
            }
        });
        var resumen = motor.correr(INICIO, Duration.ofHours(4), List.of(PEDIDO), List.of(auto("TA02"), auto("TA03")));
        assertEquals(1, resumen.pedidosEntregados());
        assertEquals(List.of("TA03"), unidadesEntrega);
    }

    private Simulador motor(Planificador planificador, PlanAverias averias, List<Trayecto.Paso> pasos) {
        return new Simulador(planificador, DISTANCIA, List.of(CENTRAL), new Parametros(1, .3, 7), Duration.ofMinutes(15), false)
                .conAverias(averias).observadoPor(new Observador() {
                    public void alPlanificar(LocalDateTime t, EstadoOperacion e, Solucion s, MedicionDePlanificacion m, AvanceDeLaOperacion a) {}
                    public void alEjecutar(LocalDateTime a, LocalDateTime b, List<Trayecto> ts) {
                        for (var t : ts) pasos.addAll(t.pasos());
                    }
                });
    }
    private Vehiculo auto(String id) { return new Vehiculo(id, TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE, CENTRAL.getUbicacion()); }
}

