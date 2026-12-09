package com.paqrap.api;

import org.springframework.http.HttpStatus;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.YearMonth;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Reglas comunes de los archivos de texto que se guardan en la base (ventas y bloqueos). */
final class TextoDeCarga {
    private static final Pattern PERIODO_LARGO = Pattern.compile("(\\d{6})");
    private static final Pattern PERIODO_CORTO = Pattern.compile("(\\d{2})(\\d{2})");

    private TextoDeCarga() { }

    /**
     * Quita la marca de orden de bytes y unifica los saltos de línea. Rechaza el archivo vacío o
     * el que supera el tamaño que acepta la carga masiva.
     */
    static String normalizar(String texto) {
        if (texto == null || texto.isBlank()) {
            throw invalido("El archivo está vacío.");
        }
        if (texto.length() > CargasDePedidos.MAX_CARACTERES) {
            throw demasiadoGrande();
        }
        String normalizado = texto.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n');
        if (normalizado.getBytes(StandardCharsets.UTF_8).length > CargasDePedidos.MAX_CARACTERES) {
            throw demasiadoGrande();
        }
        return normalizado;
    }

    /**
     * Comprueba que el periodo indicado coincida con el del nombre del archivo, si el nombre trae
     * uno: {@code aaaamm} (ventas.202612.txt) o {@code aamm} (bloqueo.2612.txt).
     */
    static void comprobarPeriodoDelNombre(String nombre, YearMonth periodo) {
        if (nombre == null) return;
        Matcher largo = PERIODO_LARGO.matcher(nombre);
        if (largo.find()) {
            if (!largo.group(1).equals(aaaamm(periodo))) {
                throw invalido("El periodo no coincide con el nombre del archivo.");
            }
            return;
        }
        Matcher corto = PERIODO_CORTO.matcher(nombre);
        if (corto.find()) {
            int anio = 2000 + Integer.parseInt(corto.group(1));
            int mes = Integer.parseInt(corto.group(2));
            if (anio != periodo.getYear() || mes != periodo.getMonthValue()) {
                throw invalido("El periodo no coincide con el nombre del archivo.");
            }
        }
    }

    static String aaaamm(YearMonth mes) {
        return String.format("%04d%02d", mes.getYear(), mes.getMonthValue());
    }

    static String sha256(String texto) {
        try {
            byte[] resumen = MessageDigest.getInstance("SHA-256")
                    .digest(texto.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(64);
            for (byte b : resumen) hex.append(String.format("%02x", b));
            return hex.toString();
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 no está disponible.", e);
        }
    }

    static String recortar(String texto, int maximo) {
        return texto.length() <= maximo ? texto : texto.substring(0, maximo) + "…";
    }

    static ApiException invalido(String mensaje) {
        return new ApiException(HttpStatus.BAD_REQUEST, "ARCHIVO_INVALIDO", mensaje);
    }

    private static ApiException demasiadoGrande() {
        return new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "ARCHIVO_DEMASIADO_GRANDE",
                "El archivo supera los 4 MiB permitidos.");
    }
}
