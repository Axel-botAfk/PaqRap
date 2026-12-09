package com.paqrap.api;

import com.paqrap.datos.LectorVentas;
import com.paqrap.modelo.Ciudad;
import com.paqrap.modelo.Pedido;
import com.paqrap.modelo.Ubicacion;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.YearMonth;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Altas individuales, sin reemplazar ventas ni escribir SQL.
 *
 * Hay dos clases de altas. Las que se registran sin corrida quedan para las corridas que se
 * creen después: se suman a la fuente base. Las que se registran dentro de una corrida en curso
 * —con el formulario o subiendo un archivo, en una simulación o en la operación día a día— son
 * de esa corrida y de ninguna otra. Antes se guardaban igual que las primeras, y un archivo de
 * prueba subido a la operación día a día (con la recepción llevada a la hora actual) aparecía
 * después dentro de cualquier simulación de ese mes.
 */
@Service
final class PedidosManuales {
    private final Path carpeta;
    private final Map<String, Pedido> pedidos = new LinkedHashMap<>();
    /** Pedido → corrida en la que se registró. Los que no figuran son para corridas nuevas. */
    private final Map<String, UUID> corridaDe = new java.util.HashMap<>();

    PedidosManuales(@Value("${paqrap.upload-dir:}") String ruta) {
        carpeta = ruta == null || ruta.isBlank() ? null : Path.of(ruta).toAbsolutePath().normalize();
        recuperar();
    }

