package com.paqrap.api;
import org.junit.jupiter.api.Test;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
class HorarioRefrigerioTest {
    @Test void elMapaPublicaElHorarioDelMotor() {
        var mapa = new ApiModels.MapaDatosVista(List.of(), List.of());
        assertEquals(com.paqrap.modelo.Turnos.horasDeRefrigerio(), mapa.refrigerio().horasInicio());
        assertEquals(60, mapa.refrigerio().duracionMinutos());
    }
}
