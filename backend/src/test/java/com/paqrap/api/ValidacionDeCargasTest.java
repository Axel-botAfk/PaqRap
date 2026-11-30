package com.paqrap.api;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Reglas que aplica el servidor antes de escribir en la base; no necesitan MySQL. */
class ValidacionDeCargasTest {
    private static final YearMonth DIC = YearMonth.of(2026, 12);

    @Test void ventasConservanLineaFisicaTextoYCorrelativoDeLaPantalla() {
        var r = ValidacionDeVentas.validar(
                "# cabecera\n01d00h27m:67,02,c5975,20,36\n\nbasura\n01d00h52m:24,36,c7043,18,36\n", DIC);
        assertEquals(3, r.leidas());
        assertEquals(2, r.registros().size());
        assertEquals(1, r.errores().size());
        assertEquals(4, r.errores().get(0).numero());
        assertEquals(2, r.registros().get(0).numeroLinea());
        assertEquals("01d00h27m:67,02,c5975,20,36", r.registros().get(0).texto());
        // el correlativo cuenta la línea inválida, igual que la vista previa del navegador
        assertEquals("P-00001", r.registros().get(0).pedido().getId());
        assertEquals("P-00003", r.registros().get(1).pedido().getId());
        assertEquals(LocalDateTime.of(2026, 12, 1, 0, 27), r.registros().get(0).pedido().getFechaRegistro());
        assertEquals(LocalDateTime.of(2026, 12, 2, 12, 27), r.registros().get(0).pedido().getFechaLimite());
    }

    @Test void ventasRechazanFueraDeRangoYLineasMasLargasQueLaColumna() {
        String larga = "01d00h00m:1,1," + "c".repeat(32) + ",1,36" + " ".repeat(10) + "x";
        var r = ValidacionDeVentas.validar("32d00h00m:1,1,c1,1,36\n01d00h00m:71,1,c1,1,36\n"
                + "01d24h00m:1,1,c1,1,36\n01d00h00m:1,1,c1,0,36\n" + larga + "\n", DIC);
        assertEquals(0, r.registros().size());
        assertEquals(5, r.errores().size());
    }

    @Test void bloqueosGuardanLosVerticesOriginalesYValidanElTrazado() {
        var r = ValidacionDeBloqueos.validar("# c\n01d01h10m-31d23h40m:23,17,28,17,28,22\n"
                + "01d00h00m-01d01h00m:10,10,20,30\n01d00h00m-01d01h00m:10,10,99,10\n"
                + "40d00h00m-41d00h00m:1,1,2,1\n01d05h00m-01d01h00m:1,1,2,1\n"
                + "01d00h00m-01d24h00m:1,1,2,1\n01d00h00m-01d01h00m:1,1,2\nxx\n", DIC);
        assertEquals(8, r.leidas());
        assertEquals(2, r.registros().size());
        assertEquals(6, r.errores().size());
        var primero = r.registros().get(0);
        assertEquals(2, primero.numeroLinea());
        assertEquals(3, primero.vertices().size());
        assertEquals(LocalDateTime.of(2026, 12, 1, 1, 10), primero.bloqueo().inicio());
        assertEquals(LocalDateTime.of(2026, 12, 31, 23, 40), primero.bloqueo().fin());
        assertEquals(6 + 5, primero.bloqueo().nodos().size());
        assertEquals(LocalDateTime.of(2026, 12, 2, 0, 0), r.registros().get(1).bloqueo().fin());
        assertTrue(r.errores().stream().anyMatch(e -> e.motivo().contains("horizontal o vertical")));
        assertTrue(r.errores().stream().anyMatch(e -> e.motivo().contains("retícula")));
    }

    @Test void elPeriodoDebeCoincidirConElNombreEnLasDosFormas() {
        TextoDeCarga.comprobarPeriodoDelNombre("ventas.202612.txt", DIC);
        TextoDeCarga.comprobarPeriodoDelNombre("bloqueo.2612.txt", DIC);
        TextoDeCarga.comprobarPeriodoDelNombre("sin_periodo.txt", DIC);
        TextoDeCarga.comprobarPeriodoDelNombre(null, DIC);
        assertThrows(ApiException.class, () -> TextoDeCarga.comprobarPeriodoDelNombre("ventas.202611.txt", DIC));
        assertThrows(ApiException.class, () -> TextoDeCarga.comprobarPeriodoDelNombre("bloqueo.2611.txt", DIC));
    }

    @Test void normalizaYLimitaElTextoAntesDeGuardar() {
        assertEquals("a\nb\nc", TextoDeCarga.normalizar("﻿a\r\nb\rc"));
        assertThrows(ApiException.class, () -> TextoDeCarga.normalizar("  \n "));
        assertThrows(ApiException.class, () -> TextoDeCarga.normalizar(null));
        var e = assertThrows(ApiException.class,
                () -> TextoDeCarga.normalizar("a".repeat(CargasDePedidos.MAX_CARACTERES + 1)));
        assertEquals(413, e.status().value());
        assertEquals(64, TextoDeCarga.sha256("x").length());
        assertEquals(TextoDeCarga.sha256("x"), TextoDeCarga.sha256("x"));
        assertFalse(TextoDeCarga.sha256("x").equals(TextoDeCarga.sha256("y")));
    }

    @Test void vaciarQuitaLasCargasEnMemoriaYLosPedidosManuales(@TempDir Path carpeta) throws Exception {
        var cargas = new CargasDePedidos(carpeta.toString());
        var manuales = new PedidosManuales(carpeta.toString());
        cargas.guardar(YearMonth.of(2031, 7), "ventas.203107.txt", "01d08h00m:1,1,c1,1,36");
        cargas.guardar(YearMonth.of(2031, 8), "ventas.203108.txt", "01d08h00m:1,1,c2,1,36");
        manuales.guardar(new ApiModels.NuevoPedidoRequest(UUID.randomUUID(), "cm",
                new ApiModels.NodoPedidoRequest(5, 5), 3, 4, LocalDateTime.of(2031, 8, 3, 9, 0), null));
        assertEquals(3, Files.list(carpeta).count());

        assertEquals(2, cargas.eliminarTodas());
        assertEquals(1, manuales.vaciar());
        assertEquals(0, Files.list(carpeta).count());
        assertTrue(cargas.todas().isEmpty());
        assertTrue(manuales.todos().isEmpty());
        // vaciar de nuevo no falla ni inventa nada
        assertEquals(0, cargas.eliminarTodas());
        assertEquals(0, manuales.vaciar());
    }
}