    static Pedido validar(ApiModels.NuevoPedidoRequest r) {
        if (r == null || r.solicitudId() == null || r.destino() == null || r.cliente() == null
                || r.cliente().isBlank() || r.cliente().trim().length() > 32
                || r.cliente().contains(",") || r.cliente().codePoints().anyMatch(Character::isISOControl)
                || r.destino().x() == null || r.destino().y() == null
                || !Ciudad.contiene(r.destino().x(), r.destino().y())
                || r.cantidad() == null || r.cantidad() < 1 || r.cantidad() > 100_000
                || r.horasPlazo() == null || !List.of(4, 8, 12, 18, 36).contains(r.horasPlazo())
                || r.fechaRegistro() == null || r.fechaRegistro().getYear() < 1
                || r.fechaRegistro().getYear() > 9999 || r.fechaRegistro().getSecond() != 0
                || r.fechaRegistro().getNano() != 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PEDIDO_INVALIDO",
                    "Revise cliente (1 a 32 caracteres, sin comas ni saltos), nodo, cantidad "
                            + "(1 a 100000), plazo (4, 8, 12, 18 o 36 h) y fecha con precisión de minutos.");
        }
        return new Pedido("MAN-" + r.solicitudId(), r.cliente().trim(),
                new Ubicacion(r.destino().x(), r.destino().y()), r.cantidad(),
                r.fechaRegistro(), r.horasPlazo());
    }

    synchronized Pedido guardar(ApiModels.NuevoPedidoRequest solicitud) {
        Pedido pedido = validar(solicitud);
        Pedido anterior = pedidos.get(pedido.getId());
        if (anterior != null) {
            if (!LectorVentas.aRegistro(anterior).equals(LectorVentas.aRegistro(pedido))
                    || !anterior.getFechaRegistro().equals(pedido.getFechaRegistro())) {
                throw new ApiException(HttpStatus.CONFLICT, "SOLICITUD_REUTILIZADA",
                        "La solicitud ya se utilizó para otro pedido. Actualice el formulario.");
            }
            return anterior;
        }
        List<Pedido> mes = new java.util.ArrayList<>(delMes(YearMonth.from(pedido.getFechaRegistro())));
        if (mes.size() >= CargasDePedidos.MAX_LINEAS) {
            throw new ApiException(HttpStatus.CONFLICT, "LIMITE_PEDIDOS", "Se alcanzó el límite de altas del mes.");
        }
        mes.add(pedido);
        if (solicitud.ejecucionId() != null) corridaDe.put(pedido.getId(), solicitud.ejecucionId());
        if (carpeta != null) {
            ArchivosDePedidos.escribir(carpeta, archivo(YearMonth.from(pedido.getFechaRegistro())), texto(mes));
        }
        pedidos.put(pedido.getId(), pedido);
        return pedido;
    }

    synchronized Pedido buscar(String id) { return pedidos.get(id); }

    /**
     * Varias altas de una vez, como las de un archivo cargado a la operación: se escribe cada mes
     * una sola vez en lugar de reescribirlo por cada línea. Las ya registradas se devuelven tal
     * cual, sin volver a guardarlas.
     */
    synchronized List<Pedido> guardarVarios(List<ApiModels.NuevoPedidoRequest> solicitudes) {
        Map<String, Pedido> nuevos = new LinkedHashMap<>();
        List<Pedido> resultado = new java.util.ArrayList<>();
        for (var solicitud : solicitudes) {
            Pedido pedido = validar(solicitud);
            Pedido anterior = pedidos.containsKey(pedido.getId()) ? pedidos.get(pedido.getId())
                    : nuevos.get(pedido.getId());
            if (anterior != null) { resultado.add(anterior); continue; }
            nuevos.put(pedido.getId(), pedido);
            if (solicitud.ejecucionId() != null) corridaDe.put(pedido.getId(), solicitud.ejecucionId());
            resultado.add(pedido);
        }
        var porMes = new java.util.TreeMap<YearMonth, List<Pedido>>();
        for (Pedido p : nuevos.values()) {
            porMes.computeIfAbsent(YearMonth.from(p.getFechaRegistro()), m -> new java.util.ArrayList<>()).add(p);
        }
        for (var mes : porMes.entrySet()) {
            List<Pedido> todos = new java.util.ArrayList<>(delMes(mes.getKey()));
            todos.addAll(mes.getValue());
            if (todos.size() > CargasDePedidos.MAX_LINEAS) {
                throw new ApiException(HttpStatus.CONFLICT, "LIMITE_PEDIDOS", "Se alcanzó el límite de altas del mes.");
            }
            if (carpeta != null) {
                ArchivosDePedidos.escribir(carpeta, archivo(mes.getKey()), texto(todos));
            }
        }
        nuevos.values().forEach(p -> pedidos.put(p.getId(), p));
        return resultado;
    }

    synchronized List<Pedido> todos() { return List.copyOf(pedidos.values()); }

    /** Las altas que entran a una corrida nueva: las registradas fuera de toda corrida. */
    synchronized List<Pedido> paraCorridasNuevas() {
        return pedidos.values().stream().filter(p -> !corridaDe.containsKey(p.getId())).toList();
    }

    /** Altas del mes que entran a una corrida nueva, en orden de recepción. */
    synchronized List<Pedido> paraCorridasNuevasDelMes(YearMonth mes) {
        return delMes(mes).stream().filter(p -> !corridaDe.containsKey(p.getId())).toList();
    }

    /**
     * Línea de archivo de cada alta: identificador, registro y, si se registró dentro de una
     * corrida, el identificador de esa corrida. Así un reinicio no las devuelve al conjunto que
     * reciben las corridas nuevas.
     */
    private String texto(List<Pedido> lista) {
        return lista.stream().map(p -> p.getId() + "\t" + LectorVentas.aRegistro(p)
                        + (corridaDe.containsKey(p.getId()) ? "\t" + corridaDe.get(p.getId()) : ""))
                .collect(java.util.stream.Collectors.joining("\n"));
    }

    /** Quita todas las altas individuales (memoria y archivos); devuelve cuántas había. */
    synchronized int vaciar() {
        if (carpeta != null && Files.isDirectory(carpeta)) {
            try (var archivos = Files.list(carpeta)) {
                for (Path archivo : archivos.filter(p -> p.getFileName().toString()
                        .matches("pedidos\\.\\d{6}\\.txt")).toList()) {
                    Files.deleteIfExists(archivo);
                }
            } catch (java.io.IOException e) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "PEDIDOS_NO_ELIMINADOS",
                        "No se pudieron eliminar los pedidos manuales del servidor.");
            }
        }
        int quitados = pedidos.size();
        pedidos.clear();
        corridaDe.clear();
        return quitados;
    }

    synchronized List<Pedido> delMes(YearMonth mes) {
        return pedidos.values().stream().filter(p -> YearMonth.from(p.getFechaRegistro()).equals(mes))
                .sorted(Comparator.comparing(Pedido::getFechaRegistro).thenComparing(Pedido::getId)).toList();
    }

    boolean persistente() { return carpeta != null; }

    ApiModels.PedidoRegistradoVista vista(Pedido p, UUID ejecucion) {
        return new ApiModels.PedidoRegistradoVista(p.getId(), p.getClienteId(), Vistas.coordenada(p.getDestino()),
                p.getCantidad(), p.getHorasPlazo(), p.getFechaRegistro(), p.getFechaLimite(), persistente(), ejecucion);
    }

    private Path archivo(YearMonth mes) { return carpeta.resolve("pedidos." + DatosConCargas.aaaamm(mes) + ".txt"); }

    private void recuperar() {
        if (carpeta == null || !Files.isDirectory(carpeta)) return;
        try (var archivos = Files.list(carpeta)) {
            for (Path archivo : archivos.filter(p -> p.getFileName().toString()
                    .matches("pedidos\\.\\d{6}\\.txt")).toList()) {
                YearMonth mes = DatosService.parsearPeriodo(archivo.getFileName().toString().substring(8, 14));
                for (String linea : Files.readAllLines(archivo, StandardCharsets.UTF_8)) {
                    if (linea.isBlank()) continue;
                    String[] campos = linea.split("\t", 3);
                    if (campos.length < 2 || !campos[0].startsWith("MAN-")) throw new IllegalArgumentException();
                    var v = CargasDePedidos.validar(campos[1], mes);
                    if (v.pedidos().size() != 1 || !v.errores().isEmpty()) throw new IllegalArgumentException();
                    Pedido p = v.pedidos().get(0);
                    Pedido restaurado = validar(new ApiModels.NuevoPedidoRequest(UUID.fromString(campos[0].substring(4)),
                            p.getClienteId(), new ApiModels.NodoPedidoRequest(p.getDestino().x(), p.getDestino().y()), p.getCantidad(), p.getHorasPlazo(),
                            p.getFechaRegistro(), null));
                    pedidos.put(restaurado.getId(), restaurado);
                    if (campos.length == 3) corridaDe.put(restaurado.getId(), UUID.fromString(campos[2].trim()));
                }
            }
        } catch (java.io.IOException | RuntimeException e) {
            // Arrancar sin avisar ocultaría pedidos previamente aceptados.
            throw new IllegalStateException("No se pudieron recuperar los pedidos manuales; revise la carpeta de cargas.", e);
        }
    }
}
