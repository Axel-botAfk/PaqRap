package com.paqrap.planificador;

import com.paqrap.modelo.Almacen;
import com.paqrap.modelo.Ubicacion;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Las rutas de un plan traen la foto del almacén que el simulador arma en cada corte, con lo
 * disponible en ese momento como stock inicial. El inventario de la operación no debe tomar
 * ese número como punto de partida del periodo: restaría dos veces lo ya consumido.
 */
class InventarioFotoDelAlmacenTest {
    @Test void consultarConLaFotoDelCorteNoRestaDosVecesLoConsumido() {
        Almacen intermedio = Almacen.intermedio("I", new Ubicacion(2, 2), 1_000);
        LocalDateTime inicio = LocalDateTime.of(2028, 7, 9, 0, 0);
        Inventario inventario = new Inventario(List.of(intermedio), inicio);

        inventario.consumir(intermedio, inicio.plusHours(2), 494);
        LocalDateTime mediodia = inicio.plusHours(12);
        Almacen foto = Almacen.intermedio("I", intermedio.getUbicacion(),
                inventario.disponible(intermedio, mediodia));

        assertEquals(506, inventario.disponible(foto, mediodia));
        assertTrue(inventario.tieneStock(foto, mediodia, 21));
        inventario.consumir(foto, mediodia, 21);
        assertEquals(485, inventario.disponible(intermedio, mediodia));
    }
}
