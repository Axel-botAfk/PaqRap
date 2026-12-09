package com.paqrap.api;

import java.util.List;

/**
 * Formas JSON de la pantalla Parámetros: dimensiones del mapa, rangos del semáforo y atributos de
 * las averías. Cada valor viaja con su valor por defecto para que la pantalla pueda restablecerlo.
 */
public final class ParametrosVistas {
    private ParametrosVistas() { }

    /**
     * Estado de todos los parámetros. {@code editable} es falso en modo archivos (sin base de
     * datos), donde solo se muestran los valores por defecto.
     */
    public record ParametrosVista(boolean editable, String fuente, MapaVista mapa,
                                  List<UmbralVista> semaforo, List<AveriaVista> averias) { }

    /**
     * {@code anchoKm}/{@code altoKm} es lo guardado; {@code enUso...} es lo que tiene el servidor
     * cargado en memoria. El mapa solo se lee al arrancar, así que si difieren
     * ({@code requiereReinicio}) el cambio se aplicará al reiniciar el servidor. Los mínimos son
     * las coordenadas más lejanas ya cargadas: el mapa no puede ser menor.
     */
    public record MapaVista(int anchoKm, int altoKm, int enUsoAnchoKm, int enUsoAltoKm,
                            int defectoAnchoKm, int defectoAltoKm, boolean requiereReinicio,
                            int minimoAnchoKm, int minimoAltoKm, int maximoLadoKm) { }

    /** {@code tipo} es CARGA (unidades de transporte) o STOCK (almacenes); valores en porcentaje. */
    public record UmbralVista(String tipo, int corteBajo, int corteAlto,
                              int defectoBajo, int defectoAlto) { }

    /**
     * Atributos editables de un tipo de avería. {@code diasTaller} y {@code horaReingreso} son
     * nulos en los tipos sin taller.
     */
    public record AveriaVista(String codigo, String descripcion, boolean usaTaller,
                              int permanenciaMinutos, boolean regresaAlCentral,
                              Integer diasTaller, Integer horaReingreso,
                              int defectoPermanenciaMinutos, boolean defectoRegresaAlCentral,
                              Integer defectoDiasTaller, Integer defectoHoraReingreso) { }

    public record MapaSolicitud(Integer anchoKm, Integer altoKm) { }

    public record UmbralSolicitud(Integer corteBajo, Integer corteAlto) { }

    public record AveriaSolicitud(Integer permanenciaMinutos, Boolean regresaAlCentral,
                                  Integer diasTaller, Integer horaReingreso) { }
}
