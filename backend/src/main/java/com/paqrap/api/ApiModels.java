package com.paqrap.api;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.NotBlank;
import com.paqrap.modelo.TipoAveria;

import java.time.LocalDateTime;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** JSON publico; ninguna clase mutable del planificador se serializa directamente. */
public final class ApiModels {
    private ApiModels() { }

    public enum Escenario { OPERACION_DIARIA, PERIODO_5_DIAS, COLAPSO }
    public enum Algoritmo { GRASP, TABU }
    public enum Estado { PENDIENTE, EN_CURSO, PAUSADA, TERMINADA, COLAPSADA, FALLIDA, CANCELADA }

    public record CorridaActivaVista(UUID id, Estado estado, Escenario escenario,
            LocalDateTime inicio, LocalDateTime reloj) { }

    public record CrearEjecucionRequest(
            @NotNull Escenario escenario,
            @NotNull Algoritmo algoritmo,
            @NotNull LocalDateTime inicio,
            Integer horizonteDias,
            Long semilla,
            Integer pausaMs,
            /** Solo 5 días: minutos reales que debe durar la corrida (30 a 60). */
            Integer duracionObjetivoMin,
            /** Solo día a día: veces más rápido que el reloj real (1, 10, 60 o 240). */
            Integer velocidad,
            /** Opcional: minutos simulados por ventana (Sc); se combina con Sa. */
            Integer minutosPorVentana,
            /** Opcional: segundos reales por ventana (Sa). */
            Integer segundosPorVentana,
            /** Solo 5 días: fuerza el colapso el tercer día a las 12:00. */
            Boolean colapsoForzado
    ) {
        public CrearEjecucionRequest(Escenario escenario, Algoritmo algoritmo,
                LocalDateTime inicio, Integer horizonteDias, Long semilla) {
            this(escenario, algoritmo, inicio, horizonteDias, semilla, null);
        }

        public CrearEjecucionRequest(Escenario escenario, Algoritmo algoritmo,
                LocalDateTime inicio, Integer horizonteDias, Long semilla, Integer pausaMs) {
            this(escenario, algoritmo, inicio, horizonteDias, semilla, pausaMs,
                    null, null, null, null);
        }

        public CrearEjecucionRequest(Escenario escenario, Algoritmo algoritmo,
                LocalDateTime inicio, Integer horizonteDias, Long semilla, Integer pausaMs,
                Integer duracionObjetivoMin, Integer velocidad, Integer minutosPorVentana,
                Integer segundosPorVentana) {
            this(escenario, algoritmo, inicio, horizonteDias, semilla, pausaMs,
                    duracionObjetivoMin, velocidad, minutosPorVentana, segundosPorVentana, null);
        }
    }

    public record RegistrarAveriaRequest(@NotBlank String unidadId, @NotNull TipoAveria tipo) { }

    public record NodoPedidoRequest(@NotNull Integer x, @NotNull Integer y) { }
    public record NuevoPedidoRequest(@NotNull UUID solicitudId, @NotBlank String cliente,
            @NotNull @jakarta.validation.Valid NodoPedidoRequest destino, @NotNull Integer cantidad,
            @NotNull Integer horasPlazo,
            /** Opcional en la operación día a día: sin fecha, o con una pasada, se registra «ahora». */
            LocalDateTime fechaRegistro, UUID ejecucionId) { }

    public record PedidoRegistradoVista(String id, String cliente, Coordenada destino,
            int cantidad, int horasPlazo, LocalDateTime fechaRegistro,
            LocalDateTime fechaLimite, boolean persistente, UUID ejecucionId) { }
    public record AveriaVista(String unidadId, TipoAveria tipo, LocalDateTime instante,
                             String estado, int pedidosAfectados) {
        public AveriaVista(String unidadId, TipoAveria tipo, LocalDateTime instante,
                String estado) {
            this(unidadId, tipo, instante, estado, 0);
        }
    }
    public record StockAlmacenVista(String id, String tipo, Coordenada ubicacion,
                                   Integer disponible, boolean ilimitado, Integer capacidad) {
        public StockAlmacenVista(String id, String tipo, Coordenada ubicacion,
                                 Integer disponible, boolean ilimitado) {
            this(id, tipo, ubicacion, disponible, ilimitado, null);
        }
    }
    public record InventarioVista(LocalDateTime reloj, List<StockAlmacenVista> almacenes) { }

    public record Coordenada(int x, int y) { }

    public record PedidoVista(
            String id, String idOriginal, Coordenada destino, int cantidad,
            LocalDateTime fechaRegistro, LocalDateTime fechaLimite, String estado,
            String motivo
    ) { }

