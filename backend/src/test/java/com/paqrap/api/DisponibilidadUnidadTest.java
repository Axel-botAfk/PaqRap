package com.paqrap.api;

import com.paqrap.modelo.*;
import java.time.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DisponibilidadUnidadTest {
    @Test void publicaElFinDeAtencionParaExplicarLaEsperaConCarga() {
        var fin = LocalDateTime.of(2026, 9, 1, 12, 30);
        var unidad = new Vehiculo("TA02", TipoVehiculo.AUTO, EstadoVehiculo.DISPONIBLE, new Ubicacion(20, 20))
                .tras(new Ubicacion(20, 20), fin, 8);
        var vista = Vistas.vehiculo(unidad);
        assertEquals(fin, vista.disponibleDesde());
        assertEquals(8, vista.cargaAbordo());
    }
}
