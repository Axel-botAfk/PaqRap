package com.paqrap.modelo;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

/** Agenda inmutable de la corrida: sorteo estratificado por tipo, reproducible por turno.
 * Cada inicio está entre +60 y +360 minutos del relevo y dura 60 minutos.
 * Las consultas y replanificaciones no consumen aleatoriedad ni cambian el horario.
 */
public final class AgendaRefrigerios {
    private final long semilla;
    private final Map<TipoVehiculo, List<String>> porTipo = new EnumMap<>(TipoVehiculo.class);
    private final Map<Long, Map<String, LocalDateTime>> porTurno = new ConcurrentHashMap<>();

    public AgendaRefrigerios(List<Vehiculo> flota, long semilla) {
        this.semilla = semilla;
        Set<String> ids = new HashSet<>();
        for (Vehiculo v : flota) {
            if (!ids.add(v.getId())) throw new IllegalArgumentException("Unidad duplicada en agenda de refrigerios.");
            porTipo.computeIfAbsent(v.getTipo(), t -> new ArrayList<>()).add(v.getId());
        }
        porTipo.replaceAll((tipo, lista) -> lista.stream().sorted().toList());
    }

    public Turnos.Horario horario(String unidadId) {
        if (porTipo.values().stream().noneMatch(ids -> ids.contains(unidadId))) {
            throw new IllegalArgumentException("Unidad sin agenda de refrigerio: " + unidadId);
        }
        return turno -> porTurno.computeIfAbsent(turno, this::generar).get(unidadId);
    }

    private Map<String, LocalDateTime> generar(long turno) {
        Map<String, LocalDateTime> resultado = new HashMap<>();
        for (var entrada : porTipo.entrySet()) {
            Random azar = new Random(semilla ^ Long.rotateLeft(turno, 21)
                    ^ ((long) entrada.getKey().name().hashCode() << 32));
            List<String> ids = new ArrayList<>(entrada.getValue());
            Collections.shuffle(ids, azar);
            int n = ids.size();
            for (int i = 0; i < n; i++) {
                // Estratos del intervalo de inicios 08:00–13:00 (o equivalente del turno).
                int desde = 60 + i * 301 / n;
                int hasta = 60 + (i + 1) * 301 / n;
                int minuto = desde + azar.nextInt(Math.max(1, hasta - desde));
                resultado.put(ids.get(i), Turnos.inicioDelTurno(turno).plusMinutes(minuto));
            }
        }
        return Map.copyOf(resultado);
    }
}
