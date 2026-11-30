package com.paqrap.api;

import com.paqrap.api.CargasDePedidos.ErrorDeLinea;
import com.paqrap.datos.LectorVentas;
import com.paqrap.modelo.Pedido;
import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * Validación del archivo mensual de ventas para guardarlo en la base. Aplica las mismas reglas
 * que la carga en memoria ({@link CargasDePedidos#motivoDeRechazo}), pero además conserva la
 * línea física y el texto literal de cada pedido válido, que la tabla {@code pedido} guarda
 * como trazabilidad.
 *
 * El correlativo avanza con cada línea leída, válida o no, igual que en la vista previa de la
 * pantalla, de modo que el código {@code P-00001} coincide con el que muestra el navegador.
 */
final class ValidacionDeVentas {
    /** {@code pedido.registro_original} es VARCHAR(255). */
    static final int MAX_LINEA = 255;

    record Registro(int numeroLinea, String texto, Pedido pedido) { }

    record Resultado(List<Registro> registros, List<ErrorDeLinea> errores, int leidas) { }

    private ValidacionDeVentas() { }

    static Resultado validar(String texto, YearMonth periodo) {
        String[] lineas = texto.split("\n", -1);
        if (lineas.length > CargasDePedidos.MAX_LINEAS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ARCHIVO_INVALIDO",
                    "El archivo tiene más de " + CargasDePedidos.MAX_LINEAS + " líneas.");
        }
        List<Registro> registros = new ArrayList<>();
        List<ErrorDeLinea> errores = new ArrayList<>();
        int correlativo = 0;
        for (int i = 0; i < lineas.length; i++) {
            String linea = lineas[i].trim();
            if (linea.isEmpty() || linea.startsWith("#")) continue;
            correlativo++;
            String motivo = CargasDePedidos.motivoDeRechazo(linea, periodo);
            if (motivo == null && linea.length() > MAX_LINEA) {
                motivo = "La línea supera los " + MAX_LINEA + " caracteres.";
            }
            if (motivo != null) {
                errores.add(new ErrorDeLinea(i + 1, TextoDeCarga.recortar(linea, 120), motivo));
                continue;
            }
            registros.add(new Registro(i + 1, linea, LectorVentas.parsear(linea, periodo, correlativo)));
        }
        return new Resultado(List.copyOf(registros), List.copyOf(errores), correlativo);
    }

    /** Longitud en bytes que cuenta para el límite del archivo. */
    static int bytes(String texto) {
        return texto.getBytes(StandardCharsets.UTF_8).length;
    }
}
