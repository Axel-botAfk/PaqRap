package com.paqrap.api;

import org.springframework.beans.factory.ObjectProvider;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Carga y borrado de entradas en la base (pantalla Pedidos, carga masiva). Solo funciona con el
 * perfil {@code mysql}; en modo archivos la base no existe y las rutas de escritura responden
 * 409 con un mensaje claro, sin tocar nada.
 */
@RestController
@RequestMapping("/api/base")
class BaseDatosController {
    private final ObjectProvider<CargasEnBase> base;
    private final CargasDePedidos cargasEnMemoria;
    private final PedidosManuales manuales;

    BaseDatosController(ObjectProvider<CargasEnBase> base, CargasDePedidos cargasEnMemoria,
                        PedidosManuales manuales) {
        this.base = base;
        this.cargasEnMemoria = cargasEnMemoria;
        this.manuales = manuales;
    }

    @GetMapping
    ApiModels.EstadoBaseVista estado() {
        CargasEnBase servicio = base.getIfAvailable();
        if (servicio != null) return servicio.estado();
        return new ApiModels.EstadoBaseVista(false, "ARCHIVOS", 0, 0, 0,
                manuales.todos().size(), cargasEnMemoria.todas().size(), List.of());
    }

    @PostMapping(value = "/ventas", consumes = "text/plain")
    ResponseEntity<ApiModels.CargaBaseVista> cargarVentas(@RequestParam String periodo,
            @RequestParam(required = false) String nombre, @RequestBody String contenido) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                activa().cargarVentas(DatosService.parsearPeriodo(periodo), nombre, contenido));
    }

    @PostMapping(value = "/bloqueos", consumes = "text/plain")
    ResponseEntity<ApiModels.CargaBaseVista> cargarBloqueos(@RequestParam String periodo,
            @RequestParam(required = false) String nombre, @RequestBody String contenido) {
        return ResponseEntity.status(HttpStatus.CREATED).body(
                activa().cargarBloqueos(DatosService.parsearPeriodo(periodo), nombre, contenido));
    }

    @DeleteMapping("/archivos/{id}")
    ResponseEntity<Void> eliminarArchivo(@PathVariable long id) {
        activa().eliminarArchivo(id);
        return ResponseEntity.noContent().build();
    }

    /** Vacía pedidos, bloqueos y resultados; exige escribir la palabra de confirmación. */
    @PostMapping("/vaciar")
    ApiModels.VaciadoBaseVista vaciar(@RequestBody ApiModels.VaciarBaseRequest solicitud) {
        if (solicitud == null || !CargasEnBase.CONFIRMACION.equals(solicitud.confirmacion())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "CONFIRMACION_REQUERIDA",
                    "Escriba " + CargasEnBase.CONFIRMACION + " para confirmar que desea vaciar la base.");
        }
        return activa().vaciar(Boolean.TRUE.equals(solicitud.incluirMantenimiento()));
    }

    private CargasEnBase activa() {
        CargasEnBase servicio = base.getIfAvailable();
        if (servicio == null) {
            throw new ApiException(HttpStatus.CONFLICT, "BASE_NO_ACTIVA",
                    "Este servidor no usa la base de datos (modo archivos). Inícielo con el perfil mysql.");
        }
        return servicio;
    }
}
