package com.paqrap.api;

import com.paqrap.api.CargasDePedidos.ErrorDeLinea;
import com.paqrap.datos.LectorBloqueos;
import com.paqrap.modelo.Bloqueo;
import com.paqrap.modelo.Ciudad;
import com.paqrap.modelo.Ubicacion;
import org.springframework.http.HttpStatus;

import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Validación del archivo mensual de bloqueos antes de guardarlo en la base. Cada línea se
 * revisa con las reglas del dominio ({@link LectorBloqueos}) y además se verifica que todos los
 * vértices caigan dentro de la retícula, porque la tabla {@code ubicacion} los rechazaría.
 * Se recorren todas las líneas y se informan todos los fallos, no solo el primero.
 */
final class ValidacionDeBloqueos {
    private static final Pattern REGISTRO = Pattern.compile(
            "^(\\d{1,2})d(\\d{1,2})h(\\d{1,2})m-(\\d{1,2})d(\\d{1,2})h(\\d{1,2})m:(.+)$");

    record Registro(int numeroLinea, String texto, Bloqueo bloqueo, List<Ubicacion> vertices) { }

    record Resultado(List<Registro> registros, List<ErrorDeLinea> errores, int leidas) { }

    private ValidacionDeBloqueos() { }

    static Resultado validar(String texto, YearMonth periodo) {
        String[] lineas = texto.split("\n", -1);
        if (lineas.length > CargasDePedidos.MAX_LINEAS) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ARCHIVO_INVALIDO",
                    "El archivo tiene más de " + CargasDePedidos.MAX_LINEAS + " líneas.");
        }
        List<Registro> registros = new ArrayList<>();
        List<ErrorDeLinea> errores = new ArrayList<>();
        int leidas = 0;
        for (int i = 0; i < lineas.length; i++) {
            String linea = lineas[i].trim();
            if (linea.isEmpty() || linea.startsWith("#")) continue;
            leidas++;
            String motivo = null;
            Registro registro = null;
            if (linea.length() > ValidacionDeVentas.MAX_LINEA) {
                motivo = "La línea supera los " + ValidacionDeVentas.MAX_LINEA + " caracteres.";
            } else {
                try {
                    registro = leer(i + 1, linea, periodo);
                } catch (IllegalArgumentException | java.time.DateTimeException e) {
                    motivo = e.getMessage();
                }
            }
            if (registro == null) {
                errores.add(new ErrorDeLinea(i + 1, TextoDeCarga.recortar(linea, 120),
                        motivo == null ? "La línea no es válida." : motivo));
            } else {
                registros.add(registro);
            }
        }
        return new Resultado(List.copyOf(registros), List.copyOf(errores), leidas);
    }

    private static Registro leer(int numero, String linea, YearMonth periodo) {
        Matcher m = REGISTRO.matcher(linea);
        if (!m.matches()) {
            throw new IllegalArgumentException(
                    "No tiene el formato ##d##h##m-##d##h##m:x1,y1,x2,y2,...");
        }
        for (int g = 1; g <= 4; g += 3) {
            int dia = Integer.parseInt(m.group(g));
            int hora = Integer.parseInt(m.group(g + 1));
            int minuto = Integer.parseInt(m.group(g + 2));
            if (dia < 1 || dia > periodo.lengthOfMonth()) {
                throw new IllegalArgumentException("El día " + dia + " no existe en el periodo " + periodo + ".");
            }
            boolean cierreAMedianoche = hora == 24 && minuto == 0;
            if (!cierreAMedianoche && (hora > 23 || minuto > 59)) {
                throw new IllegalArgumentException("La hora " + hora + ":" + minuto + " no es válida.");
            }
        }
        List<Ubicacion> vertices = vertices(m.group(7));
        // Comprueba tramos horizontales o verticales y que el fin sea posterior al inicio.
        Bloqueo bloqueo = LectorBloqueos.parsear(linea, periodo);
        return new Registro(numero, linea, bloqueo, List.copyOf(vertices));
    }

    private static List<Ubicacion> vertices(String coordenadas) {
        String[] valores = coordenadas.split(",", -1);
        if (valores.length < 2 || valores.length % 2 != 0) {
            throw new IllegalArgumentException("Las coordenadas deben venir en pares x,y.");
        }
        if (valores.length / 2 > 1000) {
            throw new IllegalArgumentException("La poligonal tiene demasiados vértices.");
        }
        List<Ubicacion> vertices = new ArrayList<>();
        for (int i = 0; i < valores.length; i += 2) {
            int x;
            int y;
            try {
                x = Integer.parseInt(valores[i].trim());
                y = Integer.parseInt(valores[i + 1].trim());
            } catch (NumberFormatException e) {
                throw new IllegalArgumentException("Hay una coordenada que no es un entero.");
            }
            if (!Ciudad.contiene(x, y)) {
                throw new IllegalArgumentException("El vértice (" + x + ", " + y
                        + ") cae fuera de la retícula de " + Ciudad.anchoKm() + " × " + Ciudad.altoKm() + ".");
            }
            vertices.add(new Ubicacion(x, y));
        }
        return vertices;
    }
}
