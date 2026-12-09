package com.paqrap.planificador;

import com.paqrap.modelo.Almacen;
import com.paqrap.modelo.Ubicacion;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class InventarioDevolucionTest {
    @Test void acreditaAlPeriodoDeLlegadaYRegistraLoQueNoCabe() {
        Almacen intermedio = Almacen.intermedio("I", new Ubicacion(2, 2), 10);
        LocalDateTime carga = LocalDateTime.of(2026, 9, 1, 22, 0);
        LocalDateTime llegada = LocalDateTime.of(2026, 9, 2, 0, 30);
        Inventario inventario = new Inventario(List.of(intermedio), carga);

        inventario.consumir(intermedio, carga, 3);
        inventario.devolverEnLlegada(intermedio, llegada, 2);
        assertEquals(7, inventario.disponible(intermedio, carga));
        assertEquals(1_000, inventario.disponible(intermedio, llegada));
        assertEquals(2, inventario.excedente(intermedio, llegada));

        inventario.consumir(intermedio, llegada, 3);
        inventario.devolverEnLlegada(intermedio, llegada.plusMinutes(10), 5);
        assertEquals(1_000, inventario.disponible(intermedio, llegada));
        assertEquals(4, inventario.excedente(intermedio, llegada));
        assertEquals(4, inventario.copiar().excedente(intermedio, llegada));
    }
}
