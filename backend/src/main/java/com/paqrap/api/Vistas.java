package com.paqrap.api;

import com.paqrap.api.ApiModels.AvanceVista;
import com.paqrap.api.ApiModels.AlmacenVista;
import com.paqrap.api.ApiModels.BloqueoVista;
import com.paqrap.api.ApiModels.Coordenada;
import com.paqrap.api.ApiModels.PedidoVista;
import com.paqrap.api.ApiModels.ResumenVista;
import com.paqrap.api.ApiModels.RutaVista;
import com.paqrap.api.ApiModels.VehiculoVista;
import com.paqrap.api.ApiModels.StockAlmacenVista;
import com.paqrap.api.ApiModels.PasoVista;
import com.paqrap.api.ApiModels.TrayectoVista;
import com.paqrap.modelo.Pedido;
import com.paqrap.modelo.Almacen;
import com.paqrap.modelo.Bloqueo;
import com.paqrap.modelo.Ruta;
import com.paqrap.modelo.Ubicacion;
import com.paqrap.modelo.Vehiculo;
import com.paqrap.simulacion.AvanceDeLaOperacion;
import com.paqrap.simulacion.MedicionDePlanificacion;
import com.paqrap.simulacion.ResumenSimulacion;
import com.paqrap.simulacion.Trayecto;

import java.util.List;

/** Copias inmutables para evitar exponer el estado mutable del motor en JSON. */
final class Vistas {
    private Vistas() { }

    static Coordenada coordenada(Ubicacion ubicacion) {
        return new Coordenada(ubicacion.x(), ubicacion.y());
    }

    static AlmacenVista almacen(Almacen almacen) {
        return new AlmacenVista(almacen.getId(), almacen.getTipo().name(),
                coordenada(almacen.getUbicacion()), almacen.getStockInicial());
    }

    static StockAlmacenVista stock(Almacen almacen) {
        return new StockAlmacenVista(almacen.getId(), almacen.getTipo().name(),
                coordenada(almacen.getUbicacion()),
                almacen.esInventarioInfinito() ? null : almacen.getStockInicial(),
                almacen.esInventarioInfinito(), almacen.esInventarioInfinito()
                        ? null : Almacen.CAPACIDAD_MAXIMA_INTERMEDIO);
    }

    static BloqueoVista bloqueo(Bloqueo bloqueo) {
        return new BloqueoVista(bloqueo.inicio(), bloqueo.fin(),
                bloqueo.nodos().stream().map(Vistas::coordenada).toList());
    }

    static PedidoVista pedido(Pedido pedido, String estado, String motivo) {
        return new PedidoVista(pedido.getId(), pedido.getIdOriginal(),
                coordenada(pedido.getDestino()), pedido.getCantidad(),
                pedido.getFechaRegistro(), pedido.getFechaLimite(), estado, motivo);
    }

    static List<PedidoVista> pedidos(List<Pedido> pedidos, String estado, String motivo) {
        return pedidos.stream().map(p -> pedido(p, estado, motivo)).toList();
    }

    static VehiculoVista vehiculo(Vehiculo vehiculo) {
        return new VehiculoVista(vehiculo.getId(), vehiculo.getTipo().name(),
                coordenada(vehiculo.getUbicacion()), vehiculo.getEstado().name(),
                vehiculo.getCapacidad(), vehiculo.getCargaABordo(), null, null, null, null,
                vehiculo.getDisponibleDesde());
    }

    static RutaVista ruta(Ruta ruta) {
        return new RutaVista(ruta.getId(), ruta.getVehiculo().getId(),
                ruta.getVehiculo().getTipo().name(), ruta.getAlmacen().getId(),
                coordenada(ruta.getAlmacen().getUbicacion()), ruta.getCargaTotal(),
                ruta.getDistanciaTotalKm(), ruta.getCostoTotal(),
                pedidos(ruta.getPedidos(), "PLANIFICADO", null));
    }

    static AvanceVista avance(AvanceDeLaOperacion avance, MedicionDePlanificacion medicion) {
        return new AvanceVista(avance.pedidosEntregados(), avance.productosEntregados(),
                avance.pedidosVencidos(), avance.productosVencidos(),
                avance.productosABordo(), medicion.pedidosEnCola(), medicion.milisegundos());
    }

    /** Horarios del mismo evaluador, respetando programas de varios viajes por unidad. */
    static List<RutaVista> rutas(com.paqrap.modelo.Solucion plan,
            java.time.LocalDateTime reloj, com.paqrap.planificador.Evaluador evaluador) {
        var viajes = plan.getRutas();
        var vistas = new java.util.ArrayList<RutaVista>(viajes.stream().map(Vistas::ruta).toList());
        for (var programa : com.paqrap.planificador.Evaluador.indicesPorVehiculo(viajes).values()) {
            var rutas = programa.stream().map(viajes::get).toList();
            var medidas = evaluador.evaluarPrograma(rutas.get(0).getVehiculo(), rutas, reloj);
            for (int i = 0; i < programa.size(); i++) {
                var medida = medidas.get(i);
                if (!medida.factible()) continue;
                var v = vistas.get(programa.get(i));
                vistas.set(programa.get(i), new RutaVista(v.id(), v.vehiculoId(), v.tipoVehiculo(),
                        v.almacenId(), v.origen(), v.carga(), v.distanciaKm(), v.costo(), v.paradas(),
                        medida.horaCarga(), java.util.Map.copyOf(medida.horasLlegada())));
            }
        }
        return List.copyOf(vistas);
    }

    static ResumenVista resumen(ResumenSimulacion resumen) {
        return new ResumenVista(resumen.inicio(), resumen.fin(), resumen.pedidosRecibidos(),
                resumen.pedidosOriginalesCompletos(), resumen.pedidosOriginalesEnPlazo(),
                resumen.pedidosPendientes(), resumen.productosRecibidos(),
                resumen.distanciaTotalKm(), resumen.costoTotal(),
                resumen.iteracionesDePlanificacion(), resumen.huboColapso(),
                resumen.instanteDelColapso(), resumen.pedidoQueColapso() == null
                        ? null : resumen.pedidoQueColapso().getId());
    }

    static TrayectoVista trayecto(Trayecto trayecto) {
        return new TrayectoVista(trayecto.unidadId(), trayecto.pasos().stream()
                .map(p -> new PasoVista(coordenada(p.ubicacion()), p.instante(), p.hito().name(),
                        p.pedidoId(), p.cargaAbordo()))
                .toList());
    }
}
