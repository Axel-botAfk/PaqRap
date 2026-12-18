package com.paqrap.api;

import com.paqrap.api.ApiModels.Algoritmo;
import com.paqrap.api.ApiModels.AvanceVista;
import com.paqrap.api.ApiModels.ColapsoVista;
import com.paqrap.api.ApiModels.CrearEjecucionRequest;
import com.paqrap.api.ApiModels.EjecucionVista;
import com.paqrap.api.ApiModels.Escenario;
import com.paqrap.api.ApiModels.Estado;
import com.paqrap.api.ApiModels.EventoOperacionVista;
import com.paqrap.api.ApiModels.EventosOperacionVista;
import com.paqrap.api.ApiModels.EventoVista;
import com.paqrap.api.ApiModels.FotogramaVista;
import com.paqrap.api.ApiModels.FotogramasVista;
import com.paqrap.api.ApiModels.PedidoVista;
import com.paqrap.api.ApiModels.PlanVista;
import com.paqrap.api.ApiModels.PlanesVista;
import com.paqrap.api.ApiModels.RitmoVista;
import com.paqrap.api.ApiModels.RutaVista;
import com.paqrap.api.ApiModels.RegistrarAveriaRequest;
import com.paqrap.api.ApiModels.AveriaVista;
import com.paqrap.api.ApiModels.InventarioVista;
import com.paqrap.api.ApiModels.TrayectoVista;
import com.paqrap.api.ApiModels.VehiculoVista;
import com.paqrap.modelo.Almacen;
import com.paqrap.modelo.Averia;
import com.paqrap.modelo.EstadoVehiculo;
import com.paqrap.modelo.Pedido;
import com.paqrap.modelo.Ruta;
import com.paqrap.modelo.Solucion;
import com.paqrap.modelo.Vehiculo;
import com.paqrap.planificador.Evaluador;
import com.paqrap.planificador.EstadoOperacion;
import com.paqrap.planificador.Parametros;
import com.paqrap.planificador.Planificador;
import com.paqrap.planificador.grasp.Grasp;
import com.paqrap.planificador.ruteo.EnrutadorBloqueos;
import com.paqrap.planificador.ruteo.MapaBloqueos;
import com.paqrap.planificador.tabu.BusquedaTabu;
import com.paqrap.simulacion.ResumenSimulacion;
import com.paqrap.simulacion.Simulador;
import com.paqrap.simulacion.Observador;
import com.paqrap.simulacion.MedicionDePlanificacion;
import com.paqrap.simulacion.AvanceDeLaOperacion;
import com.paqrap.simulacion.Trayecto;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.Future;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

/**
 * Una ejecucion es un trabajo acotado, no una peticion HTTP bloqueante.
 *
 * El simulador conserva su propia cadencia de replanificación (latido de 30 min, mínimo de 15
 * y cortes por llegadas, bloqueos y averías), de modo que la velocidad de pantalla no cambia
 * ninguna decisión. Lo que marca el {@link Marcapasos} es la publicación: las iteraciones se
 * juntan hasta cruzar el siguiente límite de una grilla fija de Sc minutos simulados, la ventana
 * se publica entera (planes, recorridos, posiciones e inventario) y se espera n × Sa antes de
 * seguir, con n los límites cruzados. Así N límites duran N × Sa.
 */
@Service
final class EjecucionesService {
    private static final int MAX_REGISTROS = 32;
    private static final int MAX_SIMULTANEAS = 3;
    private static final int MAX_FOTOGRAMAS = 2048;
    private static final int MAX_PLANES = 2048;
    private static final int MAX_EVENTOS = 4096;
    private static final int PAGINA_FOTOGRAMAS = 100;
    /**
     * La operación día a día no tiene fin: corre mientras el servidor esté arriba. El horizonte
     * solo acota el reloj del simulador, que necesita uno.
     */
    static final int DIAS_OPERACION_DIARIA = 365;
    static final ZoneId ZONA_POR_DEFECTO = ZoneId.of("America/Lima");
    private static final Algoritmo ALGORITMO_OPERACION = Algoritmo.TABU;
    private final ZoneId zona;
    private final DatosFuente datos;
    private final FlotaService flota;
    private final EventosWebSocket eventos;
    private final Marcapasos.Reloj reloj;
    private final ConcurrentMap<UUID, Ejecucion> ejecuciones = new ConcurrentHashMap<>();
    private final ThreadPoolExecutor executor = new ThreadPoolExecutor(
            MAX_SIMULTANEAS, MAX_SIMULTANEAS, 0L, TimeUnit.MILLISECONDS, new ArrayBlockingQueue<>(2),
            trabajo -> {
                Thread hilo = new Thread(trabajo, "paqrap-simulacion");
                hilo.setDaemon(true);
                return hilo;
            }, new ThreadPoolExecutor.AbortPolicy());

    @Autowired
    EjecucionesService(DatosFuente datos, EventosWebSocket eventos, FlotaService flota,
                       @Value("${paqrap.zona-horaria:America/Lima}") String zona) {
        this(datos, eventos, Marcapasos.SISTEMA, flota, ZoneId.of(zona));
    }

    EjecucionesService(DatosFuente datos, EventosWebSocket eventos, Marcapasos.Reloj reloj) {
        this(datos, eventos, reloj, new FlotaService(datos));
    }

    EjecucionesService(DatosFuente datos, EventosWebSocket eventos, Marcapasos.Reloj reloj,
                       FlotaService flota) {
        this(datos, eventos, reloj, flota, ZONA_POR_DEFECTO);
    }

    EjecucionesService(DatosFuente datos, EventosWebSocket eventos, Marcapasos.Reloj reloj,
                       FlotaService flota, ZoneId zona) {
        this.datos = datos;
        this.flota = flota;
        this.eventos = eventos;
        this.reloj = reloj;
        this.zona = zona;
    }

    /** Hora de la empresa según el reloj de pared, sin depender de la zona del servidor. */
    LocalDateTime ahora() {
        return LocalDateTime.ofInstant(Instant.ofEpochMilli(reloj.ahoraMs()), zona);
    }