    public record VehiculoVista(
            String id, String tipo, Coordenada ubicacion, String estado, int capacidad,
            int cargaAbordo, String origenId, Double minutosAlOrigen,
            /** Km por calles hasta el almacén de referencia o retorno, con los bloqueos del instante. */
            Double kmAlOrigen,
            /** Km recorridos desde la última carga en almacén, sumados entre hitos del trayecto. */
            Double kmRecorridos,
            String retornoId, boolean retornando,
            /** Fin de una atención ya iniciada; no confundir con una detención sin plan. */
            LocalDateTime disponibleDesde
    ) {
        public VehiculoVista(String id, String tipo, Coordenada ubicacion, String estado,
                             int capacidad, int cargaAbordo, String origenId, Double minutosAlOrigen,
                             Double kmAlOrigen, Double kmRecorridos) {
            this(id, tipo, ubicacion, estado, capacidad, cargaAbordo, origenId, minutosAlOrigen,
                    kmAlOrigen, kmRecorridos, null, false, null);
        }
        public VehiculoVista(String id, String tipo, Coordenada ubicacion, String estado,
                             int capacidad, int cargaAbordo) {
            this(id, tipo, ubicacion, estado, capacidad, cargaAbordo, null, null, null, null,
                    null, false, null);
        }
        public VehiculoVista(String id, String tipo, Coordenada ubicacion, String estado,
                int capacidad, int cargaAbordo, String origenId, Double minutosAlOrigen,
                Double kmAlOrigen, Double kmRecorridos, LocalDateTime disponibleDesde) {
            this(id, tipo, ubicacion, estado, capacidad, cargaAbordo, origenId,
                    minutosAlOrigen, kmAlOrigen, kmRecorridos, null, false, disponibleDesde);
        }
    }

    /** Posición observada después de ejecutar un salto del simulador. */
    public record FotogramaVista(long indice, LocalDateTime reloj,
                                List<VehiculoVista> vehiculos, InventarioVista inventario) { }

    public record FotogramasVista(long primero, long siguiente, boolean completo,
                                 List<FotogramaVista> fotogramas) { }

    /** Hito del recorrido de una unidad dentro de una ventana. */
    public record PasoVista(Coordenada ubicacion, LocalDateTime instante, String hito,
                            String pedidoId, int cargaAbordo) { }
    public record TrayectoVista(String vehiculoId, List<PasoVista> pasos) { }

    /**
     * Plan que estuvo vigente desde este instante hasta la siguiente replanificación, con lo que
     * cada unidad alcanzó a recorrer de él antes del corte {@code hasta} y los pedidos que dejó
     * sin asignar.
     */
    public record PlanVista(long indice, LocalDateTime reloj, List<RutaVista> rutas,
                            LocalDateTime hasta, List<TrayectoVista> trayectos,
                            List<PedidoVista> noAsignados, boolean soloRetorno) {
        public PlanVista(long indice, LocalDateTime reloj, List<RutaVista> rutas,
                         LocalDateTime hasta, List<TrayectoVista> trayectos, List<PedidoVista> noAsignados) {
            this(indice, reloj, rutas, hasta, trayectos, noAsignados, false);
        }
        public PlanVista(long indice, LocalDateTime reloj, List<RutaVista> rutas) {
            this(indice, reloj, rutas, null, List.of(), List.of());
        }

        public PlanVista(long indice, LocalDateTime reloj, List<RutaVista> rutas,
                         LocalDateTime hasta, List<TrayectoVista> trayectos) {
            this(indice, reloj, rutas, hasta, trayectos, List.of());
        }
    }
    public record PlanesVista(long primero, long siguiente, boolean completo,
                             List<PlanVista> planes) { }

    public record RutaVista(
            String id, String vehiculoId, String tipoVehiculo, String almacenId,
            Coordenada origen, int carga, double distanciaKm, double costo,
            List<PedidoVista> paradas, LocalDateTime salidaPrevista,
            java.util.Map<String, LocalDateTime> llegadasPrevistas
    ) {
        public RutaVista(String id, String vehiculoId, String tipoVehiculo, String almacenId,
                Coordenada origen, int carga, double distanciaKm, double costo, List<PedidoVista> paradas) {
            this(id, vehiculoId, tipoVehiculo, almacenId, origen, carga, distanciaKm, costo,
                    paradas, null, java.util.Map.of());
        }
    }

    public record AvanceVista(
            int pedidosEntregados, int productosEntregados, int pedidosVencidos,
            int productosVencidos, int productosAbordo, int pedidosEnCola,
            long milisegundosPlanificacion
    ) { }

