package com.paqrap.api;

import com.paqrap.datos.LectorBloqueos;
import com.paqrap.modelo.Bloqueo;
import com.paqrap.modelo.Ciudad;
import com.paqrap.modelo.Ubicacion;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Carga masiva del archivo mensual de calles bloqueadas desde la pantalla de Pedidos.
 *
 * Un archivo cargado reemplaza los bloqueos de ese mes de la fuente base, igual que la carga de
 * ventas reemplaza los pedidos. Dónde queda lo decide {@link RepositorioBloqueos}: con el perfil
 * {@code mysql} se escribe en las tablas {@code archivo_fuente}, {@code bloqueo} y
 * {@code bloqueo_vertice}; sin él, en {@code paqrap.upload-dir} (o en memoria si no se puede).
 *
 * Las reglas de validación son las de {@code LectorBloqueos} y las de la pantalla
 * ({@code bloqueos.js}): las líneas con error se descartan y se informan con su motivo.
 */
@Service
final class CargasDeBloqueos {
    static final int MAX_CARACTERES = CargasDePedidos.MAX_CARACTERES;
    static final int MAX_LINEAS = CargasDePedidos.MAX_LINEAS;
    /** Ancho de {@code bloqueo.registro_original}. */
    static final int MAX_LARGO_REGISTRO = 255;
    private static final Pattern REGISTRO = Pattern.compile(
            "^(\\d{1,2})d(\\d{1,2})h(\\d{1,2})m-(\\d{1,2})d(\\d{1,2})h(\\d{1,2})m:(.+)$");

    /** Una línea aceptada: el bloqueo expandido y la poligonal tal como vino, para la base. */
    record Linea(int numero, String original, Bloqueo bloqueo, List<Ubicacion> vertices) { }

    record Validacion(List<Linea> lineas, List<CargasDePedidos.ErrorDeLinea> errores, int leidas) { }

    record Carga(YearMonth periodo, String nombre, List<Bloqueo> bloqueos, int leidas,
                 List<CargasDePedidos.ErrorDeLinea> errores, LocalDateTime cargadoEn,
                 boolean persistente) { }

    private final RepositorioBloqueos repositorio;

    CargasDeBloqueos(RepositorioBloqueos repositorio) { this.repositorio = repositorio; }

    /** {@code MYSQL} o {@code ARCHIVOS}: dónde se guardan las cargas. */
    String destino() { return repositorio.destino(); }

    Optional<Carga> de(YearMonth periodo) { return repositorio.de(periodo); }

    List<Carga> todas() { return repositorio.todas(); }

