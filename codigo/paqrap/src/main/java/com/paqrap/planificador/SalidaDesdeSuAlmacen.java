package com.paqrap.planificador;

import com.paqrap.modelo.Almacen;
import com.paqrap.modelo.Ruta;
import com.paqrap.modelo.Solucion;
import com.paqrap.modelo.Vehiculo;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Pasada final: una unidad que ya está en un almacén sale cargada de ahí, salvo que cargar en
 * otro sea de verdad mejor.
 *
 * <h2>Por qué hace falta</h2>
 *
 * Con distancia Manhattan, si un almacén intermedio queda "de camino" entre donde está la unidad
 * y su primer cliente, ir a cargar allí mide exactamente lo mismo que salir cargada: mismos
 * kilómetros, mismo costo y misma hora de llegada. El objetivo no ve diferencia, y la búsqueda
 * tabú —que cambia el almacén de un viaje o abre viajes con un almacén al azar— puede dejar a la
 * unidad saliendo vacía del central para recargar en un intermedio. En el mapa se ve como un
 * despropósito, y además gasta sin necesidad el stock del intermedio, que es limitado.
 *
 * <h2>Qué hace</h2>
 *
 * Para el primer viaje de cada unidad que está parada en un almacén y carga en otro, prueba
 * cargar donde está. Se queda con el cambio solo si el objetivo completo —costo, inventario,
 * plazos y espera— no empeora; ante un empate gana salir cargada. Si ir al otro almacén era
 * mejor de verdad (por ejemplo, porque donde está no queda stock), el plan no cambia.
 */
public final class SalidaDesdeSuAlmacen {
    private SalidaDesdeSuAlmacen() {
    }

    /** Modifica la solución recibida y devuelve cuántos viajes cambiaron de almacén. */
    public static int aplicar(Solucion solucion, EstadoOperacion estado, Parametros parametros,
            Evaluador evaluador) {
        Objects.requireNonNull(solucion);
        Objects.requireNonNull(estado);
        double valor = evaluador.objetivo(solucion, estado, parametros);
        if (Double.isInfinite(valor)) {
            return 0;
        }

        int cambios = 0;
        Set<String> vistas = new HashSet<>();
        for (Ruta viaje : List.copyOf(solucion.getRutas())) {
            Vehiculo unidad = viaje.getVehiculo();
            if (!vistas.add(unidad.getId()) || viaje.saleYaCargado() || viaje.estaVacia()) {
                continue;
            }
            Almacen donde = almacenEn(unidad, estado);
            Almacen actual = viaje.getAlmacen();
            if (donde == null || donde.getId().equals(actual.getId())) {
                continue;
            }

            viaje.reasignarAlmacen(donde);
            double nuevo = evaluador.objetivo(solucion, estado, parametros);
            if (nuevo <= valor) {
                valor = nuevo;
                cambios++;
            } else {
                viaje.reasignarAlmacen(actual);
            }
        }
        if (cambios > 0) {
            evaluador.sincronizarMetricas(solucion, estado);
        }
        return cambios;
    }

    private static Almacen almacenEn(Vehiculo unidad, EstadoOperacion estado) {
        for (Almacen almacen : estado.getAlmacenes()) {
            if (almacen.getUbicacion().equals(unidad.getUbicacion())) {
                return almacen;
            }
        }
        return null;
    }
}
