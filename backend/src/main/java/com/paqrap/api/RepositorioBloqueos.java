package com.paqrap.api;

import com.paqrap.api.CargasDeBloqueos.Carga;
import com.paqrap.api.CargasDeBloqueos.Validacion;

import java.time.YearMonth;
import java.util.List;
import java.util.Optional;

/** Dónde quedan los bloqueos cargados desde la pantalla: MySQL o la carpeta de cargas. */
interface RepositorioBloqueos {
    /** {@code MYSQL} o {@code ARCHIVOS}. */
    String destino();

    Optional<Carga> de(YearMonth periodo);

    List<Carga> todas();

    /** Reemplaza la carga del mes, si la había, por la validación recibida. */
    Carga guardar(YearMonth periodo, String nombre, String texto, Validacion validacion);

    boolean eliminar(YearMonth periodo);
}
