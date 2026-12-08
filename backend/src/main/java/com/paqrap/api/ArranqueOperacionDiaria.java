package com.paqrap.api;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * La operación día a día no es una simulación que alguien configura e inicia: es el sistema que
 * la empresa usa todos los días. Por eso se abre sola al levantar el servidor, con el reloj real
 * y sin pedidos, y queda lista para que los empleados registren envíos.
 *
 * {@code paqrap.operacion-diaria.automatica=false} la desactiva (pruebas).
 */
@Component
class ArranqueOperacionDiaria {
    private static final Logger LOG = LoggerFactory.getLogger(ArranqueOperacionDiaria.class);
    private final EjecucionesService ejecuciones;
    private final boolean automatica;

    ArranqueOperacionDiaria(EjecucionesService ejecuciones,
                            @Value("${paqrap.operacion-diaria.automatica:true}") boolean automatica) {
        this.ejecuciones = ejecuciones;
        this.automatica = automatica;
    }

    @EventListener(ApplicationReadyEvent.class)
    void abrir() {
        if (!automatica) return;
        var operacion = ejecuciones.abrirOperacionDiaria();
        LOG.info("Operación día a día abierta: {} desde {}", operacion.id(), operacion.inicio());
    }
}
