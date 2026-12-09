package com.paqrap.modelo;

import java.time.Duration;
import java.util.Objects;

/**
 * Los atributos de un tipo de avería que se pueden cambiar sin tocar el código: cuánto se queda la
 * unidad donde se averió, si termina en el almacén central y, solo para el tipo con taller, cuántos
 * días queda fuera y a qué hora reingresa.
 *
 * Cada {@link Averia} guarda la regla que regía cuando se registró, de modo que editar los
 * parámetros no cambia retroactivamente el reingreso de una avería que ya está en curso.
 *
 * @param permanencia       tiempo que la unidad permanece en el lugar de la avería (1 min a 7 días)
 * @param regresaAlCentral  si al terminar la permanencia pasa al almacén central
 * @param diasTaller        días mínimos fuera de servicio (solo el tipo con taller; 0 si no aplica)
 * @param horaReingreso     hora del día (0 a 23) a la que reingresa tras el taller (0 si no aplica)
 */
public record ReglaAveria(Duration permanencia, boolean regresaAlCentral, int diasTaller,
                          int horaReingreso) {
    public static final Duration PERMANENCIA_MINIMA = Duration.ofMinutes(1);
    public static final Duration PERMANENCIA_MAXIMA = Duration.ofDays(7);
    public static final int DIAS_TALLER_MAXIMO = 30;

    public ReglaAveria {
        Objects.requireNonNull(permanencia, "La permanencia es obligatoria.");
        if (permanencia.compareTo(PERMANENCIA_MINIMA) < 0 || permanencia.compareTo(PERMANENCIA_MAXIMA) > 0) {
            throw new IllegalArgumentException("La permanencia debe estar entre 1 minuto y 7 días.");
        }
        if (diasTaller < 0 || diasTaller > DIAS_TALLER_MAXIMO) {
            throw new IllegalArgumentException("Los días de taller deben estar entre 0 y "
                    + DIAS_TALLER_MAXIMO + ".");
        }
        if (horaReingreso < 0 || horaReingreso > 23) {
            throw new IllegalArgumentException("La hora de reingreso debe estar entre 0 y 23.");
        }
    }

    public ReglaAveria(Duration permanencia, boolean regresaAlCentral) {
        this(permanencia, regresaAlCentral, 0, 0);
    }
}