    EjecucionVista crear(CrearEjecucionRequest request) {
        if (request == null || request.escenario() == null || request.algoritmo() == null
                || request.inicio() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SOLICITUD_INVALIDA",
                    "Escenario, algoritmo e inicio son obligatorios.");
        }
        if (request.escenario() == Escenario.OPERACION_DIARIA) {
            throw new ApiException(HttpStatus.CONFLICT, "OPERACION_AUTOMATICA",
                    "La operación día a día no se configura: se abre sola al iniciar el servidor.");
        }
        int dias = dias(request);
        if (request.pausaMs() != null && (request.pausaMs() < 0 || request.pausaMs() > 500)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "PAUSA_INVALIDA",
                    "La pausa de demostración debe estar entre 0 y 500 ms.");
        }
        RitmoEscenario ritmo = RitmoEscenario.para(request, dias);
        DatosFuente.DatosEntrada entrada = datos.cargar(request.inicio(), dias);
        return iniciar(request, dias, ritmo, entrada, false);
    }

    /**
     * Abre la operación día a día: arranca en el siguiente múltiplo de Sa del reloj de pared,
     * a tiempo real (K = 1) y sin pedidos. No lee ventas, bloqueos ni mantenimiento de los
     * archivos del curso: solo atiende lo que se registra mientras corre.
     *
     * Si ya hay una abierta, la devuelve: solo existe una operación a la vez.
     */
    synchronized EjecucionVista abrirOperacionDiaria() {
        for (Ejecucion ejecucion : ejecuciones.values()) {
            if (ejecucion.diaria && !esFinal(ejecucion.vista.estado())) return consultar(ejecucion.vista.id());
        }
        long sa = RitmoEscenario.SA_DIA_A_DIA.toMillis();
        LocalDateTime ahora = ahora();
        long ms = ahora.atZone(zona).toInstant().toEpochMilli();
        LocalDateTime inicio = LocalDateTime.ofInstant(
                Instant.ofEpochMilli((ms + sa - 1) / sa * sa), zona).truncatedTo(ChronoUnit.SECONDS);
        CrearEjecucionRequest request = new CrearEjecucionRequest(Escenario.OPERACION_DIARIA,
                ALGORITMO_OPERACION, inicio, null, 20260901L, null, null, 1, null, null);
        RitmoEscenario ritmo = RitmoEscenario.para(request, DIAS_OPERACION_DIARIA);
        var entrada = new DatosFuente.DatosEntrada(List.of(), List.of(),
                com.paqrap.modelo.PlanMantenimiento.vacio());
        return iniciar(request, DIAS_OPERACION_DIARIA, ritmo, entrada, true);
    }

    private EjecucionVista iniciar(CrearEjecucionRequest request, int dias, RitmoEscenario ritmo,
                                   DatosFuente.DatosEntrada entrada, boolean diaria) {
        limpiarAntiguas();
        if (ejecuciones.size() >= MAX_REGISTROS) {
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "CAPACIDAD_AGOTADA",
                    "Hay demasiadas ejecuciones registradas. Intente más tarde.");
        }

        UUID id = UUID.randomUUID();
        Ejecucion ejecucion = new Ejecucion(ritmo, new Marcapasos(reloj, ritmo.saMs()),
                Duration.ofDays(dias), request.inicio(), diaria);
        ejecucion.vista = new EjecucionVista(id, Estado.PENDIENTE,
                request.escenario(), request.algoritmo(), request.inicio(), request.inicio(),
                LocalDateTime.now(), null, List.of(), List.of(), List.of(), null, null, null,
                false, ritmoVista(ejecucion), List.of(), null);
        ejecucion.inventario = new InventarioVista(request.inicio(),
                datos.almacenes().stream().map(Vistas::stock).toList());
        // La flota se fija al crear la corrida: el mantenimiento posterior no la altera.
        var flotaBase = flota.vigente();
        var agenda = new com.paqrap.modelo.AgendaRefrigerios(flotaBase,
                request.semilla() == null ? 20260901L : request.semilla());
        ejecucion.flota = flotaBase.stream().map(v -> v.conRefrigerio(agenda.horario(v.getId()))).toList();
        entrada.ventas().stream().map(Pedido::getId).filter(p -> p.startsWith("MAN-"))
                .forEach(ejecucion.pedidosManuales::add);
        ejecuciones.put(id, ejecucion);
        try {
            ejecucion.tarea = executor.submit(() -> correr(ejecucion, request, dias, entrada));
        } catch (RejectedExecutionException e) {
            ejecuciones.remove(id);
            throw new ApiException(HttpStatus.TOO_MANY_REQUESTS, "EJECUCIONES_OCUPADAS",
                    "El servidor ya está procesando el máximo de simulaciones.");
        }
        return ejecucion.vista;
    }

    /** Estado actual con el ancla del reloj al día, para retomar tras recargar la página. */
    EjecucionVista consultar(UUID id) {
        Ejecucion ejecucion = obtener(id);
        synchronized (ejecucion) {
            return conRitmo(ejecucion.vista, ritmoVista(ejecucion));
        }
    }

    /** Agenda individual por fecha visible; no se envía el horizonte anual de operación diaria. */
    ApiModels.AgendaRefrigeriosVista refrigerios(UUID id, java.time.LocalDate fecha) {
        Ejecucion e = obtener(id);
        if (fecha.isBefore(e.inicio.toLocalDate())
                || fecha.isAfter(e.inicio.plus(e.horizonte).toLocalDate())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "FECHA_FUERA_HORIZONTE",
                    "La fecha debe pertenecer a la corrida.");
        }
        // Incluye los días contiguos para interpolar trayectos que cruzan medianoche.
        LocalDateTime desde = fecha.minusDays(1).atStartOfDay();
        LocalDateTime hasta = fecha.plusDays(2).atStartOfDay();
        List<ApiModels.RefrigerioUnidadVista> intervalos = new ArrayList<>();
        for (long turno = com.paqrap.modelo.Turnos.indiceDeTurno(desde);
                com.paqrap.modelo.Turnos.inicioDelTurno(turno).isBefore(hasta); turno++) {
            for (Vehiculo v : e.flota) {
                LocalDateTime inicio = v.getHorarioRefrigerio().inicio(turno);
                LocalDateTime fin = inicio.plusHours(1);
                if (inicio.isBefore(hasta) && fin.isAfter(desde)) {
                    intervalos.add(new ApiModels.RefrigerioUnidadVista(v.getId(), inicio, fin));
                }
            }
        }
        intervalos.sort(java.util.Comparator.comparing(ApiModels.RefrigerioUnidadVista::inicio)
                .thenComparing(ApiModels.RefrigerioUnidadVista::unidadId));
        return new ApiModels.AgendaRefrigeriosVista("ESCALONADO", fecha, List.copyOf(intervalos));
    }

    List<ApiModels.CorridaActivaVista> activas(Escenario escenario) {
        return ejecuciones.values().stream().map(ejecucion -> {
            synchronized (ejecucion) {
                EjecucionVista vista = ejecucion.vista;
                // Sin escenario se listan todas: otro dispositivo aún no sabe cuál se inició.
                if ((escenario != null && vista.escenario() != escenario) || (vista.estado() != Estado.PENDIENTE
                        && vista.estado() != Estado.EN_CURSO && vista.estado() != Estado.PAUSADA)) {
                    return null;
                }
                return new ApiModels.CorridaActivaVista(vista.id(), vista.estado(),
                        vista.escenario(), vista.inicio(), vista.reloj());
            }
        }).filter(java.util.Objects::nonNull)
                .sorted(java.util.Comparator.comparing(ApiModels.CorridaActivaVista::inicio)
                        .thenComparing(ApiModels.CorridaActivaVista::id))
                .toList();
    }

    InventarioVista inventario(UUID id) {
        Ejecucion ejecucion = obtener(id);
        return ejecucion.inventario;
    }

    List<AveriaVista> averias(UUID id) {
        Ejecucion ejecucion = obtener(id);
        synchronized (ejecucion) { return List.copyOf(ejecucion.averias); }
    }

    AveriaVista registrarAveria(UUID id, RegistrarAveriaRequest solicitud) {
        Ejecucion ejecucion = obtener(id);
        synchronized (ejecucion) {
            Estado estado = ejecucion.vista.estado();
            if ((estado != Estado.EN_CURSO && estado != Estado.PAUSADA)
                    || ejecucion.simulador == null) {
                throw new ApiException(HttpStatus.CONFLICT, "EJECUCION_NO_ACTIVA",
                        "Solo se admiten averías durante una ejecución activa.");
            }
            String unidadId = solicitud.unidadId().trim();
            if (ejecucion.flota.stream().noneMatch(v -> v.getId().equals(unidadId))) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "UNIDAD_DESCONOCIDA",
                        "La unidad no pertenece a la flota de la corrida.");
            }
            if (ejecucion.averias.stream().anyMatch(a -> a.unidadId().equals(unidadId))) {
                throw new ApiException(HttpStatus.CONFLICT, "AVERIA_DUPLICADA",
                        "Ya se registró una avería para esta unidad en la corrida.");
            }
            LocalDateTime instante = ejecucion.inventario.reloj();
            Averia averia = new Averia(unidadId, instante, solicitud.tipo());
            ejecucion.simulador.registrarAveriaEnVivo(averia);
            AveriaVista vista = new AveriaVista(unidadId, solicitud.tipo(), instante, "REGISTRADA");
            ejecucion.averias.add(vista);
            registrarEvento(ejecucion, "AVERIA_REGISTRADA", instante, unidadId, null, null,
                    "Avería " + solicitud.tipo() + " registrada; se aplica en el siguiente corte.");
            return vista;
        }
    }

    ApiModels.PedidoRegistradoVista registrarPedido(UUID id, ApiModels.NuevoPedidoRequest solicitud,
                                                    PedidosManuales pedidos) {
        Ejecucion ejecucion = obtener(id);
        if (ejecucion.diaria) solicitud = conRecepcionEfectiva(solicitud);
        Pedido candidato = PedidosManuales.validar(solicitud);
        synchronized (ejecucion) {
            // Un reintento con la misma solicitud devuelve el mismo pedido, sin volver a encolarlo.
            if (ejecucion.pedidosManuales.contains(candidato.getId())) {
                Pedido previo = pedidos.buscar(candidato.getId());
                return pedidos.vista(previo != null ? previo : pedidos.guardar(solicitud), id);
            }
            if ((ejecucion.vista.estado() != Estado.EN_CURSO && ejecucion.vista.estado() != Estado.PAUSADA)
                    || ejecucion.simulador == null) {
                throw new ApiException(HttpStatus.CONFLICT, "EJECUCION_NO_ACTIVA",
                        "La corrida ya no acepta pedidos. Puede registrarlo para una siguiente corrida.");
            }
            synchronized (ejecucion.simulador) {
                try { ejecucion.simulador.validarPedidoEnVivo(candidato); }
                catch (IllegalArgumentException e) {
                    throw new ApiException(HttpStatus.CONFLICT, "FECHA_PEDIDO_FUERA_DE_CORRIDA", e.getMessage());
                }
                Pedido guardado = pedidos.guardar(solicitud);
                ejecucion.simulador.registrarPedidoEnVivo(guardado);
                ejecucion.pedidosManuales.add(guardado.getId());
                registrarEvento(ejecucion, "PEDIDO_REGISTRADO", guardado.getFechaRegistro(), null,
                        guardado.getId(), null, "Pedido manual recibido; se incorpora al siguiente corte aplicable.");
                return pedidos.vista(guardado, id);
            }
        }
    }

    EjecucionVista pausar(UUID id) {
        Ejecucion ejecucion = obtener(id);
        EjecucionVista vista;
        synchronized (ejecucion) {
            Estado estado = ejecucion.vista.estado();
            if (ejecucion.diaria) throw operacionSinPausa();
            if (estado == Estado.PAUSADA) return consultar(id);
            if (estado != Estado.EN_CURSO) {
                throw new ApiException(HttpStatus.CONFLICT, "EJECUCION_NO_PAUSABLE",
                        "Solo se puede pausar una ejecución en curso.");
            }
            ejecucion.marcapasos.pausar();
            vista = cambiarEstado(ejecucion.vista, Estado.PAUSADA, null, null);
            ejecucion.vista = conRitmo(vista, ritmoVista(ejecucion));
            vista = ejecucion.vista;
        }
        eventos.publicar(new EventoVista("PAUSADA", vista));
        return vista;
    }

    EjecucionVista reanudar(UUID id) {
        Ejecucion ejecucion = obtener(id);
        EjecucionVista vista;
        synchronized (ejecucion) {
            Estado estado = ejecucion.vista.estado();
            if (ejecucion.diaria) throw operacionSinPausa();
            if (estado == Estado.EN_CURSO) return consultar(id);
            if (estado != Estado.PAUSADA) {
                throw new ApiException(HttpStatus.CONFLICT, "EJECUCION_NO_PAUSADA",
                        "Solo se puede reanudar una ejecución en pausa.");
            }
            ejecucion.marcapasos.reanudar();
            vista = cambiarEstado(ejecucion.vista, Estado.EN_CURSO, null, null);
            ejecucion.vista = conRitmo(vista, ritmoVista(ejecucion));
            vista = ejecucion.vista;
        }
        eventos.publicar(new EventoVista("REANUDADA", vista));
        return vista;
    }

    private Ejecucion obtener(UUID id) {
        Ejecucion ejecucion = ejecuciones.get(id);
        if (ejecucion == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "EJECUCION_NO_ENCONTRADA",
                    "No existe una ejecución con ese identificador.");
        }
        return ejecucion;
    }

    FotogramasVista fotogramas(UUID id, long desde) {
        Ejecucion ejecucion = obtener(id);
        validarDesde(desde);
        synchronized (ejecucion) {
            long primero = ejecucion.fotogramas.isEmpty() ? ejecucion.siguienteIndice
                    : ejecucion.fotogramas.peekFirst().indice();
            long inicio = Math.max(desde, primero);
            List<FotogramaVista> pagina = new ArrayList<>();
            for (FotogramaVista fotograma : ejecucion.fotogramas) {
                if (fotograma.indice() >= inicio && pagina.size() < PAGINA_FOTOGRAMAS) {
                    pagina.add(fotograma);
                }
            }
            long siguiente = pagina.isEmpty() ? inicio : pagina.get(pagina.size() - 1).indice() + 1;
            return new FotogramasVista(primero, siguiente, esFinal(ejecucion.vista.estado()),
                    List.copyOf(pagina));
        }
    }

    PlanesVista planes(UUID id, long desde) {
        Ejecucion ejecucion = obtener(id);
        validarDesde(desde);
        synchronized (ejecucion) {
            long primero = ejecucion.planes.isEmpty() ? ejecucion.siguientePlan
                    : ejecucion.planes.peekFirst().indice();
            long inicio = Math.max(desde, primero);
            List<PlanVista> pagina = new ArrayList<>();
            for (PlanVista plan : ejecucion.planes) {
                if (plan.indice() >= inicio && pagina.size() < PAGINA_FOTOGRAMAS) {
                    pagina.add(plan);
                }
            }
            long siguiente = pagina.isEmpty() ? inicio : pagina.get(pagina.size() - 1).indice() + 1;
            return new PlanesVista(primero, siguiente, esFinal(ejecucion.vista.estado()),
                    List.copyOf(pagina));
        }
    }

    EventosOperacionVista eventosOperacion(UUID id, long desde) {
        Ejecucion ejecucion = obtener(id);
        validarDesde(desde);
        synchronized (ejecucion) {
            long primero = ejecucion.eventos.isEmpty() ? ejecucion.siguienteEvento
                    : ejecucion.eventos.peekFirst().indice();
            long inicio = Math.max(desde, primero);
            List<EventoOperacionVista> pagina = new ArrayList<>();
            for (EventoOperacionVista evento : ejecucion.eventos) {
                if (evento.indice() >= inicio && pagina.size() < PAGINA_FOTOGRAMAS) {
                    pagina.add(evento);
                }
            }
            long siguiente = pagina.isEmpty() ? inicio : pagina.get(pagina.size() - 1).indice() + 1;
            return new EventosOperacionVista(primero, siguiente, esFinal(ejecucion.vista.estado()),
                    List.copyOf(pagina));
        }
    }

    EjecucionVista cancelar(UUID id) {
        Ejecucion ejecucion = obtener(id);
        boolean reabrir = false;
        synchronized (ejecucion) {
            Estado estado = ejecucion.vista.estado();
            if (estado == Estado.PENDIENTE || estado == Estado.EN_CURSO || estado == Estado.PAUSADA) {
                ejecucion.finRealMs = reloj.ahoraMs();
                ejecucion.vista = cambiarEstado(ejecucion.vista, Estado.CANCELADA, null, null);
                if (ejecucion.tarea != null) ejecucion.tarea.cancel(true);
                eventos.publicar(new EventoVista("CANCELADA", ejecucion.vista));
                reabrir = ejecucion.diaria;
            }
        }
        // La operación no se apaga: detenerla es empezar de nuevo, sin pedidos ni bloqueos.
        if (reabrir) abrirOperacionDiaria();
        return ejecucion.vista;
    }

    /**
     * Archivo de ventas con el formato del curso ({@code ##d##h##m:x,y,cliente,cantidad,plazo})
     * sumado a una corrida activa. Cada línea es un alta individual, igual que el formulario: se
     * guarda en el registro de altas y entra en el siguiente corte que alcance su recepción.
     *
     * El mes sale del nombre ({@code ventas.202612.txt}) o, si no lo trae, del reloj de la
     * corrida. En la operación día a día una recepción ya pasada se registra con la hora actual.
     * Volver a subir el mismo archivo a la misma corrida no duplica pedidos.
     */
    ApiModels.CargaEnCorridaVista cargarPedidos(UUID id, String nombre, String texto,
                                                PedidosManuales pedidos) {
        Ejecucion ejecucion = obtener(id);
        exigirActiva(ejecucion);
        String normalizado = normalizar(texto);
        YearMonth mes = mesDelArchivo(nombre, "(\\d{4})(\\d{2})", ejecucion);
        var validacion = CargasDePedidos.validar(normalizado, mes);
        String[] lineas = normalizado.split("\n", -1);
        List<ApiModels.LineaRechazadaVista> errores = new ArrayList<>(validacion.errores().stream()
                .map(e -> new ApiModels.LineaRechazadaVista(e.numero(), e.linea(), e.motivo())).toList());
        // Las líneas válidas llegan en el mismo orden que el texto: se recupera su número para
        // informar errores y armar una clave estable que evita duplicar al volver a subirlo.
        java.util.Set<Integer> conError = new java.util.HashSet<>();
        for (var e : errores) conError.add(e.numero());
        record Linea(int numero, String texto, ApiModels.NuevoPedidoRequest solicitud) { }
        List<Linea> validas = new ArrayList<>();
        int ajustados = 0;
        int indice = 0;
        for (int i = 0; i < lineas.length && indice < validacion.pedidos().size(); i++) {
            String linea = lineas[i].trim();
            if (linea.isEmpty() || linea.startsWith("#") || conError.contains(i + 1)) continue;
            Pedido p = validacion.pedidos().get(indice++);
            UUID clave = UUID.nameUUIDFromBytes((id + "|" + (i + 1) + "|" + linea)
                    .getBytes(java.nio.charset.StandardCharsets.UTF_8));
            var solicitud = new ApiModels.NuevoPedidoRequest(clave, p.getClienteId(),
                    new ApiModels.NodoPedidoRequest(p.getDestino().x(), p.getDestino().y()),
                    p.getCantidad(), p.getHorasPlazo(), p.getFechaRegistro(), id);
            if (ejecucion.diaria) {
                var efectiva = conRecepcionEfectiva(solicitud);
                if (!efectiva.fechaRegistro().equals(solicitud.fechaRegistro())) ajustados++;
                solicitud = efectiva;
            }
            validas.add(new Linea(i + 1, linea, solicitud));
        }
        int registrados = 0;
        int repetidos = 0;
        List<LocalDateTime> recepciones = new ArrayList<>();
        synchronized (ejecucion) {
            exigirActiva(ejecucion);
            List<ApiModels.NuevoPedidoRequest> nuevas = new ArrayList<>();
            for (Linea linea : validas) {
                if (ejecucion.pedidosManuales.contains("MAN-" + linea.solicitud().solicitudId())) {
                    repetidos++;
                    continue;
                }
                try {
                    ejecucion.simulador.validarPedidoEnVivo(PedidosManuales.validar(linea.solicitud()));
                    nuevas.add(linea.solicitud());
                } catch (ApiException e) {
                    errores.add(new ApiModels.LineaRechazadaVista(linea.numero(), linea.texto(),
                            "El plazo debe ser 4, 8, 12, 18 o 36 h y el cliente no debe llevar comas."));
                } catch (IllegalArgumentException e) {
                    errores.add(new ApiModels.LineaRechazadaVista(linea.numero(), linea.texto(),
                            e.getMessage()));
                }
            }
            synchronized (ejecucion.simulador) {
                for (Pedido guardado : pedidos.guardarVarios(nuevas)) {
                    ejecucion.simulador.registrarPedidoEnVivo(guardado);
                    ejecucion.pedidosManuales.add(guardado.getId());
                    recepciones.add(guardado.getFechaRegistro());
                    registrados++;
                }
            }
            if (registrados > 0) {
                registrarEvento(ejecucion, "PEDIDOS_CARGADOS", ahoraDe(ejecucion), null, null, null,
                        registrados + " pedido(s) cargados desde archivo"
                                + (nombre == null ? "" : " (" + nombre + ")") + ".");
            }
        }
        errores.sort(java.util.Comparator.comparingInt(ApiModels.LineaRechazadaVista::numero));
        recepciones.sort(null);
        return new ApiModels.CargaEnCorridaVista(id, DatosConCargas.aaaamm(mes),
                validacion.leidas(), registrados, ajustados, repetidos,
                errores.subList(0, Math.min(errores.size(), 50)), errores.size(),
                recepciones.isEmpty() ? null : recepciones.get(0),
                recepciones.isEmpty() ? null : recepciones.get(recepciones.size() - 1),
                pedidos.persistente());
    }

    /**
     * Bloqueos con el formato del curso ({@code ##d##h##m-##d##h##m:x1,y1,...}) sumados a una
     * corrida activa. Entran al mapa en el siguiente corte y desde ahí el plan los respeta. Se
     * descartan los que ya terminaron: no tienen efecto sobre lo que falta por recorrer.
     */
    ApiModels.BloqueosCargadosVista registrarBloqueos(UUID id, String nombre, String texto) {
        Ejecucion ejecucion = obtener(id);
        exigirActiva(ejecucion);
        String normalizado = normalizar(texto);
        YearMonth mes = mesDelArchivo(nombre, "(\\d{4})(\\d{2})|(\\d{2})(\\d{2})", ejecucion);
        List<com.paqrap.modelo.Bloqueo> aceptados = new ArrayList<>();
        List<ApiModels.LineaRechazadaVista> errores = new ArrayList<>();
        String[] lineas = normalizado.split("\n", -1);
        LocalDateTime vigenteDesde = ahoraDe(ejecucion);
        for (int i = 0; i < lineas.length; i++) {
            String linea = lineas[i].trim();
            if (linea.isEmpty() || linea.startsWith("#")) continue;
            try {
                var bloqueo = com.paqrap.datos.LectorBloqueos.parsear(linea, mes);
                if (bloqueo.nodos().stream().anyMatch(n ->
                        !com.paqrap.modelo.Ciudad.contiene(n.x(), n.y()))) {
                    throw new IllegalArgumentException("Hay nodos fuera de la ciudad (0.." + com.paqrap.modelo.Ciudad.anchoKm()
                            + ", 0.." + com.paqrap.modelo.Ciudad.altoKm() + ").");
                }
                if (!bloqueo.fin().isAfter(vigenteDesde)) {
                    throw new IllegalArgumentException("El bloqueo ya terminó (" + bloqueo.fin() + ").");
                }
                aceptados.add(bloqueo);
            } catch (RuntimeException e) {
                errores.add(new ApiModels.LineaRechazadaVista(i + 1, linea, e.getMessage()));
            }
        }
        if (aceptados.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SIN_BLOQUEOS_VALIDOS",
                    errores.isEmpty() ? "El archivo no contiene bloqueos."
                            : "Ningún bloqueo es válido: " + errores.get(0).motivo());
        }
        synchronized (ejecucion) {
            exigirActiva(ejecucion);
            for (var bloqueo : aceptados) {
                ejecucion.simulador.registrarBloqueoEnVivo(bloqueo);
                ejecucion.bloqueos.add(Vistas.bloqueo(bloqueo));
                registrarEvento(ejecucion, "BLOQUEO_REGISTRADO", vigenteDesde, null, null, null,
                        "Bloqueo de " + bloqueo.inicio() + " a " + bloqueo.fin() + " ("
                                + bloqueo.nodos().size() + " nodos); se aplica en el siguiente corte.");
            }
        }
        return new ApiModels.BloqueosCargadosVista(
                aceptados.stream().map(Vistas::bloqueo).toList(), errores);
    }

    List<ApiModels.BloqueoVista> bloqueos(UUID id) {
        Ejecucion ejecucion = obtener(id);
        synchronized (ejecucion) { return List.copyOf(ejecucion.bloqueos); }
    }

    /**
     * Regla de la operación día a día: sin fecha se registra «ahora» y una fecha pasada también
     * pasa a «ahora». Una futura queda en cola hasta que el reloj la alcance. «Ahora» se toma al
     * minuto, que es la precisión del formato del curso.
     */
    private ApiModels.NuevoPedidoRequest conRecepcionEfectiva(ApiModels.NuevoPedidoRequest s) {
        LocalDateTime ahora = ahora().truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime pedida = s.fechaRegistro() == null ? null
                : s.fechaRegistro().truncatedTo(ChronoUnit.MINUTES);
        LocalDateTime efectiva = pedida == null || pedida.isBefore(ahora) ? ahora : pedida;
        return new ApiModels.NuevoPedidoRequest(s.solicitudId(), s.cliente(), s.destino(),
                s.cantidad(), s.horasPlazo(), efectiva, s.ejecucionId());
    }

    /** Reloj de la corrida publicado: lo que ya se ve en pantalla. */
    private LocalDateTime ahoraDe(Ejecucion ejecucion) {
        return ejecucion.diaria ? ahora().truncatedTo(ChronoUnit.SECONDS) : ejecucion.ventanaHasta;
    }

    private YearMonth mesDelArchivo(String nombre, String patron, Ejecucion ejecucion) {
        if (nombre != null) {
            var hallado = java.util.regex.Pattern.compile(patron).matcher(nombre);
            if (hallado.find()) {
                try {
                    return hallado.group(1) != null
                            ? YearMonth.of(Integer.parseInt(hallado.group(1)), Integer.parseInt(hallado.group(2)))
                            : YearMonth.of(2000 + Integer.parseInt(hallado.group(3)), Integer.parseInt(hallado.group(4)));
                } catch (RuntimeException e) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "PERIODO_INVALIDO",
                            "El nombre del archivo trae un mes inválido.");
                }
            }
        }
        return YearMonth.from(ahoraDe(ejecucion));
    }

    private static String normalizar(String texto) {
        if (texto == null || texto.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "ARCHIVO_VACIO", "El archivo está vacío.");
        }
        if (texto.length() > CargasDePedidos.MAX_CARACTERES) {
            throw new ApiException(HttpStatus.PAYLOAD_TOO_LARGE, "ARCHIVO_DEMASIADO_GRANDE",
                    "El archivo supera los 4 MB permitidos.");
        }
        return texto.replace("\uFEFF", "").replace("\r\n", "\n").replace('\r', '\n');
    }

    private static void exigirActiva(Ejecucion ejecucion) {
        Estado estado = ejecucion.vista.estado();
        if ((estado != Estado.EN_CURSO && estado != Estado.PAUSADA) || ejecucion.simulador == null) {
            throw new ApiException(HttpStatus.CONFLICT, "EJECUCION_NO_ACTIVA",
                    "La corrida no está activa.");
        }
    }

    private static ApiException operacionSinPausa() {
        return new ApiException(HttpStatus.CONFLICT, "OPERACION_SIN_PAUSA",
                "La operación día a día corre a tiempo real y no se pausa.");
    }

    RendimientoVista rendimiento(UUID id) {
        Ejecucion ejecucion = obtener(id);
        synchronized (ejecucion) {
            var visibles = ejecucion.mediciones.stream().filter(m ->
                    !m.instante().isAfter(ejecucion.vista.reloj())).toList();
            return RendimientoVista.de(id, ejecucion.inicioRealMs, ejecucion.finRealMs, visibles);
        }
    }

    private void correr(Ejecucion ejecucion, CrearEjecucionRequest request, int dias,
                        DatosFuente.DatosEntrada entrada) {
        try {
            if (ejecucion.vista.estado() == Estado.CANCELADA) return;
            MapaBloqueos mapa = new MapaBloqueos(entrada.bloqueos());
            EnrutadorBloqueos ruteo = new EnrutadorBloqueos(mapa);
            Evaluador evaluador = new Evaluador(ruteo);
            Planificador planificador = request.algoritmo() == Algoritmo.GRASP
                    ? new Grasp(evaluador) : new BusquedaTabu(evaluador);
            Parametros parametros = Parametros.constructor(8, 0.30,
                            request.semilla() == null ? 20260901L : request.semilla())
                    .penalidadEspera(80.0)
                    .iteracionesTabu(120)
                    .tenenciaTabu(8)
                    .tamanoMuestraVecindario(40)
                    .iteracionesSinMejora(25)
                    .construir();

            List<Vehiculo> flota = ejecucion.flota;
            List<Almacen> almacenesBase = datos.almacenes();
            Map<String, Almacen> origenes = new LinkedHashMap<>();
            Map<String, String> retornosActivos = new HashMap<>();
            for (Vehiculo v : flota) almacenesBase.stream()
                    .filter(a -> a.getUbicacion().equals(v.getUbicacion())).findFirst()
                    .ifPresent(a -> origenes.put(v.getId(), a));
            Map<String, Double> kmRecorridos = new HashMap<>();
            Map<String, ApiModels.Coordenada> ultimaPosicion = new HashMap<>();
            for (Vehiculo v : flota) ultimaPosicion.put(v.getId(), Vistas.coordenada(v.getUbicacion()));
            ejecucion.inicioRealMs = reloj.ahoraMs();
            registrarFotograma(ejecucion, request.inicio(),
                    flota.stream().map(Vistas::vehiculo).toList(), ejecucion.inventario);
            // En la operación día a día se replanifica en cada salto de Sa = Sc = 20 s: un pedido
            // o un bloqueo registrado entra al plan del corte siguiente, no media hora después.
            // En las simulaciones se conserva la cadencia por eventos (latido 30 min, mínimo 15).
            Duration latido = ejecucion.diaria ? ejecucion.ritmo.saltoDelConsumo() : Duration.ofMinutes(30);
            Duration minimo = ejecucion.diaria ? latido : Duration.ofMinutes(15);
            // La 5D y el colapso se detienen en el primer pedido vencido; la operación diaria sigue.
            boolean detenerAlColapsar = request.escenario() == Escenario.COLAPSO
                    || request.escenario() == Escenario.PERIODO_5_DIAS;
            Simulador simulador = new Simulador(planificador, ruteo,
                    almacenesBase, parametros, latido, detenerAlColapsar)
                    .conColapsoForzadoEn(colapsoForzadoEn(request))
                    .conMantenimiento(entrada.mantenimiento())
                    .conEventosDeBloqueo(mapa)
                    .conIntervaloMinimo(minimo)
                    .observadoPor(new Observador() {
                    @Override
                    public void alIniciarPlanificacion(LocalDateTime reloj) {
                        verificarCancelacion(ejecucion);
                    }

                    @Override
                    public void alPlanificar(LocalDateTime reloj, EstadoOperacion estado,
                                            Solucion plan, MedicionDePlanificacion medicion,
                                            AvanceDeLaOperacion avance) {
                        verificarCancelacion(ejecucion);
                        synchronized (ejecucion) { ejecucion.mediciones.add(medicion); }
                        Ventana ventana = ejecucion.ventanaEnCurso;
                        ventana.relojPlan = reloj;
                        ventana.rutas = Vistas.rutas(plan, reloj, evaluador);
                        ventana.avance = Vistas.avance(avance, medicion);
                        ventana.noAsignados = Vistas.pedidos(plan.getPedidosNoAsignados(),
                                "NO_ASIGNADO", "SIN_RUTA_FACTIBLE");
                        ventana.trayectosIteracion = List.of();
                        ventana.huboPlan = true;
                        detectarReplanificaciones(ejecucion, reloj, estado, plan);
                    }

                    @Override
                    public void alEjecutar(LocalDateTime desde, LocalDateTime hasta,
                                           List<Trayecto> trayectos) {
                        Ventana ventana = ejecucion.ventanaEnCurso;
                        ventana.relojMovimiento = desde;
                        ventana.trayectosIteracion = trayectos.stream().map(Vistas::trayecto).toList();
                        for (TrayectoVista trayecto : ventana.trayectosIteracion) {
                            ventana.trayectos.computeIfAbsent(trayecto.vehiculoId(),
                                    clave -> new ArrayList<>()).addAll(trayecto.pasos());
                            // Distancia entre hitos consecutivos; la carga en almacén inicia otro viaje.
                            var previa = ultimaPosicion.get(trayecto.vehiculoId());
                            LocalDateTime instantePrevio = desde;
                            double velocidad = flota.stream().filter(v -> v.getId().equals(trayecto.vehiculoId()))
                                    .findFirst().orElseThrow().getVelocidadKmH();
                            double km = kmRecorridos.getOrDefault(trayecto.vehiculoId(), 0.0);
                            for (var paso : trayecto.pasos()) {
                                if (previa != null && !previa.equals(paso.ubicacion())) {
                                    double recorridos = ruteo.calcularKm(
                                            new com.paqrap.modelo.Ubicacion(previa.x(), previa.y()),
                                            new com.paqrap.modelo.Ubicacion(paso.ubicacion().x(), paso.ubicacion().y()),
                                            instantePrevio, velocidad);
                                    if (Double.isFinite(recorridos)) km += recorridos;
                                }
                                if (paso.hito().equals("CARGA")) km = 0.0;
                                previa = paso.ubicacion();
                                instantePrevio = paso.instante();
                            }
                            kmRecorridos.put(trayecto.vehiculoId(), km);
                            if (previa != null) ultimaPosicion.put(trayecto.vehiculoId(), previa);
                        }
                    }

                    @Override
                    public void alRetornos(Map<String, String> destinos) {
                        retornosActivos.clear();
                        retornosActivos.putAll(destinos);
                    }

                    @Override
                    public void alAvanzar(LocalDateTime reloj, List<Vehiculo> vehiculos) {
                        Ventana ventana = ejecucion.ventanaEnCurso;
                        if (ventana.desde == null) ventana.desde = ejecucion.ventanaHasta;
                        for (TrayectoVista trayecto : ventana.trayectosIteracion) {
                            for (var paso : trayecto.pasos()) {
                                if ((!paso.hito().equals("CARGA") && !paso.hito().equals("ALMACEN")
                                        && !paso.hito().equals("FIN_RETORNO"))
                                        || paso.instante().isAfter(reloj)) continue;
                                almacenesBase.stream().filter(a ->
                                        Vistas.coordenada(a.getUbicacion()).equals(paso.ubicacion()))
                                        .findFirst().ifPresent(a -> origenes.put(trayecto.vehiculoId(), a));
                            }
                        }
                        List<VehiculoVista> posiciones = vehiculos.stream().map(v -> {
                            String retornoId = retornosActivos.get(v.getId());
                            var origen = retornoId == null ? origenes.get(v.getId())
                                    : almacenesBase.stream().filter(a -> a.getId().equals(retornoId))
                                            .findFirst().orElse(null);
                            Double minutos = null;
                            Double kmOrigen = null;
                            if (origen != null && v.getEstado() != EstadoVehiculo.AVERIADO
                                    && v.getEstado() != EstadoVehiculo.EN_MANTENIMIENTO) {
                                double km = ruteo.calcularKm(v.getUbicacion(), origen.getUbicacion(), reloj, v);
                                if (Double.isFinite(km)) kmOrigen = km;
                                if (Double.isFinite(km)) minutos = (double) Duration.between(reloj,
                                        v.avanzar(reloj, km / v.getVelocidadKmH())).toMillis() / 60000;
                            }
                            var base = Vistas.vehiculo(v);
                            return new VehiculoVista(base.id(), base.tipo(), base.ubicacion(), base.estado(),
                                    base.capacidad(), base.cargaAbordo(), origen == null ? null : origen.getId(), minutos,
                                    kmOrigen, kmRecorridos.get(v.getId()), retornoId, retornoId != null, base.disponibleDesde());
                        }).toList();
                        if (ventana.relojPlan != null) {
                            ventana.planes.add(new PlanVista(-1, ventana.relojPlan, ventana.rutas,
                                    reloj, ventana.trayectosIteracion, ventana.noAsignados));
                            ventana.relojPlan = null;
                        } else if (!ventana.huboPlan) {
                            // Guardar el retorno aunque ya no haya pedidos y no se invoque el algoritmo.
                            // Es movimiento operativo, no otra medición de Ta ni otro plan de entregas.
                            if (ventana.trayectosIteracion.stream().flatMap(t -> t.pasos().stream())
                                    // La llegada puede caer en un corte posterior al de la salida
                                    // (cortes de 20 s en la operación): también se publica sola.
                                    .anyMatch(p -> p.hito().equals("INICIO_RETORNO") || p.hito().equals("FIN_RETORNO"))) {
                                ventana.planes.add(new PlanVista(-1, ventana.relojMovimiento, List.of(),
                                        reloj, ventana.trayectosIteracion, List.of(), true));
                            }
                            // Sin pedidos en cola no hubo plan: nada queda vigente.
                            ventana.rutas = List.of();
                            ventana.noAsignados = List.of();
                        }
                        ventana.huboPlan = false;
                        ventana.fotogramas.add(new FotogramaVista(-1, reloj, posiciones, null));
                        ventana.hasta = reloj;
                        ventana.vehiculos = posiciones;
                    }

                    @Override
                    public void alActualizarInventario(LocalDateTime reloj, List<Almacen> almacenes) {
                        Ventana ventana = ejecucion.ventanaEnCurso;
                        ventana.inventario = new InventarioVista(reloj,
                                almacenes.stream().map(Vistas::stock).toList());
                        int ultimo = ventana.fotogramas.size() - 1;
                        if (ultimo >= 0 && ventana.fotogramas.get(ultimo).reloj().equals(reloj)) {
                            FotogramaVista fotograma = ventana.fotogramas.get(ultimo);
                            ventana.fotogramas.set(ultimo, new FotogramaVista(-1, reloj,
                                    fotograma.vehiculos(), ventana.inventario));
                        }
                        long limites = limitesHasta(ejecucion, reloj);
                        if (limites <= ejecucion.limitesPublicados) return;
                        publicarVentana(ejecucion, limites);
                        try {
                            if (request.pausaMs() != null && request.pausaMs() > 0) {
                                Thread.sleep(request.pausaMs());
                            }
                            ejecucion.marcapasos.esperarTurno();
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                            throw new CancellationException("Ejecución interrumpida");
                        }
                        verificarCancelacion(ejecucion);
                    }
                    });

            simulador.habilitarPedidosEnVivo(request.inicio(), request.inicio().plusDays(dias));
            if (ejecucion.diaria) simulador.admitiendoRecepcionAtrasada();
            ejecucion.simulador = simulador;
            actualizar(ejecucion, conRitmo(cambiarEstado(ejecucion.vista, Estado.EN_CURSO,
                    null, null), ritmoVista(ejecucion)), "INICIADA");
            if (ejecucion.diaria) {
                // El reloj de la operación es el de pared: se espera a que llegue su inicio.
                long inicioMs = request.inicio().atZone(zona).toInstant().toEpochMilli();
                for (long falta = inicioMs - reloj.ahoraMs(); falta > 0; falta = inicioMs - reloj.ahoraMs()) {
                    reloj.dormir(Math.min(falta, 200));
                    verificarCancelacion(ejecucion);
                }
                ejecucion.inicioRealMs = reloj.ahoraMs();
            }

            // La corrida arranca limpia: solo atiende pedidos registrados desde su inicio, como
            // una operación que empieza en ese momento. Los anteriores del mes no son un atraso
            // heredado; incluirlos saturaba el primer plan con pedidos ya vencidos.
            List<com.paqrap.modelo.Pedido> ventasDesdeElInicio = entrada.ventas().stream()
                    .filter(pedido -> !pedido.getFechaRegistro().isBefore(request.inicio()))
                    .toList();
            ResumenSimulacion resumen = simulador.correr(request.inicio(),
                    Duration.ofDays(dias), ventasDesdeElInicio, flota);
            if (simulador.pedidoDelColapsoForzado() != null) {
                org.slf4j.LoggerFactory.getLogger(EjecucionesService.class).warn(
                        "Corrida {}: colapso forzado (PAQRAP_COLAPSO_FORZADO) con el pedido {}, que vence {}.",
                        ejecucion.vista.id(), simulador.pedidoDelColapsoForzado(),
                        colapsoForzadoEn(request));
            }
            if (ejecucion.vista.estado() == Estado.CANCELADA) return;
            // Lo que quedó sin publicar: el colapso corta antes del siguiente límite, que cuenta
            // como cruzado para que ese tramo también se vea.
            LocalDateTime pendienteHasta = ejecucion.ventanaEnCurso.hasta;
            if (pendienteHasta != null) {
                long sc = ejecucion.ritmo.saltoDelConsumo().toMillis();
                long simulado = Duration.between(ejecucion.inicio, pendienteHasta).toMillis();
                long alcanzados = Math.min(ejecucion.ritmo.ventanas(ejecucion.horizonte),
                        (simulado + sc - 1) / sc);
                publicarVentana(ejecucion, Math.max(ejecucion.limitesPublicados + 1, alcanzados));
            }
            synchronized (ejecucion) {
                for (int i = 0; i < ejecucion.averias.size(); i++) {
                    AveriaVista averia = ejecucion.averias.get(i);
                    boolean aplicada = resumen.averiasOcurridas().stream().anyMatch(a ->
                            a.unidadId().equals(averia.unidadId())
                                    && a.instante().equals(averia.instante()));
                    ejecucion.averias.set(i, new AveriaVista(averia.unidadId(), averia.tipo(),
                            averia.instante(), aplicada ? "APLICADA" : "NO_APLICADA",
                            averia.pedidosAfectados()));
                }
            }
            ColapsoVista colapso = resumen.huboColapso() ? colapso(ejecucion, resumen) : null;
            if (colapso != null) {
                registrarEvento(ejecucion, "COLAPSO", colapso.instante(), null,
                        colapso.pedido() == null ? null : colapso.pedido().id(), null,
                        "Primer pedido vencido sin entregar: la operación colapsó.");
            }
            // La última ventana también se reproduce entera antes de declarar el fin.
            ejecucion.marcapasos.esperarCierre();
            if (ejecucion.vista.estado() == Estado.CANCELADA) return;
            EjecucionVista anterior = ejecucion.vista;
            Estado finalEstado = resumen.huboColapso() ? Estado.COLAPSADA : Estado.TERMINADA;
            List<VehiculoVista> posicionesFinales;
            synchronized (ejecucion) {
                FotogramaVista ultimo = ejecucion.fotogramas.peekLast();
                posicionesFinales = ultimo == null ? anterior.vehiculos() : ultimo.vehiculos();
            }
            ejecucion.finRealMs = reloj.ahoraMs();
            int productosEntregados = resumen.entregas().stream()
                    .mapToInt(e -> e.pedido().getCantidad()).sum();
            int productosVencidos = resumen.vencidos().stream().mapToInt(Pedido::getCantidad).sum();
            var finalAvance = new AvanceVista(resumen.pedidosEntregados(), productosEntregados,
                    resumen.vencidos().size(), productosVencidos,
                    posicionesFinales.stream().mapToInt(VehiculoVista::cargaAbordo).sum(),
                    resumen.pedidosPendientes(), resumen.medicionesDePlanificacion().isEmpty()
                        ? 0 : resumen.medicionesDePlanificacion().get(
                            resumen.medicionesDePlanificacion().size() - 1).milisegundos());
            EjecucionVista finalVista = new EjecucionVista(anterior.id(), finalEstado,
                    anterior.escenario(), anterior.algoritmo(), anterior.inicio(), resumen.fin(),
                    LocalDateTime.now(), finalAvance, posicionesFinales,
                    anterior.rutas(), anterior.noAsignados(), Vistas.resumen(resumen), null, null,
                    false, ritmoVista(ejecucion), anterior.trayectos(), colapso);
            actualizar(ejecucion, finalVista, resumen.huboColapso() ? "COLAPSO" : "TERMINADA");
        } catch (CancellationException e) {
            if (ejecucion.finRealMs == null) ejecucion.finRealMs = reloj.ahoraMs();
            actualizar(ejecucion, cambiarEstado(ejecucion.vista, Estado.CANCELADA, null, null),
                    "CANCELADA");
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            if (ejecucion.finRealMs == null) ejecucion.finRealMs = reloj.ahoraMs();
            actualizar(ejecucion, cambiarEstado(ejecucion.vista, Estado.CANCELADA, null, null),
                    "CANCELADA");
        } catch (RuntimeException e) {
            ejecucion.finRealMs = reloj.ahoraMs();
            actualizar(ejecucion, cambiarEstado(ejecucion.vista, Estado.FALLIDA,
                    "ERROR_DE_EJECUCION", "La simulación no pudo completarse."), "FALLIDA");
        }
    }

    /** Límites de la grilla de Sc alcanzados al llegar el reloj a {@code reloj}. */
    private static long limitesHasta(Ejecucion ejecucion, LocalDateTime reloj) {
        long total = ejecucion.ritmo.ventanas(ejecucion.horizonte);
        if (!reloj.isBefore(ejecucion.inicio.plus(ejecucion.horizonte))) return total;
        long sc = ejecucion.ritmo.saltoDelConsumo().toMillis();
        return Math.min(total, Duration.between(ejecucion.inicio, reloj).toMillis() / sc);
    }

    /**
     * Saca a la luz lo calculado hasta alcanzar el límite {@code limites}: fotogramas, planes con
     * sus recorridos y el estado. Se verá durante tantos saltos como límites haya cruzado.
     */
    private void publicarVentana(Ejecucion ejecucion, long limites) {
        Ventana ventana = ejecucion.ventanaEnCurso;
        ejecucion.ventanaEnCurso = new Ventana();
        if (ventana.hasta == null || ventana.vehiculos == null) return;
        EjecucionVista siguiente;
        synchronized (ejecucion) {
            // Pausar durante el cálculo también debe detener la siguiente publicación.
            // wait libera el monitor para que reanudar/cancelar puedan entrar.
            while (ejecucion.marcapasos.pausada() && ejecucion.vista.estado() != Estado.CANCELADA) {
                try { ejecucion.wait(100); }
                catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new CancellationException("Ejecución interrumpida en pausa");
                }
            }
            if (ejecucion.vista.estado() == Estado.CANCELADA) return;
            ejecucion.marcapasos.publicar((int) Math.max(1, limites - ejecucion.limitesPublicados));
            ejecucion.limitesPublicados = limites;
            ejecucion.ventanaDesde = ventana.desde;
            ejecucion.ventanaHasta = ventana.hasta;
            for (FotogramaVista fotograma : ventana.fotogramas) {
                registrarFotograma(ejecucion, fotograma.reloj(), fotograma.vehiculos(),
                        fotograma.inventario());
            }
            for (PlanVista plan : ventana.planes) {
                ejecucion.planes.addLast(new PlanVista(ejecucion.siguientePlan++, plan.reloj(),
                        plan.rutas(), plan.hasta(), plan.trayectos(), plan.noAsignados(), plan.soloRetorno()));
                if (ejecucion.planes.size() > MAX_PLANES) ejecucion.planes.removeFirst();
            }
            if (ventana.inventario != null) ejecucion.inventario = ventana.inventario;
            for (int i = 0; i < ejecucion.averias.size(); i++) {
                AveriaVista averia = ejecucion.averias.get(i);
                if (ventana.vehiculos.stream().anyMatch(v -> v.id().equals(averia.unidadId())
                        && v.estado().equals(EstadoVehiculo.AVERIADO.name()))) {
                    ejecucion.averias.set(i, new AveriaVista(averia.unidadId(), averia.tipo(),
                            averia.instante(), "APLICADA", averia.pedidosAfectados()));
                }
            }
            EjecucionVista anterior = ejecucion.vista;
            List<TrayectoVista> trayectos = ventana.trayectos.entrySet().stream()
                    .map(e -> new TrayectoVista(e.getKey(), List.copyOf(e.getValue()))).toList();
            siguiente = new EjecucionVista(anterior.id(),
                    ejecucion.marcapasos.pausada() ? Estado.PAUSADA : Estado.EN_CURSO,
                    anterior.escenario(), anterior.algoritmo(), anterior.inicio(), ventana.hasta,
                    LocalDateTime.now(), ventana.avance != null ? ventana.avance : anterior.avance(),
                    ventana.vehiculos, ventana.rutas == null ? anterior.rutas() : ventana.rutas,
                    ventana.noAsignados == null ? anterior.noAsignados() : ventana.noAsignados,
                    null, null, null, false, ritmoVista(ejecucion), trayectos, null);
        }
        actualizar(ejecucion, siguiente, siguiente.rutas().isEmpty()
                && !siguiente.noAsignados().isEmpty() ? "PLAN_SIN_ASIGNACIONES" : "PROGRESO");
    }

    /**
     * Compara el plan nuevo con el anterior: los pedidos que tenía una unidad que ahora está
     * averiada se reasignaron a otra o volvieron a quedar por planificar.
     */
    private void detectarReplanificaciones(Ejecucion ejecucion, LocalDateTime reloj,
                                           EstadoOperacion estado, Solucion plan) {
        Set<String> averiadas = new HashSet<>();
        for (Vehiculo unidad : estado.getVehiculos()) {
            if (unidad.getEstado() == EstadoVehiculo.AVERIADO) averiadas.add(unidad.getId());
        }
        for (String unidad : averiadas) {
            if (ejecucion.averiadasConocidas.add(unidad)) {
                registrarEvento(ejecucion, "AVERIA_APLICADA", reloj, unidad, null, null,
                        "La unidad sale de servicio; sus pedidos se replanifican.");
            }
        }
        ejecucion.averiadasConocidas.retainAll(averiadas);

        Map<String, String> asignacion = new LinkedHashMap<>();
        for (Ruta ruta : plan.getRutas()) {
            for (Pedido pedido : ruta.getPedidos()) {
                asignacion.put(pedido.getId(), ruta.getVehiculo().getId());
            }
        }
        Set<String> enCola = new HashSet<>();
        for (Pedido pedido : estado.getPedidos()) enCola.add(pedido.getId());

        Map<String, Integer> afectadosPorUnidad = new LinkedHashMap<>();
        for (Map.Entry<String, String> previa : ejecucion.asignacionAnterior.entrySet()) {
            String pedidoId = previa.getKey();
            String unidad = previa.getValue();
            if (!averiadas.contains(unidad) || !enCola.contains(pedidoId)
                    || !ejecucion.replanificados.add(pedidoId + "|" + unidad)) {
                continue;
            }
            String nueva = asignacion.get(pedidoId);
            registrarEvento(ejecucion, "REPLANIFICACION", reloj, unidad, pedidoId, nueva,
                    nueva == null
                            ? "Avería de " + unidad + ": el pedido vuelve a por planificar."
                            : "Avería de " + unidad + ": el pedido pasa a " + nueva + ".");
            ejecucion.replanificaciones++;
            afectadosPorUnidad.merge(unidad, 1, Integer::sum);
        }
        ejecucion.asignacionAnterior = asignacion;
        if (afectadosPorUnidad.isEmpty()) return;
        synchronized (ejecucion) {
            for (int i = 0; i < ejecucion.averias.size(); i++) {
                AveriaVista averia = ejecucion.averias.get(i);
                Integer extra = afectadosPorUnidad.get(averia.unidadId());
                if (extra != null) {
                    ejecucion.averias.set(i, new AveriaVista(averia.unidadId(), averia.tipo(),
                            averia.instante(), averia.estado(), averia.pedidosAfectados() + extra));
                }
            }
        }
    }

    /**
     * Fuerza el colapso de toda 5D el tercer día a las 12:00. Se activa en el servidor con
     * {@code PAQRAP_COLAPSO_FORZADO=true}; la pantalla no lo ofrece.
     */
    @Value("${paqrap.simulacion.colapso-forzado:false}")
    boolean colapsoForzadoEnCincoDias;

    /** Tercer día de la 5D a las 12:00, si el servidor o la solicitud piden forzar el colapso. */
    LocalDateTime colapsoForzadoEn(CrearEjecucionRequest request) {
        if (request.escenario() != Escenario.PERIODO_5_DIAS) return null;
        if (!colapsoForzadoEnCincoDias && !Boolean.TRUE.equals(request.colapsoForzado())) return null;
        return request.inicio().toLocalDate().plusDays(2).atTime(12, 0);
    }

    private ColapsoVista colapso(Ejecucion ejecucion, ResumenSimulacion resumen) {
        Pedido pedido = resumen.pedidoQueColapso();
        PedidoVista vista = pedido == null ? null
                : Vistas.pedido(pedido, "VENCIDO", "Plazo vencido sin entrega");
        List<VehiculoVista> vehiculos = ejecucion.vista.vehiculos();
        int averiados = (int) vehiculos.stream()
                .filter(v -> v.estado().equals(EstadoVehiculo.AVERIADO.name())).count();
        int disponibles = (int) vehiculos.stream()
                .filter(v -> v.estado().equals(EstadoVehiculo.DISPONIBLE.name())).count();
        AvanceVista avance = ejecucion.vista.avance();
        return new ColapsoVista(resumen.instanteDelColapso(), vista, (int) ejecucion.limitesPublicados,
                reloj.ahoraMs() - ejecucion.inicioRealMs,
                avance == null ? resumen.pedidosOriginalesCompletos() : avance.pedidosEntregados(),
                resumen.vencidos().size(), resumen.pedidosPendientes(), disponibles, averiados,
                ejecucion.replanificaciones);
    }

    private static void verificarCancelacion(Ejecucion ejecucion) {
        if (Thread.currentThread().isInterrupted()
                || ejecucion.vista.estado() == Estado.CANCELADA) {
            throw new CancellationException("Ejecución cancelada");
        }
    }

    private void actualizar(Ejecucion ejecucion, EjecucionVista vista, String tipo) {
        synchronized (ejecucion) {
            if (ejecucion.vista.estado() == Estado.CANCELADA && vista.estado() != Estado.CANCELADA)
                return;
            ejecucion.vista = vista;
        }
        eventos.publicar(new EventoVista(tipo, vista));
    }

    private static void registrarEvento(Ejecucion ejecucion, String tipo, LocalDateTime reloj,
                                        String vehiculoId, String pedidoId, String vehiculoNuevo,
                                        String detalle) {
        synchronized (ejecucion) {
            ejecucion.eventos.addLast(new EventoOperacionVista(ejecucion.siguienteEvento++, tipo,
                    reloj, vehiculoId, pedidoId, vehiculoNuevo, detalle));
            if (ejecucion.eventos.size() > MAX_EVENTOS) ejecucion.eventos.removeFirst();
        }
    }

    private static void registrarFotograma(Ejecucion ejecucion, LocalDateTime reloj,
                                           List<VehiculoVista> posiciones,
                                           InventarioVista inventario) {
        synchronized (ejecucion) {
            if (ejecucion.vista.estado() == Estado.CANCELADA) return;
            ejecucion.fotogramas.addLast(new FotogramaVista(
                    ejecucion.siguienteIndice++, reloj, posiciones, inventario));
            if (ejecucion.fotogramas.size() > MAX_FOTOGRAMAS) {
                ejecucion.fotogramas.removeFirst();
            }
        }
    }

    private RitmoVista ritmoVista(Ejecucion ejecucion) {
        RitmoEscenario ritmo = ejecucion.ritmo;
        Duration sc = ritmo.saltoDelConsumo();
        long publicado = ejecucion.marcapasos.publicadoMs();
        long duracion = ejecucion.marcapasos.duracionMs();
        long simulado = Duration.between(ejecucion.ventanaDesde, ejecucion.ventanaHasta).toMillis();
        // K de la ventana visible: lo simulado entre sus cortes repartido en su duración real.
        double k = simulado > 0 ? (double) simulado / duracion : (double) sc.toMillis() / ritmo.saMs();
        return new RitmoVista(ritmo.saMs(), sc.toMillis() / 60_000.0, k,
                ritmo.duracionObjetivoMin(), ritmo.velocidad(), (int) ejecucion.limitesPublicados,
                (int) ritmo.ventanas(ejecucion.horizonte), ejecucion.ventanaDesde,
                ejecucion.ventanaHasta, publicado < 0 ? reloj.ahoraMs() : publicado,
                ejecucion.marcapasos.transcurridoAlPausarMs(), reloj.ahoraMs(),
                ejecucion.marcapasos.rebasadas(),
                ritmo.duracionEstimada(ejecucion.horizonte).toMillis(), duracion,
                ejecucion.inicioRealMs, ejecucion.finRealMs);
    }

    private static EjecucionVista conRitmo(EjecucionVista a, RitmoVista ritmo) {
        return new EjecucionVista(a.id(), a.estado(), a.escenario(), a.algoritmo(), a.inicio(),
                a.reloj(), a.actualizado(), a.avance(), a.vehiculos(), a.rutas(),
                a.noAsignados(), a.resumen(), a.codigoError(), a.mensajeError(),
                a.calculandoRutas(), ritmo, a.trayectos(), a.colapso());
    }

    private static EjecucionVista cambiarEstado(EjecucionVista anterior, Estado estado,
                                                String codigo, String mensaje) {
        return new EjecucionVista(anterior.id(), estado, anterior.escenario(),
                anterior.algoritmo(), anterior.inicio(), anterior.reloj(), LocalDateTime.now(),
                anterior.avance(), anterior.vehiculos(), anterior.rutas(),
                anterior.noAsignados(), anterior.resumen(), codigo, mensaje, false,
                anterior.ritmo(), anterior.trayectos(), anterior.colapso());
    }

    /**
     * Coordenadas x e y más lejanas que ocupan hoy las unidades y los pedidos sin asignar de las
     * corridas que siguen vivas, incluida la operación día a día. Sirve para no reducir el mapa
     * dejando una unidad o un pedido fuera de él.
     */
    int[] coordenadasMaximasEnCurso() {
        int x = 0;
        int y = 0;
        for (Ejecucion ejecucion : ejecuciones.values()) {
            EjecucionVista vista = ejecucion.vista;
            if (vista == null || esFinal(vista.estado())) continue;
            if (vista.vehiculos() != null) {
                for (VehiculoVista unidad : vista.vehiculos()) {
                    if (unidad.ubicacion() == null) continue;
                    x = Math.max(x, unidad.ubicacion().x());
                    y = Math.max(y, unidad.ubicacion().y());
                }
            }
            if (vista.noAsignados() != null) {
                for (PedidoVista pedido : vista.noAsignados()) {
                    if (pedido.destino() == null) continue;
                    x = Math.max(x, pedido.destino().x());
                    y = Math.max(y, pedido.destino().y());
                }
            }
        }
        return new int[] {x, y};
    }

    private static boolean esFinal(Estado estado) {
        return estado == Estado.TERMINADA || estado == Estado.COLAPSADA
                || estado == Estado.FALLIDA || estado == Estado.CANCELADA;
    }

    private static void validarDesde(long desde) {
        if (desde < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "INDICE_INVALIDO",
                    "El índice inicial no puede ser negativo.");
        }
    }

    private static int dias(CrearEjecucionRequest request) {
        int esperado = switch (request.escenario()) {
            case OPERACION_DIARIA -> 1;
            case PERIODO_5_DIAS -> 5;
            case COLAPSO -> request.horizonteDias() == null ? 30 : request.horizonteDias();
        };
        if (esperado < 1 || esperado > 60 || request.escenario() != Escenario.COLAPSO
                && request.horizonteDias() != null && request.horizonteDias() != esperado) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "HORIZONTE_INVALIDO",
                    "El horizonte debe ser 1 día, 5 días o entre 1 y 60 para colapso.");
        }
        return esperado;
    }

    private void limpiarAntiguas() {
        LocalDateTime limite = LocalDateTime.now().minusHours(2);
        ejecuciones.entrySet().removeIf(entrada -> {
            EjecucionVista vista = entrada.getValue().vista;
            return esFinal(vista.estado()) && vista.actualizado().isBefore(limite);
        });
    }

    @PreDestroy
    void detener() { executor.shutdownNow(); }

    /**
     * Lo que se va juntando de una ventana mientras se calcula, iteración por iteración del
     * simulador; se publica de una vez al cruzar el límite de la grilla.
     */
    private static final class Ventana {
        LocalDateTime desde;
        LocalDateTime hasta;
        LocalDateTime relojPlan;
        LocalDateTime relojMovimiento;
        boolean huboPlan;
        List<RutaVista> rutas;
        List<PedidoVista> noAsignados;
        AvanceVista avance;
        List<TrayectoVista> trayectosIteracion = List.of();
        final Map<String, List<ApiModels.PasoVista>> trayectos = new LinkedHashMap<>();
        final List<PlanVista> planes = new ArrayList<>();
        final List<FotogramaVista> fotogramas = new ArrayList<>();
        List<VehiculoVista> vehiculos;
        InventarioVista inventario;
    }

    private static final class Ejecucion {
        final RitmoEscenario ritmo;
        final Marcapasos marcapasos;
        final Duration horizonte;
        final LocalDateTime inicio;
        /** La operación día a día: tiempo real, sin fin, sin pausa y sin datos del catálogo. */
        final boolean diaria;
        final List<ApiModels.BloqueoVista> bloqueos = new ArrayList<>();
        volatile EjecucionVista vista;
        volatile Future<?> tarea;
        volatile Simulador simulador;
        volatile InventarioVista inventario;
        volatile List<Vehiculo> flota = List.of();
        volatile Ventana ventanaEnCurso = new Ventana();
        final List<AveriaVista> averias = new ArrayList<>();
        final List<MedicionDePlanificacion> mediciones = new ArrayList<>();
        final ArrayDeque<FotogramaVista> fotogramas = new ArrayDeque<>();
        final ArrayDeque<PlanVista> planes = new ArrayDeque<>();
        final ArrayDeque<EventoOperacionVista> eventos = new ArrayDeque<>();
        final Set<String> averiadasConocidas = new HashSet<>();
        final Set<String> replanificados = new HashSet<>();
        final Set<String> pedidosManuales = new HashSet<>();
        Map<String, String> asignacionAnterior = Map.of();
        long siguienteIndice;
        long siguientePlan;
        long siguienteEvento;
        long inicioRealMs;
        Long finRealMs;
        long limitesPublicados;
        int replanificaciones;
        LocalDateTime ventanaDesde;
        LocalDateTime ventanaHasta;

        Ejecucion(RitmoEscenario ritmo, Marcapasos marcapasos, Duration horizonte,
                  LocalDateTime inicio, boolean diaria) {
            this.ritmo = ritmo;
            this.diaria = diaria;
            this.marcapasos = marcapasos;
            this.horizonte = horizonte;
            this.inicio = inicio;
            this.ventanaDesde = inicio;
            this.ventanaHasta = inicio;
        }
    }
}