    synchronized Carga guardar(YearMonth periodo, String nombre, String texto) {
        if (texto == null || texto.isBlank()) throw invalido("El archivo está vacío.");
        if (texto.length() > MAX_CARACTERES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "ARCHIVO_DEMASIADO_GRANDE",
                    "El archivo supera los 4 MB permitidos.");
        }
        String normalizado = texto.replace("﻿", "").replace("\r\n", "\n").replace('\r', '\n');
        Validacion validacion = validar(normalizado, periodo);
        if (validacion.lineas().isEmpty()) {
            throw invalido("Ninguna línea del archivo es un bloqueo válido para "
                    + periodo + "; revise el formato y el periodo.");
        }
        return repositorio.guardar(periodo, limpiarNombre(nombre), normalizado, validacion);
    }

    synchronized boolean eliminar(YearMonth periodo) { return repositorio.eliminar(periodo); }

    /** Recorre todas las líneas y junta los fallos; no se detiene en el primero. */
    static Validacion validar(String texto, YearMonth periodo) {
        String[] lineas = texto.split("\n", -1);
        if (lineas.length > MAX_LINEAS) {
            throw invalido("El archivo tiene más de " + MAX_LINEAS + " líneas.");
        }
        List<Linea> aceptadas = new ArrayList<>();
        List<CargasDePedidos.ErrorDeLinea> errores = new ArrayList<>();
        int leidas = 0;
        for (int i = 0; i < lineas.length; i++) {
            String linea = lineas[i].trim();
            if (linea.isEmpty() || linea.startsWith("#")) continue;
            leidas++;
            List<Ubicacion> vertices = new ArrayList<>();
            String motivo = motivoDeRechazo(linea, periodo, vertices);
            Bloqueo bloqueo = null;
            if (motivo == null) {
                try { bloqueo = LectorBloqueos.parsear(linea, periodo); }
                catch (RuntimeException e) { motivo = e.getMessage(); }
            }
            if (motivo != null) {
                errores.add(new CargasDePedidos.ErrorDeLinea(i + 1, recortar(linea, 120), motivo));
                continue;
            }
            aceptadas.add(new Linea(i + 1, linea, bloqueo, List.copyOf(vertices)));
        }
        return new Validacion(List.copyOf(aceptadas), List.copyOf(errores), leidas);
    }

    private static String motivoDeRechazo(String linea, YearMonth periodo, List<Ubicacion> vertices) {
        if (linea.length() > MAX_LARGO_REGISTRO) {
            return "El registro supera los " + MAX_LARGO_REGISTRO + " caracteres.";
        }
        Matcher m = REGISTRO.matcher(linea);
        if (!m.matches()) return "No tiene el formato ##d##h##m-##d##h##m:x1,y1,x2,y2,…";
        int[] t = new int[6];
        for (int i = 0; i < 6; i++) t[i] = Integer.parseInt(m.group(i + 1));
        String inicio = instanteInvalido(t[0], t[1], t[2], periodo);
        if (inicio != null) return inicio;
        String fin = instanteInvalido(t[3], t[4], t[5], periodo);
        if (fin != null) return fin;
        if (t[3] * 1440 + t[4] * 60 + t[5] <= t[0] * 1440 + t[1] * 60 + t[2]) {
            return "El fin del bloqueo debe ser posterior a su inicio.";
        }
        String[] valores = m.group(7).split(",", -1);
        if (valores.length % 2 != 0) return "Las coordenadas deben venir en pares x,y.";
        for (int i = 0; i < valores.length; i += 2) {
            int x;
            int y;
            try {
                x = Integer.parseInt(valores[i].trim());
                y = Integer.parseInt(valores[i + 1].trim());
            } catch (NumberFormatException e) {
                return "Las coordenadas deben ser números enteros.";
            }
            if (!Ciudad.contiene(x, y)) {
                return "El nodo (" + x + ", " + y + ") cae fuera de la retícula de "
                        + Ciudad.ANCHO_KM + " × " + Ciudad.ALTO_KM + ".";
            }
            Ubicacion vertice = new Ubicacion(x, y);
            if (!vertices.isEmpty()) {
                Ubicacion previo = vertices.get(vertices.size() - 1);
                if (previo.x() != x && previo.y() != y) {
                    return "El tramo (" + previo.x() + ", " + previo.y() + ") → (" + x + ", " + y
                            + ") no es horizontal ni vertical.";
                }
            }
            vertices.add(vertice);
        }
        return null;
    }

    private static String instanteInvalido(int dia, int hora, int minuto, YearMonth periodo) {
        if (dia < 1 || dia > periodo.lengthOfMonth()) {
            return "El día " + dia + " no existe en el periodo " + periodo + ".";
        }
        // Un cierre que termina a medianoche puede venir escrito como 24h00m.
        if ((hora > 23 && !(hora == 24 && minuto == 0)) || minuto > 59) {
            return "La hora " + hora + ":" + minuto + " no es válida.";
        }
        return null;
    }

    static String limpiarNombre(String nombre) {
        String limpio = nombre == null ? "" : nombre.replaceAll("[\\p{Cntrl}/\\\\]", "").trim();
        return limpio.isEmpty() ? "bloqueos" : recortar(limpio, 80);
    }

    private static String recortar(String texto, int maximo) {
        return texto.length() <= maximo ? texto : texto.substring(0, maximo) + "…";
    }

    private static ApiException invalido(String mensaje) {
        return new ApiException(HttpStatus.BAD_REQUEST, "ARCHIVO_INVALIDO", mensaje);
    }
}
