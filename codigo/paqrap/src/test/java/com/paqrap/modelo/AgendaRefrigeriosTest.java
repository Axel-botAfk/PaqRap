package com.paqrap.modelo;

import org.junit.jupiter.api.Test;
import java.time.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class AgendaRefrigeriosTest {
    private List<Vehiculo> flota() {
        List<Vehiculo> unidades = new ArrayList<>();
        for (TipoVehiculo tipo : TipoVehiculo.values()) for (int i = 0; i < 12; i++) {
            unidades.add(new Vehiculo(tipo.name() + i, tipo, EstadoVehiculo.DISPONIBLE, new Ubicacion(5, 10)));
        }
        return unidades;
    }

    @Test void dejaUnaHoraDeMargenConCadaRelevoYSeDistribuyePorTipo() {
        var flota = flota();
        var agenda = new AgendaRefrigerios(flota, 7);
        long primero = Turnos.indiceDeTurno(LocalDateTime.of(2026, 9, 1, 7, 0));
        for (long turno = primero - 1; turno <= primero + 6; turno++) {
            var relevo = Turnos.inicioDelTurno(turno);
            Set<LocalDateTime> horas = new HashSet<>();
            for (Vehiculo v : flota) {
                var inicio = agenda.horario(v.getId()).inicio(turno);
                assertFalse(inicio.isBefore(relevo.plusHours(1)));
                assertFalse(inicio.plusHours(1).isAfter(relevo.plusHours(7)));
                horas.add(inicio);
            }
            assertTrue(horas.size() > 12, "la flota no debe comer toda a la vez");
            for (TipoVehiculo tipo : TipoVehiculo.values()) {
                var inicios = flota.stream().filter(v -> v.getTipo() == tipo)
                        .map(v -> agenda.horario(v.getId()).inicio(Turnos.indiceDeTurno(relevo))).toList();
                for (var t : inicios) assertTrue(inicios.stream()
                        .filter(p -> !p.isAfter(t) && p.plusHours(1).isAfter(t)).count() < inicios.size() / 2);
            }
        }
    }

    @Test void mismaSemillaYFlotaConservanAgendaAunqueCambieElOrdenDeConsultas() {
        var flota = flota();
        var inversa = new ArrayList<>(flota);
        Collections.reverse(inversa);
        var a = new AgendaRefrigerios(flota, 7);
        var b = new AgendaRefrigerios(inversa, 7);
        var c = new AgendaRefrigerios(flota, 8);
        long turno = Turnos.indiceDeTurno(LocalDateTime.of(2026, 9, 1, 7, 0));
        boolean diferencia = false;
        for (var v : flota) {
            var esperado = a.horario(v.getId()).inicio(turno);
            b.horario(v.getId()).inicio(turno + 300);
            assertEquals(esperado, b.horario(v.getId()).inicio(turno));
            assertEquals(esperado, a.horario(v.getId()).inicio(turno));
            diferencia |= !esperado.equals(c.horario(v.getId()).inicio(turno));
        }
        assertTrue(diferencia);
    }

    @Test void laPausaIndividualSeRespetaAlReplanificarYCopiarUnaUnidad() {
        var v = flota().get(0);
        var a = new AgendaRefrigerios(List.of(v), 7);
        v = v.conRefrigerio(a.horario(v.getId()));
        var inicio = v.getHorarioRefrigerio().inicio(Turnos.indiceDeTurno(LocalDateTime.of(2026, 9, 1, 7, 0)));
        assertEquals(inicio.plusHours(1).plusMinutes(30), v.avanzar(inicio.plusMinutes(15), .5));
        var copia = v.conCarga(1).en(new Ubicacion(6, 10)).con(EstadoVehiculo.DISPONIBLE);
        assertEquals(inicio.plusHours(1).plusMinutes(30), copia.avanzar(inicio, .5));
        assertEquals(v.avanzar(inicio.minusMinutes(30), 1),
                v.avanzar(v.avanzar(inicio.minusMinutes(30), .5), .5));
    }
}