    public record ResumenVista(
            LocalDateTime inicio, LocalDateTime fin, int pedidosRecibidos,
            int pedidosOriginalesCompletos, int pedidosOriginalesEnPlazo,
            int pedidosPendientes, int productosRecibidos, double distanciaTotalKm,
            double costoTotal, int iteracionesPlanificacion, boolean huboColapso,
            LocalDateTime instanteColapso, String pedidoQueColapso
    ) { }

    public record EjecucionVista(
            UUID id, Estado estado, Escenario escenario, Algoritmo algoritmo,
            LocalDateTime inicio, LocalDateTime reloj, LocalDateTime actualizado,
            AvanceVista avance, List<VehiculoVista> vehiculos, List<RutaVista> rutas,
            List<PedidoVista> noAsignados, ResumenVista resumen,
            String codigoError, String mensajeError, boolean calculandoRutas,
            RitmoVista ritmo, List<TrayectoVista> trayectos, ColapsoVista colapso
    ) {
        public EjecucionVista(UUID id, Estado estado, Escenario escenario, Algoritmo algoritmo,
                LocalDateTime inicio, LocalDateTime reloj, LocalDateTime actualizado,
                AvanceVista avance, List<VehiculoVista> vehiculos, List<RutaVista> rutas,
                List<PedidoVista> noAsignados, ResumenVista resumen,
                String codigoError, String mensajeError) {
            this(id, estado, escenario, algoritmo, inicio, reloj, actualizado, avance,
                    vehiculos, rutas, noAsignados, resumen, codigoError, mensajeError, false);
        }

        public EjecucionVista(UUID id, Estado estado, Escenario escenario, Algoritmo algoritmo,
                LocalDateTime inicio, LocalDateTime reloj, LocalDateTime actualizado,
                AvanceVista avance, List<VehiculoVista> vehiculos, List<RutaVista> rutas,
                List<PedidoVista> noAsignados, ResumenVista resumen,
                String codigoError, String mensajeError, boolean calculandoRutas) {
            this(id, estado, escenario, algoritmo, inicio, reloj, actualizado, avance,
                    vehiculos, rutas, noAsignados, resumen, codigoError, mensajeError,
                    calculandoRutas, null, List.of(), null);
        }
    }

    /**
     * Ritmo de la corrida: cada {@code saMs} reales se publica una ventana de unos
     * {@code minutosPorVentana} simulados. La ventana visible va de {@code relojDesde} a
     * {@code relojHasta}, se reproduce en {@code duracionVentanaMs} y {@code k} es su
     * proporción real (simulado / real). Con {@code publicadoMs} y {@code servidorAhoraMs} el
     * visualizador ancla su reloj al tiempo real sin depender de cuántos cuadros dibuja.
     */
    public record RitmoVista(
            long saMs, double minutosPorVentana, double k, Integer duracionObjetivoMin,
            Integer velocidad, int ventana, int ventanas, LocalDateTime relojDesde,
            LocalDateTime relojHasta, long publicadoMs, Long transcurridoAlPausarMs,
            long servidorAhoraMs, int ventanasRebasadas, long duracionEstimadaMs,
            long duracionVentanaMs, long inicioRealMs, Long finRealMs
    ) { }

    /** Detalle del primer incumplimiento, con la foto de la operación en ese momento. */
    public record ColapsoVista(
            LocalDateTime instante, PedidoVista pedido, int ventana, long milisegundosReales,
            int pedidosEntregados, int pedidosVencidos, int pedidosEnCola,
            int vehiculosDisponibles, int vehiculosAveriados, int replanificaciones
    ) { }

    /** Hecho de la operación (replanificación, avería, colapso) en orden de ocurrencia. */
    public record EventoOperacionVista(long indice, String tipo, LocalDateTime reloj,
                                       String vehiculoId, String pedidoId,
                                       String vehiculoNuevoId, String detalle) { }
    public record EventosOperacionVista(long primero, long siguiente, boolean completo,
                                        List<EventoOperacionVista> eventos) { }

    public record EventoVista(String tipo, EjecucionVista ejecucion) { }
    public record ErrorVista(String codigo, String mensaje) { }

    public record PeriodoVista(
            String periodo, int pedidos, int bloqueos, int jornadasMantenimiento,
            boolean mantenimientoDisponible, LocalDate primeraFechaPedido
    ) { }

