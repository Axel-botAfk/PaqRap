package com.paqrap.modelo;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Parámetros editables de las averías: valores del caso por defecto y reglas congeladas por avería. */
class ConfiguracionAveriasTest {
    private static final LocalDateTime LUNES_8 = LocalDateTime.of(2026, 9, 7, 8, 0);

    @AfterEach
    void restablecer() {
        ConfiguracionAverias.restablecer();
    }

    @Test
    void sinEditarTienenLosValoresDelCaso() {
        assertEquals(Duration.ofHours(2), TipoAveria.TIPO_1.permanenciaEnElLugar());
        assertFalse(TipoAveria.TIPO_1.regresaAlCentral());
        assertEquals(LUNES_8.plusHours(2), TipoAveria.TIPO_1.reingreso(LUNES_8));

        assertEquals(Duration.ofHours(4), TipoAveria.TIPO_2.permanenciaEnElLugar());
        assertTrue(TipoAveria.TIPO_2.regresaAlCentral());
        assertEquals(Turnos.finDelTurnoSiguienteA(LUNES_8), TipoAveria.TIPO_2.reingreso(LUNES_8));

        assertEquals(Duration.ofHours(4), TipoAveria.TIPO_3.permanenciaEnElLugar());
        assertTrue(TipoAveria.TIPO_3.regresaAlCentral());
        // Dos días de taller como mínimo y reingreso a las 15:00: lunes 8:00 -> miércoles 15:00.
        assertEquals(LocalDateTime.of(2026, 9, 9, 15, 0), TipoAveria.TIPO_3.reingreso(LUNES_8));
        // Si a los dos días ya pasó la hora, se corre al día siguiente.
        assertEquals(LocalDateTime.of(2026, 9, 10, 15, 0),
                TipoAveria.TIPO_3.reingreso(LUNES_8.withHour(16)));
    }

    @Test
    void editarCambiaLasAveriasNuevas() {
        ConfiguracionAverias.establecer(TipoAveria.TIPO_1, new ReglaAveria(Duration.ofMinutes(90), true));
        var averia = new Averia("TA01", LUNES_8, TipoAveria.TIPO_1);
        assertEquals(Duration.ofMinutes(90), averia.permanenciaEnElLugar());
        assertTrue(averia.regresaAlCentral());
        assertEquals(LUNES_8.plusMinutes(90), averia.reingreso());

        ConfiguracionAverias.establecer(TipoAveria.TIPO_3, new ReglaAveria(Duration.ofHours(4), true, 3, 18));
        assertEquals(LocalDateTime.of(2026, 9, 10, 18, 0),
                new Averia("TA02", LUNES_8, TipoAveria.TIPO_3).reingreso());
    }

    @Test
    void unaAveriaEnCursoConservaLaReglaConQueSeRegistro() {
        var antes = new Averia("TA01", LUNES_8, TipoAveria.TIPO_1);
        ConfiguracionAverias.establecer(TipoAveria.TIPO_1, new ReglaAveria(Duration.ofHours(6), false));
        assertEquals(LUNES_8.plusHours(2), antes.reingreso());
        assertEquals(LUNES_8.plusHours(6), new Averia("TA01", LUNES_8, TipoAveria.TIPO_1).reingreso());
    }

    @Test
    void restablecerVuelveALosValoresDelCaso() {
        ConfiguracionAverias.establecer(TipoAveria.TIPO_2, new ReglaAveria(Duration.ofHours(9), false));
        ConfiguracionAverias.restablecer();
        assertEquals(TipoAveria.TIPO_2.porDefecto(), TipoAveria.TIPO_2.vigente());
        assertEquals(Duration.ofHours(4), TipoAveria.TIPO_2.permanenciaEnElLugar());
    }

    @Test
    void rechazaValoresInvalidos() {
        assertThrows(IllegalArgumentException.class, () -> new ReglaAveria(Duration.ZERO, true));
        assertThrows(IllegalArgumentException.class, () -> new ReglaAveria(Duration.ofDays(8), true));
        assertThrows(IllegalArgumentException.class, () -> new ReglaAveria(Duration.ofHours(1), true, 1, 24));
        assertThrows(IllegalArgumentException.class, () -> new ReglaAveria(Duration.ofHours(1), true, 31, 10));
        // El tipo con taller necesita al menos un día de taller.
        assertThrows(IllegalArgumentException.class, () -> ConfiguracionAverias.establecer(
                TipoAveria.TIPO_3, new ReglaAveria(Duration.ofHours(4), true, 0, 15)));
        // Lo rechazado no cambia nada.
        assertEquals(TipoAveria.TIPO_3.porDefecto(), TipoAveria.TIPO_3.vigente());
    }

    @Test
    void losTiposSinTallerNoGuardanDiasNiHora() {
        ConfiguracionAverias.establecer(TipoAveria.TIPO_1, new ReglaAveria(Duration.ofHours(3), false, 5, 9));
        assertEquals(0, TipoAveria.TIPO_1.vigente().diasTaller());
        assertEquals(0, TipoAveria.TIPO_1.vigente().horaReingreso());
    }

    @Test
    void elReingresoNuncaEsAnteriorAlFinDeLaPermanencia() {
        // Siete días en el lugar con taller de un día: el reingreso por regla caería antes.
        ConfiguracionAverias.establecer(TipoAveria.TIPO_3, new ReglaAveria(Duration.ofDays(7), true, 1, 15));
        var averia = new Averia("TA01", LUNES_8, TipoAveria.TIPO_3);
        assertFalse(averia.reingreso().isBefore(averia.finDeLaPermanencia()));
        assertEquals(LUNES_8.plusDays(7), averia.reingreso());
    }
}
