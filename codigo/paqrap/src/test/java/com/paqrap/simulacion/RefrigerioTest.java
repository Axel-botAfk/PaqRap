package com.paqrap.simulacion;
import com.paqrap.modelo.*;
import com.paqrap.planificador.*;
import com.paqrap.planificador.ruteo.*;
import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class RefrigerioTest {
    @Test void dosUnidadesPausanEnHorasDistintasSinDetenerTodaLaFlota() {
        var central = Almacen.central("C", new Ubicacion(5, 10));
        var a = new Vehiculo("TA01", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE, central.getUbicacion())
                .conRefrigerio(t -> Turnos.inicioDelTurno(t).plusHours(1));
        var b = new Vehiculo("TA02", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE, central.getUbicacion())
                .conRefrigerio(t -> Turnos.inicioDelTurno(t).plusHours(5));
        var ruteo = new EnrutadorBloqueos(MapaBloqueos.vacio());
        Map<LocalDateTime, List<Vehiculo>> cortes = new TreeMap<>();
        var simulador = new Simulador(new ConstructorVecinoMasCercano(ruteo), ruteo, List.of(central),
                new Parametros(1, .3, 7), Duration.ofMinutes(15), false).observadoPor(new Observador() {
            public void alPlanificar(LocalDateTime t, EstadoOperacion e, Solucion s, MedicionDePlanificacion m, AvanceDeLaOperacion x) {}
            public void alAvanzar(LocalDateTime t, List<Vehiculo> vs) { cortes.put(t, vs); }
        });
        var pedidos = List.of(new Pedido("P1", "X", new Ubicacion(65, 10), 24, hora(7, 30), 12),
                new Pedido("P2", "Y", new Ubicacion(5, 48), 24, hora(7, 30), 12));
        simulador.correr(hora(7, 30), Duration.ofHours(4), pedidos, List.of(a, b));
        var a8 = cortes.get(hora(8, 0)).stream().filter(v -> v.getId().equals("TA01")).findFirst().orElseThrow();
        var a845 = cortes.get(hora(8, 45)).stream().filter(v -> v.getId().equals("TA01")).findFirst().orElseThrow();
        var b8 = cortes.get(hora(8, 0)).stream().filter(v -> v.getId().equals("TA02")).findFirst().orElseThrow();
        var b845 = cortes.get(hora(8, 45)).stream().filter(v -> v.getId().equals("TA02")).findFirst().orElseThrow();
        assertEquals(a8.getUbicacion(), a845.getUbicacion());
        assertNotEquals(b8.getUbicacion(), b845.getUbicacion());
    }
    private LocalDateTime hora(int h, int m) { return LocalDateTime.of(2026, 9, 1, h, m); }
    @Test void replanificarDentroDeLaComidaEsperaHastaElFin() {
        for (int h : List.of(3, 11, 19)) {
            assertEquals(hora(h + 1, 30), Turnos.avanzar(hora(h, 0), .5));
            assertEquals(hora(h + 1, 30), Turnos.avanzar(hora(h, 15), .5));
            assertEquals(hora(h + 1, 30), Turnos.avanzar(hora(h + 1, 0), .5));
        }
    }
    @Test void noSeSumaUnaHoraEnteraDosVecesAlPartirElTrabajo() {
        assertEquals(hora(12, 30), Turnos.avanzar(hora(10, 30), 1));
        assertEquals(hora(11, 0), Turnos.avanzar(hora(10, 30), .5));
        assertEquals(hora(12, 30), Turnos.avanzar(Turnos.avanzar(hora(10, 30), .5), .5));
        assertEquals(hora(11, 15), Turnos.avanzar(hora(11, 15), 0));
        assertEquals(List.of(3, 11, 19), Turnos.horasDeRefrigerio());
    }
    @Test void elSimuladorNoMueveLaUnidadEnNingunCorteDeLaHoraDeComida() {
        Almacen central = Almacen.central("C", new Ubicacion(5, 10));
        Pedido pedido = new Pedido("P1", "CLIENTE", new Ubicacion(65, 10), 1, hora(10, 30), 8);
        var ruteo = new EnrutadorBloqueos(MapaBloqueos.vacio());
        Map<LocalDateTime, Ubicacion> posiciones = new TreeMap<>();
        var simulador = new Simulador(new ConstructorVecinoMasCercano(ruteo), ruteo, List.of(central),
                new Parametros(1, .3, 7), Duration.ofMinutes(15), false).observadoPor(new Observador() {
            public void alPlanificar(LocalDateTime t, EstadoOperacion e, Solucion s, MedicionDePlanificacion m, AvanceDeLaOperacion a) {}
            public void alAvanzar(LocalDateTime t, List<Vehiculo> vs) { posiciones.put(t, vs.get(0).getUbicacion()); }
        });
        var resumen = simulador.correr(hora(10, 30), Duration.ofHours(4), List.of(pedido),
                List.of(new Vehiculo("TA02", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE, central.getUbicacion())));
        var detenido = posiciones.get(hora(11, 0));
        for (int m : List.of(0, 15, 30, 45)) assertEquals(detenido, posiciones.get(hora(11, m)));
        assertEquals(detenido, posiciones.get(hora(12, 0)));
        assertNotEquals(detenido, posiciones.get(hora(12, 15)));
        assertEquals(1, resumen.pedidosEntregados());
    }
}
