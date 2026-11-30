package com.paqrap.api;

import com.paqrap.modelo.Ubicacion;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CargasDeBloqueosTest {
    private static final YearMonth FEB = YearMonth.of(2026, 2);
    private static final String ARCHIVO = String.join("\r\n",
            "# comentario",
            "01d06h00m-01d15h00m:31,21,34,21",
            "30d10h00m-30d11h00m:10,20,10,25",       // febrero no tiene día 30
            "02d10h00m-02d09h00m:10,20,10,25",       // termina antes de empezar
            "02d09h00m-02d10h00m:71,20,72,20",       // fuera de la retícula
            "02d09h00m-02d10h00m:10,20,12,22",       // tramo diagonal
            "02d09h00m-02d10h00m:10,20,12",          // coordenadas impares
            "esto no es un bloqueo",
            "",
            "28d22h00m-28d24h00m:15,03,22,03,22,08");

    @Test
    void validaTodasLasLineasYConservaLaPoligonal() {
        var v = CargasDeBloqueos.validar(ARCHIVO.replace("\r\n", "\n"), FEB);
        assertEquals(8, v.leidas());
        assertEquals(2, v.lineas().size());
        assertEquals(6, v.errores().size());
        assertEquals(2, v.lineas().get(0).numero());
        assertEquals(4, v.lineas().get(0).bloqueo().nodos().size());
        var ultima = v.lineas().get(1);
        assertEquals(10, ultima.numero());
        assertEquals(List.of(new Ubicacion(15, 3), new Ubicacion(22, 3), new Ubicacion(22, 8)),
                ultima.vertices());
        // 24h00m es la medianoche siguiente.
        assertEquals(LocalDateTime.of(2026, 3, 1, 0, 0), ultima.bloqueo().fin());
        assertTrue(v.errores().get(0).motivo().contains("día 30"));
        assertTrue(v.errores().get(1).motivo().contains("posterior"));
        assertTrue(v.errores().get(2).motivo().contains("retícula"));
        assertTrue(v.errores().get(3).motivo().contains("horizontal ni vertical"));
        assertTrue(v.errores().get(4).motivo().contains("pares"));
        assertTrue(v.errores().get(5).motivo().contains("formato"));
    }

    @Test
    void aceptaElArchivoOficialCompleto() throws Exception {
        Path oficial = Path.of("..", "codigo", "paqrap", "datos", "reales", "bloqueo.2609.txt");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isRegularFile(oficial));
        var v = CargasDeBloqueos.validar(Files.readString(oficial), YearMonth.of(2026, 9));
        assertTrue(v.errores().isEmpty(), () -> v.errores().toString());
        assertEquals(com.paqrap.datos.LectorBloqueos.leer(oficial), v.lineas().stream()
                .map(CargasDeBloqueos.Linea::bloqueo).toList());
    }

    @Test
    void guardaEnLaCarpetaYSeRecuperaAlReiniciar(@TempDir Path carpeta) throws Exception {
        var cargas = new CargasDeBloqueos(new BloqueosEnArchivos(carpeta.toString()));
        var carga = cargas.guardar(FEB, "bloqueo.2602.txt", ARCHIVO);
        assertTrue(carga.persistente());
        assertEquals(2, carga.bloqueos().size());
        assertTrue(Files.isRegularFile(carpeta.resolve("bloqueos.202602.txt")));

        var reiniciada = new CargasDeBloqueos(new BloqueosEnArchivos(carpeta.toString()));
        assertEquals(2, reiniciada.de(FEB).orElseThrow().bloqueos().size());
        assertTrue(reiniciada.eliminar(FEB));
        assertFalse(reiniciada.eliminar(FEB));
        assertTrue(new CargasDeBloqueos(new BloqueosEnArchivos(carpeta.toString())).todas().isEmpty());
    }

    @Test
    void rechazaArchivosSinBloqueosValidos() {
        var cargas = new CargasDeBloqueos(new BloqueosEnArchivos(""));
        assertFalse(cargas.guardar(FEB, "x", ARCHIVO).persistente());
        assertThrows(ApiException.class, () -> cargas.guardar(FEB, "x", "basura\notra"));
        assertThrows(ApiException.class, () -> cargas.guardar(FEB, "x", "  "));
    }

    @Test
    void unMesCargadoReemplazaLosBloqueosDeLaBaseYQuitarloLosDevuelve() {
        Path reales = Path.of("..", "codigo", "paqrap", "datos", "reales");
        org.junit.jupiter.api.Assumptions.assumeTrue(Files.isDirectory(reales));
        var base = new DatosService(reales.toString());
        var bloqueos = new CargasDeBloqueos(new BloqueosEnArchivos(""));
        var datos = new DatosConCargas(base, new CargasDePedidos(""), bloqueos);
        YearMonth sep = YearMonth.of(2026, 9);
        int bloqueosBase = base.periodo("202609").bloqueos();
        assertTrue(bloqueosBase > 1);

        bloqueos.guardar(sep, "bloqueo.2609.txt", "01d08h00m-01d10h00m:10,20,10,25\n");
        assertEquals(1, datos.periodo("202609").bloqueos());
        assertEquals(1, datos.mapa("202609").bloqueos().size());
        assertEquals(1, datos.entorno(sep).bloqueos().size());
        var entrada = datos.cargar(LocalDateTime.of(2026, 9, 1, 0, 0), 1);
        assertFalse(entrada.ventas().isEmpty());
        assertEquals(1, entrada.bloqueos().size());
        assertEquals(6, entrada.bloqueos().get(0).nodos().size());

        bloqueos.eliminar(sep);
        assertEquals(bloqueosBase, datos.periodo("202609").bloqueos());
    }
}
