package com.paqrap.api;

import com.paqrap.api.ParametrosVistas.AveriaSolicitud;
import com.paqrap.api.ParametrosVistas.AveriaVista;
import com.paqrap.api.ParametrosVistas.MapaSolicitud;
import com.paqrap.api.ParametrosVistas.MapaVista;
import com.paqrap.api.ParametrosVistas.ParametrosVista;
import com.paqrap.api.ParametrosVistas.UmbralSolicitud;
import com.paqrap.api.ParametrosVistas.UmbralVista;
import com.paqrap.modelo.Ciudad;
import com.paqrap.modelo.TipoAveria;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Pantalla Parámetros: dimensiones del mapa, rangos del semáforo y atributos de las averías.
 * Con el perfil {@code mysql} se leen y guardan en la base; en modo archivos la consulta devuelve
 * los valores por defecto del caso ({@code editable: false}) y las escrituras responden 409 sin
 * tocar nada, igual que {@code /api/base}.
 */
@RestController
@RequestMapping("/api/parametros")
class ParametrosController {
    private final ObjectProvider<ParametrosDelSistema> parametros;

    ParametrosController(ObjectProvider<ParametrosDelSistema> parametros) {
        this.parametros = parametros;
    }

    @GetMapping
    ParametrosVista ver() {
        ParametrosDelSistema servicio = parametros.getIfAvailable();
        return servicio != null ? servicio.ver() : enModoArchivos();
    }

    @PutMapping("/mapa")
    ParametrosVista mapa(@RequestBody MapaSolicitud solicitud) {
        if (solicitud == null || solicitud.anchoKm() == null || solicitud.altoKm() == null) {
            throw faltan("anchoKm y altoKm");
        }
        return activa().actualizarMapa(solicitud.anchoKm(), solicitud.altoKm());
    }

    @PutMapping("/semaforo/{tipo}")
    ParametrosVista semaforo(@PathVariable String tipo, @RequestBody UmbralSolicitud solicitud) {
        if (solicitud == null || solicitud.corteBajo() == null || solicitud.corteAlto() == null) {
            throw faltan("corteBajo y corteAlto");
        }
        ParametrosDelSistema servicio = activa();
        return servicio.actualizarSemaforo(tipo, solicitud.corteBajo(), solicitud.corteAlto());
    }

    @PutMapping("/averias/{codigo}")
    ParametrosVista averia(@PathVariable String codigo, @RequestBody AveriaSolicitud solicitud) {
        if (solicitud == null || solicitud.permanenciaMinutos() == null || solicitud.regresaAlCentral() == null) {
            throw faltan("permanenciaMinutos y regresaAlCentral");
        }
        return activa().actualizarAveria(codigo, solicitud.permanenciaMinutos(),
                solicitud.regresaAlCentral(), solicitud.diasTaller(), solicitud.horaReingreso());
    }

    /** {@code que}: {@code mapa}, {@code semaforo}, {@code averias} o {@code todo} (por defecto). */
    @PostMapping("/restablecer")
    ParametrosVista restablecer(@RequestParam(required = false) String que) {
        return activa().restablecer(que);
    }

    private ParametrosDelSistema activa() {
        ParametrosDelSistema servicio = parametros.getIfAvailable();
        if (servicio == null) {
            throw new ApiException(HttpStatus.CONFLICT, "BASE_NO_ACTIVA",
                    "Este servidor no usa la base de datos (modo archivos). Inícielo con el perfil mysql.");
        }
        return servicio;
    }

    private static ApiException faltan(String campos) {
        return new ApiException(HttpStatus.BAD_REQUEST, "PARAMETRO_INVALIDO", "Faltan campos: " + campos + ".");
    }

    /** Valores del caso, para que la pantalla muestre lo mismo aunque no haya base. */
    private static ParametrosVista enModoArchivos() {
        MapaVista mapa = new MapaVista(Ciudad.ANCHO_KM, Ciudad.ALTO_KM, Ciudad.ANCHO_KM, Ciudad.ALTO_KM,
                Ciudad.ANCHO_POR_DEFECTO_KM, Ciudad.ALTO_POR_DEFECTO_KM, false, 1, 1, Ciudad.LADO_MAXIMO_KM);
        List<UmbralVista> semaforo = List.of(
                new UmbralVista("CARGA", 40, 70, 40, 70),
                new UmbralVista("STOCK", 20, 60, 20, 60));
        List<AveriaVista> averias = java.util.Arrays.stream(TipoAveria.values()).map(tipo -> {
            var regla = tipo.vigente();
            var defecto = tipo.porDefecto();
            return new AveriaVista(tipo.name(), "", tipo.usaTaller(),
                    (int) regla.permanencia().toMinutes(), regla.regresaAlCentral(),
                    tipo.usaTaller() ? regla.diasTaller() : null, tipo.usaTaller() ? regla.horaReingreso() : null,
                    (int) defecto.permanencia().toMinutes(), defecto.regresaAlCentral(),
                    tipo.usaTaller() ? defecto.diasTaller() : null,
                    tipo.usaTaller() ? defecto.horaReingreso() : null);
        }).toList();
        return new ParametrosVista(false, "ARCHIVOS", mapa, semaforo, averias);
    }
}
