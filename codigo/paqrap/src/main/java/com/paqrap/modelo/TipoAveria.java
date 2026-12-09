package com.paqrap.modelo;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Los tres tipos de avería del caso.
 *
 * Una avería es la no disponibilidad de una unidad durante un periodo. Cada tipo define dos
 * tiempos distintos que conviene no confundir:
 *
 * <ul>
 *   <li><b>Permanencia en el lugar</b>: cuánto se queda la unidad donde se averió. Es la ventana
 *       durante la cual otra unidad puede acercarse a trasvasarle la carga.</li>
 *   <li><b>Reingreso</b>: cuándo vuelve a estar disponible para recibir rutas. Siempre es igual
 *       o posterior al fin de la permanencia.</li>
 * </ul>
 *
 * En los tipos 2 y 3 la unidad se traslada al almacén central al terminar su permanencia, y con
 * ella los paquetes que no alcanzaron a trasvasarse. El traslado es instantáneo por convención
 * del curso: no consume tiempo ni kilómetros.
 *
 * Los valores que siguen son los del caso y quedan como valores por defecto. La permanencia, si
 * regresa al central y (en el tipo 3) los días y la hora de reingreso se pueden cambiar desde la
 * pantalla de parámetros; ver {@link ConfiguracionAverias}.
 */
public enum TipoAveria {

    /**
     * Menor. Se resuelve en el sitio en dos horas —una llanta que se desinfla— y la unidad
     * retoma su ruta desde donde estaba, sin pasar por ningún almacén.
     */
    TIPO_1(Reingreso.AL_CUMPLIR_LA_PERMANENCIA, new ReglaAveria(Duration.ofHours(2), false)),

    /**
     * Intermedia. La unidad permanece hasta cuatro horas en el lugar y vuelve a estar disponible
     * al terminar el turno siguiente a aquel en que se averió. Ejemplo del caso: se rompe la
     * transmisión.
     */
    TIPO_2(Reingreso.FIN_DEL_TURNO_SIGUIENTE, new ReglaAveria(Duration.ofHours(4), true)),

    /**
     * Mayor. La unidad permanece cuatro horas en el lugar y queda fuera al menos dos días por
     * mantenimiento, reingresando en el turno de las 15:00.
     */
    TIPO_3(Reingreso.TRAS_EL_TALLER, new ReglaAveria(Duration.ofHours(4), true, 2, 15));

    /** Cómo se calcula el reingreso; es parte de lo que define a cada tipo y no se edita. */
    private enum Reingreso { AL_CUMPLIR_LA_PERMANENCIA, FIN_DEL_TURNO_SIGUIENTE, TRAS_EL_TALLER }

    private final Reingreso reingreso;
    private final ReglaAveria porDefecto;

    TipoAveria(Reingreso reingreso, ReglaAveria porDefecto) {
        this.reingreso = reingreso;
        this.porDefecto = porDefecto;
    }

    /** Los valores del caso del curso; la base los guarda también como valores por defecto. */
    public ReglaAveria porDefecto() {
        return porDefecto;
    }

    /** La regla que rige hoy: los valores del caso, o lo que se haya editado en los parámetros. */
    public ReglaAveria vigente() {
        return ConfiguracionAverias.vigente(this);
    }

    /** ¿Este tipo manda la unidad a taller? Solo entonces tienen sentido los días y la hora. */
    public boolean usaTaller() {
        return reingreso == Reingreso.TRAS_EL_TALLER;
    }

    /** Cuánto se queda la unidad donde se averió; es la ventana para trasvasarle la carga. */
    public Duration permanenciaEnElLugar() {
        return vigente().permanencia();
    }

    /**
     * ¿La unidad termina en el almacén central?
     *
     * Por defecto solo los tipos 2 y 3. El tipo 1 se arregla donde está y sigue desde ahí, de modo
     * que su posición no cambia.
     */
    public boolean regresaAlCentral() {
        return vigente().regresaAlCentral();
    }

    /** Instante en que la unidad vuelve a poder recibir rutas, con la regla vigente. */
    public LocalDateTime reingreso(LocalDateTime instanteDeLaAveria) {
        return reingreso(instanteDeLaAveria, vigente());
    }

    /** Lo mismo con una regla dada: {@link Averia} usa la que regía cuando se registró. */
    public LocalDateTime reingreso(LocalDateTime instanteDeLaAveria, ReglaAveria regla) {
        return switch (reingreso) {
            case AL_CUMPLIR_LA_PERMANENCIA -> instanteDeLaAveria.plus(regla.permanencia());
            case FIN_DEL_TURNO_SIGUIENTE -> Turnos.finDelTurnoSiguienteA(instanteDeLaAveria);
            case TRAS_EL_TALLER -> reingresoTrasElTaller(instanteDeLaAveria, regla);
        };
    }

    /**
     * Los días de taller como mínimo, y además hay que esperar a la hora de reingreso: si al
     * cumplirse los días ya pasó esa hora, el reingreso se corre al día siguiente.
     */
    private static LocalDateTime reingresoTrasElTaller(LocalDateTime instanteDeLaAveria,
                                                       ReglaAveria regla) {
        LocalDateTime minimo = instanteDeLaAveria.plusDays(regla.diasTaller());
        LocalDateTime reingreso = minimo.toLocalDate().atTime(regla.horaReingreso(), 0);
        return reingreso.isBefore(minimo) ? reingreso.plusDays(1) : reingreso;
    }
}