    /** Valores vigentes de un tipo de unidad junto con los del caso, para poder compararlos. */
    public record TipoFlotaVista(String tipo, int capacidad, double velocidadKmH,
                                 double costoPorKm, int capacidadDelCaso,
                                 double velocidadDelCaso, double costoDelCaso,
                                 int unidades, int activas) { }
    public record UnidadFlotaVista(String id, String tipo, Coordenada ubicacionInicial,
                                   boolean activa, boolean agregada, int capacidad,
                                   double velocidadKmH, double costoPorKm) { }
    public record FlotaVista(List<TipoFlotaVista> tipos, List<UnidadFlotaVista> unidades,
                             boolean modificada) { }
    public record ActualizarTipoFlotaRequest(Integer capacidad, Double velocidadKmH,
                                             Double costoPorKm) { }
    public record NuevaUnidadRequest(@NotNull com.paqrap.modelo.TipoVehiculo tipo,
                                     Coordenada ubicacion) { }
    public record ActualizarUnidadRequest(Boolean activa, Coordenada ubicacion) { }

    public record LineaRechazadaVista(int numero, String linea, String motivo) { }
    /** Resultado de una carga masiva de ventas; {@code reemplazo} indica si el mes ya tenía datos. */
    public record CargaVentasVista(String periodo, String nombre, int leidas, int registros,
                                   int descartados, List<LineaRechazadaVista> errores,
                                   LocalDateTime primerPedido, LocalDateTime ultimoPedido,
                                   LocalDateTime cargadoEn, boolean persistente, Boolean reemplazo) { }

    public record AlmacenVista(String id, String tipo, Coordenada ubicacion,
                               int stockInicial) { }
    public record BloqueoVista(LocalDateTime inicio, LocalDateTime fin,
                               List<Coordenada> nodos) { }
    /**
     * Archivo de pedidos sumado a una corrida activa. {@code ajustados}: líneas con recepción ya
     * pasada que se registraron con la hora actual; {@code repetidos}: líneas que ya se habían
     * cargado en esta corrida.
     */
    public record CargaEnCorridaVista(UUID ejecucionId, String periodo, int leidas, int registrados,
                                      int ajustados, int repetidos, List<LineaRechazadaVista> errores,
                                      int descartados, LocalDateTime primeraRecepcion,
                                      LocalDateTime ultimaRecepcion, boolean persistente) { }
    public record BloqueosCargadosVista(List<BloqueoVista> aceptados,
                                        List<LineaRechazadaVista> rechazados) { }
    public record RefrigerioUnidadVista(String unidadId, LocalDateTime inicio, LocalDateTime fin) { }
    public record AgendaRefrigeriosVista(String modo, LocalDate fecha, List<RefrigerioUnidadVista> intervalos) { }

    public record HorarioRefrigerioVista(List<Integer> horasInicio, int duracionMinutos) {
        static HorarioRefrigerioVista delMotor() {
            return new HorarioRefrigerioVista(com.paqrap.modelo.Turnos.horasDeRefrigerio(),
                    (int) Math.round(com.paqrap.modelo.Turnos.HORAS_DE_REFRIGERIO * 60));
        }
    }
    public record MapaDatosVista(List<AlmacenVista> almacenes,
                                 List<BloqueoVista> bloqueos, HorarioRefrigerioVista refrigerio) {
        public MapaDatosVista(List<AlmacenVista> almacenes, List<BloqueoVista> bloqueos) {
            this(almacenes, bloqueos, HorarioRefrigerioVista.delMotor());
        }
    }

    /** Archivo de ventas o de bloqueos guardado en la base y cuántos registros aportó. */
    public record ArchivoBaseVista(long id, String tipo, String nombre, LocalDate periodoInicio,
                                   LocalDate periodoFin, int registros, LocalDateTime primero,
                                   LocalDateTime ultimo) { }
    /** Estado de la base para la pantalla de carga; {@code disponible} es falso en modo archivos. */
    public record EstadoBaseVista(boolean disponible, String fuente, int pedidos, int bloqueos,
                                  int mantenimientos, int pedidosManuales, int mesesEnMemoria,
                                  List<ArchivoBaseVista> archivos) { }
    /** Resultado de guardar un archivo en la base; {@code reemplazo} indica que sustituyó a otro. */
    public record CargaBaseVista(long archivoId, String tipo, String periodo, String nombre,
                                 int leidas, int registros, int descartados,
                                 List<LineaRechazadaVista> errores, LocalDateTime primero,
                                 LocalDateTime ultimo, boolean reemplazo) { }
    public record VaciarBaseRequest(String confirmacion, Boolean incluirMantenimiento) { }
    /** Lo que se eliminó al vaciar: filas de la base y cargas que vivían fuera de ella. */
    public record VaciadoBaseVista(int pedidos, int bloqueos, int mantenimientos, int archivos,
                                   int mesesEnMemoria, int pedidosManuales) { }
}
