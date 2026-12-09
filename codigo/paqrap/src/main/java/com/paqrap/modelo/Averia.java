package com.paqrap.modelo;

import java.time.Duration;
import java.time.LocalDateTime;
import java.util.Objects;

/**
 * Una unidad que se avería en un instante determinado.
 *
 * El caso no dice cómo se originan —no hay archivo de averías como el de bloqueos ni una
 * probabilidad declarada— así que aquí solo se representa el hecho. Quién las genera queda
 * fuera: pueden venir de un archivo, de un sorteo o de alguien que las dispara desde el
 * visualizador para ver cómo reacciona la operación.
 */
public record Averia(String unidadId, LocalDateTime instante, TipoAveria tipo, ReglaAveria regla) {

    public Averia {
        Objects.requireNonNull(unidadId, "La unidad averiada es obligatoria.");
        Objects.requireNonNull(instante, "El instante de la avería es obligatorio.");
        Objects.requireNonNull(tipo, "El tipo de avería es obligatorio.");
        // La regla que rige en el momento de registrarla queda con la avería: editar los
        // parámetros después no mueve el reingreso de una avería que ya está en curso.
        if (regla == null) regla = tipo.vigente();
    }

    /** Una avería con la regla vigente del tipo (los valores del caso o los editados). */
    public Averia(String unidadId, LocalDateTime instante, TipoAveria tipo) {
        this(unidadId, instante, tipo, null);
    }

    /** Cuánto se queda la unidad donde se averió. */
    public Duration permanenciaEnElLugar() {
        return regla.permanencia();
    }

    /** ¿Termina en el almacén central al cumplirse la permanencia? */
    public boolean regresaAlCentral() {
        return regla.regresaAlCentral();
    }

    /** Hasta cuándo se queda la unidad donde se averió. */
    public LocalDateTime finDeLaPermanencia() {
        return instante.plus(regla.permanencia());
    }

    /**
     * Cuándo vuelve a poder recibir rutas. Nunca antes de que termine la permanencia, aunque los
     * parámetros editados pidan lo contrario (p. ej. una permanencia de días con taller de uno).
     */
    public LocalDateTime reingreso() {
        LocalDateTime porRegla = tipo.reingreso(instante, regla);
        LocalDateTime finPermanencia = finDeLaPermanencia();
        return porRegla.isBefore(finPermanencia) ? finPermanencia : porRegla;
    }

    @Override
    public String toString() {
        return unidadId + " " + tipo + " a las " + instante + ", reingresa " + reingreso();
    }
}
