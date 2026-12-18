package com.paqrap.simulacion;

import com.paqrap.modelo.Almacen;
import com.paqrap.modelo.Ciudad;
import com.paqrap.modelo.EstadoVehiculo;
import com.paqrap.modelo.Pedido;
import com.paqrap.modelo.Averia;
import com.paqrap.modelo.PlanAverias;
import com.paqrap.modelo.PlanMantenimiento;
import com.paqrap.modelo.Ruta;
import com.paqrap.modelo.Solucion;
import com.paqrap.modelo.TipoVehiculo;
import com.paqrap.modelo.Turnos;
import com.paqrap.modelo.Ubicacion;
import com.paqrap.modelo.Vehiculo;
import com.paqrap.planificador.ruteo.CalculadorDistancia;
import com.paqrap.planificador.EstadoOperacion;
import com.paqrap.planificador.CargaEnAlmacen;
import com.paqrap.planificador.Evaluador;
import com.paqrap.planificador.Inventario;
import com.paqrap.planificador.ruteo.MapaBloqueos;
import com.paqrap.planificador.MetricasRuta;
import com.paqrap.planificador.Parametros;
import com.paqrap.planificador.Planificador;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.HashSet;
import java.util.Set;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Operación simulada con replanificación periódica.
 *
 * El caso pide resolver tres escenarios con el mismo planificador: el día a día, la simulación
 * de cinco días y la simulación hasta el colapso. Los tres son la misma mecánica con distinto
 * horizonte y distinta demanda, así que aquí vive una sola: el reloj avanza a saltos fijos y,
 * en cada salto, se vuelve a planificar con lo que se sabe en ese momento.
 *
 * <h2>El ritmo: Ta, Sa y K</h2>
 *
 * Por defecto la corrida va a fondo: se planifica, se ejecuta y se salta al evento siguiente sin
 * esperar nada. Sirve para medir, no para mirar.
 *
 * Con {@link #conRitmo(Ritmo)} la corrida pasa a ir al paso de un reloj de verdad, que es lo que
 * hace falta para dibujar el mapa: cada salto dura {@code Sa} de tiempo real y consume
 * exactamente {@code Sc = Sa × K} de tiempo de la operación, sin que ningún evento lo adelante
 * —si lo adelantara, K dejaría de cumplirse—. El tiempo de ejecución del planificador,
 * {@code Ta}, se mide siempre —con ritmo o sin él— y queda en el resumen junto al tamaño de cola
 * de cada corrida, porque Ta no es un número sino un rango que crece con la cola.
 *
 * Fijar el ritmo no cambia ni una decisión del planificador: solo decide cuánto tiempo de
 * operación se resuelve por vez y cuánto se espera entre una corrida y la siguiente.
 *
 * <h2>Cuándo se replanifica</h2>
 *
 * No en una grilla fija sino cuando pasa algo que puede cambiar la decisión:
 *
 * <ul>
 *   <li>llega un pedido nuevo, que es lo que permite reaccionar a un encargo urgente sin
 *       esperar al siguiente turno de reloj;</li>
 *   <li>empieza o termina un bloqueo, porque una calle que se cierra puede dejar sin camino a
 *       una ruta ya planificada;</li>
 *   <li>y, si no ocurre nada de lo anterior, un latido cada {@code intervaloMaximo}.</li>
 * </ul>
 *
 * Entre dos replanificaciones se respeta un {@code intervaloMinimo}: sin él, una ráfaga de
 * pedidos dispararía decenas de planificaciones seguidas sin que la operación avance un metro.
 *
 * <h2>Qué pedidos ve cada planificación</h2>
 *
 * Por defecto, los que ya llegaron y siguen sin entregarse. Un pedido que se registra dentro de
 * un salto espera al corte siguiente, de modo que la latencia de planificación es igual al salto.
 *
 * Con {@link #leyendoPorBloques()} entran además los que se registrarán durante el tramo que está
 * por ejecutarse. La latencia baja a cero y el planificador puede agrupar una entrega con otra
 * cercana en el mismo viaje, en vez de mandar una unidad ahora y otra un salto después. Verlos no
 * es poder entregarlos antes de tiempo: el borde inferior de la ventana lo impide y la unidad que
 * llega temprano espera.
 *
 * Las dos formas dependen del tamaño del salto y en direcciones opuestas —sin bloques un salto
 * grande hace esperar, con bloques regala futuro— así que convergen cuando el salto es chico. Con
 * los saltos del caso, de diez a veinte minutos, la diferencia es de uno a tres pedidos por
 * planificación.
 *
 * <h2>Qué se ejecuta en cada salto</h2>
 *
 * El plan no se ejecuta completo: solo hasta donde alcanza el reloj, y eso quiere decir
 * literalmente eso. Si al llegar el corte la unidad va a mitad de camino, se queda en la última
 * esquina que alcanzó y desde ahí se la vuelve a planificar.
 *
 * Una entrega solo cuenta cuando la unidad <b>llegó</b> antes del corte. Lo único que se arrastra
 * más allá es la hora de acondicionamiento de una entrega ya hecha: la unidad está dentro de las
 * instalaciones del cliente y de ahí no se la puede mover.
 *
 * Se conserva el siguiente cliente de una entrega que ya salió con carga para evitar cambios
 * de destino repetidos y unidades abandonadas entre cortes. Los demás pedidos se reoptimizan.
 * Averías, mantenimiento o pérdida de factibilidad liberan ese pedido para su reasignación.
 *
 * <h2>La carga a bordo</h2>
 *
 * Lo que la unidad cargó y todavía no entregó viaja con ella entre planificaciones. Sin eso, una
 * unidad interrumpida a mitad de viaje volvería al almacén a recoger un producto que ya tiene, y
 * el plan siguiente la mandaría a dar la vuelta entera.
 *
 * Como el producto P es uno solo y es fungible, la carga es una cantidad y no una lista de
 * pedidos: los paquetes que lleva sirven para cualquier cliente. Eso es justamente lo que el
 * caso describe al hablar de reasignar productos en camino hacia el cliente más crítico.
 *
 * <h2>Entregas parciales</h2>
 *
 * Un pedido que ninguna unidad pudo tomar entero se parte, y sus mitades compiten por separado
 * en la planificación siguiente. Es lo que permite que un pedido de diez productos lo atiendan
 * una moto y una bicicleta cuando los autos están ocupados.
 *
 * Se parte tarde y solo ante el fracaso, nunca por adelantado: cada parte es una visita más al
 * cliente y cada visita cuesta su hora de acondicionamiento, así que partir un pedido que sí
 * cabía entero es puro desperdicio. Que el planificador lo haya dejado sin asignar es
 * justamente la señal de que la capacidad es lo que estorba.
 *
 * <h2>Colapso</h2>
 *
 * El planificador nunca acepta una entrega fuera de plazo, así que un pedido que no alcanza a
 * ser atendido se queda esperando. Cuando su fecha límite pasa sin que se haya entregado, la
 * operación colapsó.
 */
public final class Simulador {
    /** Tiempo máximo sin replanificar, aunque no ocurra ningún evento. */
    public static final Duration INTERVALO_POR_DEFECTO = Duration.ofMinutes(30);

    /** Tiempo mínimo entre dos replanificaciones, para no rehacer el plan sin avanzar. */
    public static final Duration INTERVALO_MINIMO_POR_DEFECTO = Duration.ofMinutes(5);

    /**
     * Cuántos pedidos entran a cada planificación, empezando por los de plazo más apretado.
     *
     * Una cola de miles de pedidos no se replanifica entera cada media hora, ni en la operación
     * real ni aquí: se atiende lo más urgente y el resto espera al siguiente salto. El recorte
     * no falsea el colapso, porque los pedidos que están por vencer son justamente los primeros
     * de la cola y nunca quedan fuera.
     */

    private final Planificador planificador;
    private final Evaluador evaluador;
    private final CalculadorDistancia distancias;
    private final Parametros parametros;
    private final List<Almacen> almacenes;
    private Duration intervalo;
    private final boolean detenerAlColapsar;
    private LocalDateTime colapsoForzadoEn;
    private String pedidoForzadoId;
    private PlanMantenimiento mantenimiento = PlanMantenimiento.vacio();
    private PlanAverias averias = PlanAverias.vacio();
    private final List<Averia> averiasRegistradasEnVivo = new ArrayList<>();
    private final List<Pedido> pedidosRegistradosEnVivo = new ArrayList<>();
    private final List<com.paqrap.modelo.Bloqueo> bloqueosRegistradosEnVivo = new ArrayList<>();
    private final Set<String> pedidosEnVivoConocidos = new HashSet<>();
    /** Pedidos (por id original) que ya motivaron un intento de desvío. */
    private final Set<String> desvioIntentadoPor = new HashSet<>();
    private LocalDateTime recepcionDesde;
    private LocalDateTime recepcionHasta;
    private boolean admiteRecepcionAtrasada;
    private boolean permiteEntregasParciales = true;

    /** Hasta dónde ya se revisaron las averías; evita aplicar dos veces la misma. */
    private LocalDateTime ultimoCorteAplicado;
    private String pedidoEnSeguimiento;
    private Ritmo ritmo;
    private Observador observador = (reloj, estado, plan, medicion, avance) -> { };
    private MapaBloqueos bloqueos = MapaBloqueos.vacio();
    private Duration intervaloMinimo = INTERVALO_MINIMO_POR_DEFECTO;
    private boolean leePorBloques;

    public Simulador(
            Planificador planificador,
            CalculadorDistancia distancias,
            List<Almacen> almacenes,
            Parametros parametros
    ) {
        this(planificador, distancias, almacenes, parametros, INTERVALO_POR_DEFECTO, false);
    }

    public Simulador(
            Planificador planificador,
            CalculadorDistancia distancias,
            List<Almacen> almacenes,
            Parametros parametros,
            Duration intervalo,
            boolean detenerAlColapsar
    ) {
        this.planificador = Objects.requireNonNull(planificador);
        this.distancias = Objects.requireNonNull(distancias);
        this.evaluador = new Evaluador(distancias);
        this.almacenes = List.copyOf(almacenes);
        this.parametros = Objects.requireNonNull(parametros);
        this.intervalo = Objects.requireNonNull(intervalo);
        this.detenerAlColapsar = detenerAlColapsar;
    }

    /**
     * Fuerza el colapso en un instante, para ver cómo se presenta en una corrida que no colapsa
     * sola.
     *
     * Cuatro horas antes entra a la cola un pedido con el formato de los del archivo (el
     * correlativo siguiente al último) y cuatro horas de plazo, el menor del caso. No se le
     * entrega al planificador, así que aparece en los planes como sin asignar y vence en ese
     * instante por la regla normal de vencimiento. No ocupa unidades ni producto, de modo que
     * hasta ahí la operación es la misma que sin forzar. Si un pedido real vence antes, ese es
     * el colapso. {@link #pedidoDelColapsoForzado()} dice cuál fue.
     */
    public Simulador conColapsoForzadoEn(LocalDateTime instante) {
        this.colapsoForzadoEn = instante;
        return this;
    }

    /** Id del pedido que provocó el colapso forzado en la última corrida; null si no hubo. */
    public synchronized String pedidoDelColapsoForzado() {
        return pedidoForzadoId;
    }

    /**
     * Lee los pedidos por bloques: cada planificación ve también los que se registrarán durante
     * el tramo de operación que está por ejecutarse.
     *
     * <h2>Qué problema resuelve</h2>
     *
     * Con la lectura clásica, un pedido que llega justo después de un corte espera un bloque
     * entero antes de que alguien lo mire. Esa latencia es igual al bloque, de modo que la
     * calidad del plan queda atada al tamaño del bloque, que es un parámetro de presentación.
     * Leer por bloques la lleva a cero: todo pedido se planifica en el bloque durante el cual
     * llega.
     *
     * No es adivinación gratuita. El planificador ve el pedido pero no puede entregarlo antes de
     * que exista: el borde inferior de la ventana de tiempo lo impide y la unidad, si llega
     * temprano, espera. Lo que gana es poder <b>agrupar</b> esa entrega con otra cercana en el
     * mismo viaje, en lugar de mandar una unidad ahora y otra un bloque después.
     *
     * <h2>Lo que cuesta</h2>
     *
     * El bloque pasa a tener tamaño fijo. No puede definirse por la llegada siguiente —como hace
     * la corrida por eventos— porque entonces nunca habría nada dentro del bloque que anticipar.
     * Los incidentes sí lo acortan: enterarse tarde de una avería es peor que un bloque corto.
     *
     * El tamaño es el intervalo del simulador, o el salto del consumo si hay ritmo.
     *
     * <h2>Por qué es un interruptor y no el comportamiento único</h2>
     *
     * Porque las dos variantes son comparables y la diferencia entre ellas es un resultado: con
     * el mismo Sc, cuánto se corre la fecha de colapso al anticipar dice cuánto del punto de
     * quiebre era flota y cuánto era información.
     */
    public Simulador leyendoPorBloques() {
        this.leePorBloques = true;
        return this;
    }

    /**
     * Plan de mantenimiento preventivo a respetar. Una unidad programada no recibe rutas durante
     * ese día.
     *
     * Queda pendiente la parte prospectiva: hoy la unidad simplemente deja de estar disponible
     * al llegar el día, en lugar de evitarse desde antes que se comprometa con entregas que
     * crucen esa fecha.
     */
    public Simulador conMantenimiento(PlanMantenimiento plan) {
        this.mantenimiento = Objects.requireNonNull(plan);
        return this;
    }

    /**
     * Si un pedido que nadie pudo tomar entero se parte en dos entregas.
     *
     * Se puede apagar para medir cuánto aporta, o para reproducir el comportamiento anterior.
     */
    public Simulador conEntregasParciales(boolean permitir) {
        this.permiteEntregasParciales = permitir;
        return this;
    }

    /**
     * Averías que van a ocurrir durante la corrida.
     *
     * El caso no dice cómo se originan, así que el simulador no las inventa: se le entregan ya
     * decididas. Quien las produzca —un archivo, un sorteo o alguien que las dispara desde el
     * visualizador— queda fuera de aquí.
     */
    public Simulador conAverias(PlanAverias plan) {
        this.averias = Objects.requireNonNull(plan);
        return this;
    }

    /** Recibe una avería durante la corrida; se aplica en el siguiente corte del reloj. */
    public synchronized void registrarAveriaEnVivo(Averia averia) {
        averiasRegistradasEnVivo.add(Objects.requireNonNull(averia));
    }

    /**
     * Recibe un bloqueo durante la corrida. Se suma al mapa al empezar la vuelta siguiente, en el
     * hilo que planifica, y esa misma planificación ya lo respeta: las unidades en camino se
     * redirigen desde la esquina en que las encontró el corte.
     *
     * Requiere {@link #conEventosDeBloqueo(MapaBloqueos)} con el mismo mapa que usa el enrutador.
     */
    public synchronized void registrarBloqueoEnVivo(com.paqrap.modelo.Bloqueo bloqueo) {
        bloqueosRegistradosEnVivo.add(Objects.requireNonNull(bloqueo));
    }

    /** El límite avanza antes de calcular: nunca se modifica una ventana ya ejecutada. */
    public synchronized void habilitarPedidosEnVivo(LocalDateTime inicio, LocalDateTime fin) {
        recepcionDesde = inicio;
        recepcionHasta = fin;
    }

    /**
     * Admite pedidos con una recepción anterior al próximo corte, como en la operación día a día,
     * donde el empleado registra «ahora» mientras el servidor ya calculó hasta unos segundos por
     * delante. El pedido no reescribe lo ejecutado: entra a la cola en la vuelta siguiente y su
     * plazo se cuenta desde la recepción registrada.
     */
    public synchronized void admitiendoRecepcionAtrasada() {
        admiteRecepcionAtrasada = true;
    }

    public synchronized void validarPedidoEnVivo(Pedido pedido) {
        if (recepcionDesde == null || recepcionHasta == null
                || !recepcionDesde.isBefore(recepcionHasta)
                || (!admiteRecepcionAtrasada && pedido.getFechaRegistro().isBefore(recepcionDesde))
                || !pedido.getFechaRegistro().isBefore(recepcionHasta)) {
            throw new IllegalArgumentException("La recepción debe estar desde " + recepcionDesde
                    + " hasta antes de " + recepcionHasta + ". Use el próximo corte de la corrida.");
        }
    }

    public synchronized void registrarPedidoEnVivo(Pedido pedido) {
        if (pedidosEnVivoConocidos.contains(pedido.getId())) return;
        validarPedidoEnVivo(pedido);
        pedidosEnVivoConocidos.add(pedido.getId());
        pedidosRegistradosEnVivo.add(pedido);
    }

    /**
     * Ritmo de reloj de la corrida.
     *
     * El salto del consumo del ritmo reemplaza al latido: es el tiempo de operación que avanza
     * en cada salto. Y entre corrida y corrida se espera lo que falte para completar el salto
     * del algoritmo, de modo que la operación se vea avanzar a velocidad constante.
     */
    public Simulador conRitmo(Ritmo ritmo) {
        this.ritmo = Objects.requireNonNull(ritmo);
        this.intervalo = ritmo.saltoDelConsumo();
        return this;
    }

    /** Qué hacer con cada plan recién calculado; es el enganche para dibujar el mapa. */
    public Simulador observadoPor(Observador observador) {
        this.observador = Objects.requireNonNull(observador);
        return this;
    }

    /**
     * Bloqueos cuyos cambios disparan una replanificación.
     *
     * Sin esto la operación solo reacciona en el latido: una calle que se cierra puede dejar a
     * una unidad comprometida con un camino que ya no existe hasta media hora después.
     */
    public Simulador conEventosDeBloqueo(MapaBloqueos mapa) {
        this.bloqueos = Objects.requireNonNull(mapa);
        return this;
    }

    /** Tiempo mínimo entre replanificaciones. */
    public Simulador conIntervaloMinimo(Duration minimo) {
        this.intervaloMinimo = Objects.requireNonNull(minimo);
        return this;
    }

    /**
     * Sigue a un pedido a lo largo de la corrida e informa, en cada replanificación, si entró a
     * la planificación, si el plan lo asignó, a qué unidad y en qué lugar de su programa.
     *
     * Sirve para entender por qué un pedido concreto termina venciendo: casi nunca es que no
     * hubiera forma de atenderlo, sino que el plan lo deja siempre para más adelante.
     */
    public Simulador siguiendoA(String pedidoId) {
        this.pedidoEnSeguimiento = pedidoId;
        return this;
    }

    /**
     * @param ventas pedidos con su fecha de llegada; los futuros se incorporan cuando el reloj
     *               los alcanza, igual que en la operación real.
     */
    public ResumenSimulacion correr(
            LocalDateTime inicio,
            Duration horizonte,
            List<Pedido> ventas,
            List<Vehiculo> flota
    ) {
        LocalDateTime fin = inicio.plus(horizonte);

        List<Pedido> porLlegar = new ArrayList<>(ventas);
        Pedido forzado = pedidoDeColapsoForzado(inicio, fin, ventas);
        synchronized (this) { pedidoForzadoId = forzado == null ? null : forzado.getId(); }
        if (forzado != null) porLlegar.add(forzado);
        porLlegar.sort((uno, otro) -> uno.getFechaRegistro().compareTo(otro.getFechaRegistro()));

        Map<String, Vehiculo> unidades = new LinkedHashMap<>();
        for (Vehiculo unidad : flota) {
            unidades.put(unidad.getId(), unidad);
        }

        Inventario inventario = new Inventario(almacenes, inicio);
        List<Pedido> pendientes = new ArrayList<>();
        List<Entrega> entregas = new ArrayList<>();
        // Solo regresan autos que ya atendieron una entrega; no se reposiciona la flota inicial.
        // Una entrega ya iniciada con carga no desaparece al renovar el resto del plan.
        Map<String, Ruta> entregasEnCurso = new LinkedHashMap<>();
        List<Pedido> vencidos = new ArrayList<>();
        List<Pedido> inalcanzables = new ArrayList<>();

        Map<LocalDate, Integer> recibidosPorDia = new LinkedHashMap<>();
        Map<LocalDate, Integer> entregasPorDia = new LinkedHashMap<>();
        Map<LocalDate, Integer> colaAlCierreDelDia = new LinkedHashMap<>();

        List<MedicionDePlanificacion> mediciones = new ArrayList<>();
        Map<String, CargaEnAlmacen> cargaDeLaUnidad = new LinkedHashMap<>();
        Map<String, Almacen> destinosRetorno = new LinkedHashMap<>();
        Set<String> entregaronFueraDeAlmacen = new HashSet<>();
        Map<String, Averia> averiadas = new LinkedHashMap<>();
        List<Averia> averiasOcurridas = new ArrayList<>();
        Acumulado acumulado = new Acumulado();
        int recibidos = 0;
        int productosRecibidos = 0;
        // Cuánto pidió cada cliente, anotado al entrar y antes de cualquier partición: es contra
        // esto que se decide si un pedido quedó servido por completo.
        Map<String, Integer> cantidadPorPedidoOriginal = new LinkedHashMap<>();
        int iteraciones = 0;
        long computo = 0L;
        LocalDateTime reloj = inicio;
        ultimoCorteAplicado = inicio.minusNanos(1);

        while (reloj.isBefore(fin)) {
            long arranqueDelSalto = System.currentTimeMillis();

            LocalDateTime corte;
            synchronized (this) {
                if (!bloqueosRegistradosEnVivo.isEmpty()) {
                    bloqueos.agregar(List.copyOf(bloqueosRegistradosEnVivo));
                    bloqueosRegistradosEnVivo.clear();
                }
                if (!pedidosRegistradosEnVivo.isEmpty()) {
                    porLlegar.addAll(pedidosRegistradosEnVivo);
                    pedidosRegistradosEnVivo.clear();
                    porLlegar.sort(java.util.Comparator.comparing(Pedido::getFechaRegistro));
                }

                // Primero entran los pedidos que ya llegaron: recién entonces la cabeza de la cola
                // es la próxima llegada de verdad, que es el evento que dispara el corte siguiente.
                while (!porLlegar.isEmpty() && !porLlegar.get(0).getFechaRegistro().isAfter(reloj)) {
                    Pedido llegado = porLlegar.remove(0);
                    pendientes.addAll(aLaMedidaDeLaFlota(llegado, unidades));
                    recibidos++;
                    productosRecibidos += llegado.getCantidad();
                    cantidadPorPedidoOriginal.merge(
                            llegado.getIdOriginal(), llegado.getCantidad(), Integer::sum);
                    recibidosPorDia.merge(llegado.getFechaRegistro().toLocalDate(), 1, Integer::sum);
                }

                aplicarAverias(reloj, unidades, cargaDeLaUnidad, averiadas, averiasOcurridas);
                trasladarAveriadas(reloj, unidades, cargaDeLaUnidad, averiadas);
                reincorporarReparadas(reloj, unidades, averiadas);

                corte = proximoCorte(reloj, fin, porLlegar);
                for (Averia averia : averiadas.values()) {
                    for (LocalDateTime limite : List.of(averia.instante().plus(
                            averia.permanenciaEnElLugar()), averia.reingreso())) {
                        if (limite.isAfter(reloj) && limite.isBefore(corte)) corte = limite;
                    }
                }

                // Con lectura por bloques entran además los pedidos que se registrarán durante el
                // tramo que está por ejecutarse. No se admite nada más allá del fin de la corrida:
                // un pedido que se registra después no pertenece a este escenario.
                if (leePorBloques) {
                    while (!porLlegar.isEmpty()
                            && !porLlegar.get(0).getFechaRegistro().isAfter(corte)
                            && !porLlegar.get(0).getFechaRegistro().isAfter(fin)) {
                        Pedido delBloque = porLlegar.remove(0);
                        pendientes.addAll(aLaMedidaDeLaFlota(delBloque, unidades));
                        recibidos++;
                        productosRecibidos += delBloque.getCantidad();
                        cantidadPorPedidoOriginal.merge(
                                delBloque.getIdOriginal(), delBloque.getCantidad(), Integer::sum);
                        recibidosPorDia.merge(delBloque.getFechaRegistro().toLocalDate(), 1, Integer::sum);
                    }
                }
                recepcionDesde = corte;
            }

            List<Trayecto> trayectos = new ArrayList<>();
            Set<String> comprometidos = new HashSet<>();
            boolean huboPlan = !pendientes.isEmpty();
            if (huboPlan) {
                EstadoOperacion estado = new EstadoOperacion(
                        reloj,
                        List.copyOf(pendientes),
                        almacenesEn(reloj, inventario),
                        disponiblesEn(reloj, unidades)
                );

                observador.alIniciarPlanificacion(reloj);
                long antes = System.nanoTime();
                boolean forzadoEnCola = forzado != null && pendientes.contains(forzado);
                EstadoOperacion aPlanificar = !forzadoEnCola ? estado : new EstadoOperacion(reloj,
                        pendientes.stream().filter(p -> p != forzado).toList(),
                        estado.getAlmacenes(), estado.getVehiculos());
                Solucion plan = planificarConContinuidad(aPlanificar, entregasEnCurso);
                if (forzadoEnCola) plan.agregarPedidosNoAsignados(List.of(forzado));
                long ta = (System.nanoTime() - antes) / 1_000_000L;
                computo += ta;
                iteraciones++;

                MedicionDePlanificacion medicion =
                        new MedicionDePlanificacion(
                                reloj,
                                pendientes.size(),
                                productosEn(pendientes),
                                ta);
                mediciones.add(medicion);
                int productosABordo = 0;
                for (Vehiculo unidad : unidades.values()) {
                    productosABordo += unidad.getCargaABordo();
                }
                observador.alPlanificar(reloj, estado, plan, medicion,
                        new AvanceDeLaOperacion(
                                entregas.size(), productosEn(entregados(entregas)),
                                vencidos.size(), productosEn(vencidos),
                                productosABordo));

                if (pedidoEnSeguimiento != null) {
                    informarSeguimiento(reloj, estado, plan, pendientes);
                }

                // El planificador pudo partir pedidos que la cola tiene enteros. Se reconcilia
                // antes de ejecutar: si no, la entrega de una parte no encontraria su pedido en
                // la cola, no lo sacaria de pendientes y quedaria contado dos veces.
                reconciliarParticiones(plan, pendientes);

                int antesDeEjecutar = entregas.size();
                ejecutar(plan, reloj, corte, unidades, inventario, cargaDeLaUnidad,
                        pendientes, entregas, acumulado, trayectos, entregasEnCurso);
                for (int i = antesDeEjecutar; i < entregas.size(); i++) {
                    entregaronFueraDeAlmacen.add(entregas.get(i).unidad().getId());
                }
                Set<String> aunPendientes = new HashSet<>();
                for (Pedido pedido : pendientes) aunPendientes.add(pedido.getId());
                for (Ruta ruta : plan.getRutas()) {
                    if (ruta.getPedidos().stream().anyMatch(p -> aunPendientes.contains(p.getId()))) {
                        comprometidos.add(ruta.getVehiculo().getId());
                    }
                    // Una nueva asignación prevalece sobre el retorno anterior.
                    destinosRetorno.remove(ruta.getVehiculo().getId());
                } 
                for (int i = antesDeEjecutar; i < entregas.size(); i++) {
                    entregasPorDia.merge(entregas.get(i).llegada().toLocalDate(), 1, Integer::sum);
                }

                partirLosQueNadiePudoTomar(plan, pendientes, unidades, estado);
            }

            retornarUnidades(reloj, corte, unidades, inventario, cargaDeLaUnidad,
                    destinosRetorno, entregaronFueraDeAlmacen, comprometidos, acumulado, trayectos);
            if (huboPlan || !trayectos.isEmpty()) observador.alEjecutar(reloj, corte, List.copyOf(trayectos));
            observador.alRetornos(destinosRetorno.entrySet().stream().collect(
                    java.util.stream.Collectors.toUnmodifiableMap(Map.Entry::getKey,
                            e -> e.getValue().getId())));

            for (Pedido pendiente : List.copyOf(pendientes)) {
                if (pendiente.getFechaLimite().isBefore(corte)) {
                    vencidos.add(pendiente);
                    if (!huboMomentoDeEntregarlo(pendiente, inicio)) {
                        inalcanzables.add(pendiente);
                    }
                    pendientes.remove(pendiente);
                }
            }

            colaAlCierreDelDia.put(corte.toLocalDate(), pendientes.size());
            reloj = corte;
            trasladarAveriadas(reloj, unidades, cargaDeLaUnidad, averiadas);
            reincorporarReparadas(reloj, unidades, averiadas);
            observador.alAvanzar(reloj, disponiblesEn(reloj, unidades));
            observador.alActualizarInventario(reloj, almacenesEn(reloj, inventario));
            esperarElSalto(arranqueDelSalto);

            if (detenerAlColapsar && !vencidos.isEmpty()) {
                break;
            }
        }

        synchronized (this) { recepcionDesde = fin; }

        int enPlazo = 0;
        for (Entrega entrega : entregas) {
            if (entrega.enPlazo()) {
                enPlazo++;
            }
        }

        Pedido primerVencido = vencidos.isEmpty() ? null : vencidos.get(0);
        return new ResumenSimulacion(
                inicio,
                reloj,
                recibidos,
                entregas.size(),
                pendientes.size(),
                productosRecibidos,
                enPlazo,
                acumulado.kilometros,
                acumulado.costo,
                iteraciones,
                computo,
                List.copyOf(entregas),
                List.copyOf(mediciones),
                List.copyOf(averiasOcurridas),
                ritmo,
                primerVencido,
                primerVencido == null ? null : primerVencido.getFechaLimite(),
                List.copyOf(vencidos),
                List.copyOf(inalcanzables),
                Map.copyOf(recibidosPorDia),
                Map.copyOf(entregasPorDia),
                Map.copyOf(colaAlCierreDelDia),
                Map.copyOf(cantidadPorPedidoOriginal)
        );
    }

    /**
     * Avanza cada unidad por su programa hasta donde llega el reloj.
     *
     * La regla es la de una operación real: una unidad se compromete con el punto al que ya
     * salió. Si en el instante de corte todavía estaba en camino, ese tramo se completa; lo que
     * no había empezado se deja para la siguiente planificación.
     */
    private void ejecutar(
            Solucion plan,
            LocalDateTime reloj,
            LocalDateTime corte,
            Map<String, Vehiculo> unidades,
            Inventario inventario,
            Map<String, CargaEnAlmacen> cargaDeLaUnidad,
            List<Pedido> pendientes,
            List<Entrega> entregas,
            Acumulado acumulado,
            List<Trayecto> trayectos,
            Map<String, Ruta> entregasEnCurso
    ) {
        List<Ruta> viajesDelPlan = plan.getRutas();

        for (Map.Entry<String, List<Integer>> programa
                : Evaluador.indicesPorVehiculo(viajesDelPlan).entrySet()) {

            List<Ruta> viajes = new ArrayList<>();
            for (int indice : programa.getValue()) {
                viajes.add(viajesDelPlan.get(indice));
            }

            Vehiculo unidad = viajes.get(0).getVehiculo();
            entregasEnCurso.remove(unidad.getId());
            List<MetricasRuta> metricas = evaluador.evaluarPrograma(unidad, viajes, reloj);

            Ubicacion posicion = unidad.getUbicacion();
            LocalDateTime libre = Evaluador.libreDesde(unidad, reloj);
            int aBordo = unidad.getCargaABordo();
            // Solo para quien dibuja: hitos del recorrido, sin efecto sobre la ejecución.
            List<Trayecto.Paso> pasos = new ArrayList<>();
            pasos.add(new Trayecto.Paso(posicion, libre, Trayecto.Hito.SALIDA, null, aBordo));

            for (int i = 0; i < viajes.size(); i++) {
                MetricasRuta medida = metricas.get(i);
                Ruta viaje = viajes.get(i);
                if (!medida.factible() || viaje.estaVacia()) {
                    break;
                }
                if (libre.isAfter(corte)) {
                    // Al llegar el corte la unidad aún no había salido hacia este almacén.
                    break;
                }

                if (!viaje.saleYaCargado()) {
                    Avance haciaElAlmacen = avanzar(
                            posicion, viaje.getAlmacen().getUbicacion(), libre, corte, unidad);
                    acumulado.sumar(haciaElAlmacen.kilometros(), unidad.getCostoPorKm());
                    posicion = haciaElAlmacen.posicion();
                    libre = haciaElAlmacen.instante();
                    pasos.add(new Trayecto.Paso(posicion, libre, haciaElAlmacen.llego()
                            ? Trayecto.Hito.ALMACEN : Trayecto.Hito.CORTE,
                            null, haciaElAlmacen.llego() ? 0 : aBordo));
                    if (!haciaElAlmacen.llego()) {
                        // El corte la encontró camino al almacén; sigue desde esa esquina.
                        break;
                    }

                    // El sobrante llega físicamente a este almacén, aunque se hubiera cargado
                    // en otro periodo o en otro lugar. No se acredita antes del arribo.
                    cargaDeLaUnidad.remove(unidad.getId());
                    inventario.devolverEnLlegada(viaje.getAlmacen(), libre, aBordo);
                    aBordo = 0;

                    // Se carga el viaje entero de una vez, que es lo que ocurre en el almacén.
                    // Descontarlo entrega por entrega dejaba en el aire qué llevaba la unidad
                    // cuando el reloj la cortaba a mitad de camino.
                    if (!inventario.tieneStock(
                            viaje.getAlmacen(), medida.horaCarga(), viaje.getCargaTotal())) {
                        break;
                    }
                    inventario.consumir(
                            viaje.getAlmacen(), medida.horaCarga(), viaje.getCargaTotal());
                    aBordo = viaje.getCargaTotal();
                    pasos.add(new Trayecto.Paso(posicion, medida.horaCarga(),
                            Trayecto.Hito.CARGA, null, aBordo));
                    cargaDeLaUnidad.put(unidad.getId(), new CargaEnAlmacen(
                            viaje.getAlmacen(), medida.horaCarga(), viaje.getCargaTotal()));
                }

                boolean interrumpido = false;
                for (Pedido pedido : viaje.getPedidos()) {
                    if (libre.isAfter(corte)) {
                        interrumpido = true;
                        break;
                    }

                    Avance haciaElCliente = avanzar(
                            posicion, pedido.getDestino(), libre, corte, unidad);
                    acumulado.sumar(haciaElCliente.kilometros(), unidad.getCostoPorKm());
                    posicion = haciaElCliente.posicion();

                    if (!haciaElCliente.llego()) {
                        // Conservar el siguiente destino, no el programa completo. La carga ya
                        // viaja físicamente hacia este pedido; el resto se vuelve a optimizar.
                        Ruta continuidad = new Ruta("CONT-" + unidad.getId(), viaje.getAlmacen(), unidad, true);
                        continuidad.insertarPedido(0, pedido);
                        entregasEnCurso.put(unidad.getId(), continuidad);
                        pasos.add(new Trayecto.Paso(posicion, haciaElCliente.instante(),
                                Trayecto.Hito.CORTE, null, aBordo));
                        // Va en camino con el producto encima: no hay entrega que registrar, el
                        // pedido sigue pendiente y la carga viaja con ella hasta la próxima
                        // planificación, que decidirá si sigue a este cliente o a otro.
                        libre = haciaElCliente.instante();
                        interrumpido = true;
                        break;
                    }

                    LocalDateTime llegada = haciaElCliente.instante();
                    entregas.add(new Entrega(
                            pedido, unidad, viaje.getAlmacen(), llegada,
                            haciaElCliente.kilometros(),
                            haciaElCliente.kilometros() * unidad.getCostoPorKm()));
                    pendientes.remove(pedido);
                    aBordo -= pedido.getCantidad();

                    // El acondicionamiento sí se pasa del corte: la unidad está dentro de las
                    // instalaciones del cliente y no se la puede mandar a otra parte.
                    libre = pedido.pagaAcondicionamiento()
                            ? unidad.avanzar(
                                    llegada, Evaluador.HORAS_ACONDICIONAMIENTO_POR_ENTREGA)
                            : llegada;
                    pasos.add(new Trayecto.Paso(posicion, llegada, Trayecto.Hito.ENTREGA,
                            pedido.getId(), aBordo));
                    if (libre.isAfter(llegada)) {
                        pasos.add(new Trayecto.Paso(posicion, libre, Trayecto.Hito.FIN_ENTREGA,
                                pedido.getId(), aBordo));
                    }
                }

                if (interrumpido) {
                    break;
                }
            }

            int restante = Math.max(0, aBordo);
            if (restante == 0) {
                cargaDeLaUnidad.remove(unidad.getId());
            }
            unidades.put(unidad.getId(), unidad.tras(posicion, libre, restante));
            if (pasos.size() > 1) {
                trayectos.add(new Trayecto(unidad.getId(), pasos));
            }
        }
    }

    /** Retorno real de las unidades sin entregas comprometidas. El plan nuevo puede redirigirlas en cada corte. */
    private void retornarUnidades(LocalDateTime reloj, LocalDateTime corte,
            Map<String, Vehiculo> unidades, Inventario inventario,
            Map<String, CargaEnAlmacen> cargas, Map<String, Almacen> destinos,
            Set<String> trasEntrega, Set<String> comprometidos,
            Acumulado acumulado, List<Trayecto> trayectos) {
        for (Vehiculo unidad : List.copyOf(unidades.values())) {
            String id = unidad.getId();
            if (comprometidos.contains(id) || !unidad.getEstado().admiteAsignacion()) {
                destinos.remove(id);
                continue;
            }
            if (!trasEntrega.contains(id) && !destinos.containsKey(id)) continue;
            LocalDateTime salida = Evaluador.libreDesde(unidad, reloj);
            if (!salida.isBefore(corte) || mantenimiento.enMantenimiento(id, salida)) continue;
            Almacen destino = destinos.get(id);
            if (destino != null && (!Double.isFinite(recorrido(
                    unidad.getUbicacion(), destino.getUbicacion(), salida, unidad))
                    || (unidad.getCargaABordo() == 0 && !destino.esInventarioInfinito()
                    && inventario.disponible(destino, salida) <= 0))) {
                destinos.remove(id);
                destino = null;
            }
            if (destino == null) {
                // El retorno sin nueva asignación conserva el almacén de carga de los sobrantes.
                destino = elegirAlmacenDeRetorno(unidad, salida, inventario, cargas.get(id));
                if (destino == null) continue;
                destinos.put(id, destino);
            }
            if (unidad.getUbicacion().equals(destino.getUbicacion())) {
                devolverSobrante(unidad, cargas, inventario, salida);
                List<Trayecto.Paso> llegada = List.of(new Trayecto.Paso(
                        unidad.getUbicacion(), salida, Trayecto.Hito.FIN_RETORNO, null, 0));
                int indicePrevio = -1;
                for (int i = 0; i < trayectos.size(); i++) {
                    if (trayectos.get(i).unidadId().equals(id)) { indicePrevio = i; break; }
                }
                if (indicePrevio < 0) {
                    trayectos.add(new Trayecto(id, llegada));
                } else {
                    List<Trayecto.Paso> unidos = new ArrayList<>(trayectos.get(indicePrevio).pasos());
                    unidos.addAll(llegada);
                    trayectos.set(indicePrevio, new Trayecto(id, unidos));
                }
                unidades.put(id, unidad.tras(unidad.getUbicacion(), salida, 0));
                destinos.remove(id);
                trasEntrega.remove(id);
                continue;
            }
            LocalDateTime finPermitido = corte;
            LocalDateTime medianoche = salida.toLocalDate().plusDays(1).atStartOfDay();
            if (medianoche.isBefore(corte) && mantenimiento.enMantenimiento(id, medianoche)) {
                finPermitido = medianoche;
            }
            Avance avance = avanzar(unidad.getUbicacion(), destino.getUbicacion(), salida, finPermitido, unidad,
                    finPermitido.equals(corte));
            if (avance.kilometros() <= 0 && !avance.llego()) continue;
            acumulado.sumar(avance.kilometros(), unidad.getCostoPorKm());
            int carga = unidad.getCargaABordo();
            List<Trayecto.Paso> pasos = new ArrayList<>();
            pasos.add(new Trayecto.Paso(unidad.getUbicacion(), salida, Trayecto.Hito.INICIO_RETORNO, null, carga));
            pasos.add(new Trayecto.Paso(avance.posicion(), avance.instante(),
                avance.llego() ? Trayecto.Hito.FIN_RETORNO : Trayecto.Hito.CORTE,
                null, avance.llego() ? 0 : carga));
            // La entrega y el retorno pueden ocurrir en la misma ventana. Publicar un solo
            // trayecto por unidad conserva ambos tramos al preparar la animacion del mapa.
            int indicePrevio = -1;
            for (int i = 0; i < trayectos.size(); i++) {
                if (trayectos.get(i).unidadId().equals(id)) { indicePrevio = i; break; }
            }
            if (indicePrevio < 0) {
                trayectos.add(new Trayecto(id, pasos));
            } else {
                List<Trayecto.Paso> unidos = new ArrayList<>(trayectos.get(indicePrevio).pasos());
                unidos.addAll(pasos);
                trayectos.set(indicePrevio, new Trayecto(id, unidos));
            }
            if (avance.llego()) {
                devolverSobrante(unidad, cargas, inventario, avance.instante());
                carga = 0;
                destinos.remove(id);
                trasEntrega.remove(id);
            }
            unidades.put(id, unidad.tras(avance.posicion(), avance.instante(), carga));
        }
    }

    private void devolverSobrante(Vehiculo unidad, Map<String, CargaEnAlmacen> cargas,
            Inventario inventario, LocalDateTime llegada) {
        CargaEnAlmacen origen = cargas.remove(unidad.getId());
        if (origen != null && unidad.getCargaABordo() > 0) {
            inventario.devolverEnLlegada(origen.almacen(), llegada, unidad.getCargaABordo());
        }
    }

    private Almacen elegirAlmacenDeRetorno(Vehiculo unidad, LocalDateTime salida,
            Inventario inventario, CargaEnAlmacen carga) {
        if (unidad.getCargaABordo() > 0 && carga == null) return null;
        if (carga != null && unidad.getCargaABordo() > 0) {
            return Double.isFinite(recorrido(unidad.getUbicacion(), carga.almacen().getUbicacion(),
                    salida, unidad)) ? carga.almacen() : null;
        }
        Almacen elegido = null;
        double mejorCosto = Double.POSITIVE_INFINITY;
        for (Almacen candidato : almacenes) {
            if (!candidato.esInventarioInfinito() && inventario.disponible(candidato, salida) <= 0) continue;
            double km = recorrido(unidad.getUbicacion(), candidato.getUbicacion(), salida, unidad);
            if (!Double.isFinite(km)) continue;
            double costo = km * unidad.getCostoPorKm();
            if (costo < mejorCosto || (costo == mejorCosto && candidato.esInventarioInfinito()
                    && elegido != null && !elegido.esInventarioInfinito())) {
                elegido = candidato;
                mejorCosto = costo;
            }
        }
        return elegido;
    }

    /**
     * Reserva solo la entrega que quedó a medio recorrer. Evita que una reoptimización quite
     * todo el trabajo a una unidad cargada o cambie su destino en cada corte. Una avería,
     * mantenimiento, vencimiento o camino infactible libera la reserva para su reasignación.
     *
     * <h2>Lo urgente puede desviar a una unidad en camino</h2>
     *
     * La reserva no puede ser absoluta. Si llega un grupo de pedidos de cuatro horas cuando toda
     * la flota va cargada hacia clientes de treinta y seis, reservar cada entrega en curso deja
     * al planificador sin una sola unidad que mandar, y los urgentes vencen mientras los holgados
     * se entregan con un día de margen. Por eso, si el plan deja afuera algo urgente y hay
     * unidades reservadas para pedidos que vencen después, se vuelve a planificar sin esas
     * reservas. El plan nuevo solo se adopta si atiende más, ponderado por urgencia: el desvío
     * tiene que salvar entregas, no solo mover unidades.
     */
    private Solucion planificarConContinuidad(EstadoOperacion estado, Map<String, Ruta> enCurso) {
        List<Ruta> continuaciones = new ArrayList<>();
        for (Map.Entry<String, Ruta> entrada : List.copyOf(enCurso.entrySet())) {
            Vehiculo unidad = estado.getVehiculos().stream()
                    .filter(v -> v.getId().equals(entrada.getKey())).findFirst().orElse(null);
            Pedido pedido = entrada.getValue().getPedidos().get(0);
            if (unidad == null || !unidad.getEstado().admiteAsignacion()
                    || !estado.getPedidos().contains(pedido)
                    || unidad.getCargaABordo() < pedido.getCantidad()) {
                enCurso.remove(entrada.getKey());
                continue;
            }
            Ruta ruta = new Ruta(entrada.getValue().getId(), entrada.getValue().getAlmacen(), unidad, true);
            ruta.insertarPedido(0, pedido);
            if (!evaluador.evaluarPrograma(unidad, List.of(ruta), estado.getReloj()).get(0).factible()) {
                enCurso.remove(entrada.getKey());
                continue;
            }
            continuaciones.add(ruta);
        }
        Solucion plan = planificarReservando(estado, continuaciones);

        List<Ruta> desviables = desviablesPorUrgencia(plan, continuaciones, estado.getReloj());
        if (desviables.isEmpty()) {
            return plan;
        }
        List<Ruta> seMantienen = new ArrayList<>(continuaciones);
        seMantienen.removeAll(desviables);
        Solucion conDesvio = planificarReservando(estado, seMantienen);
        if (evaluador.evaluarPlan(conDesvio, estado).factible()
                && evaluador.penalidadPorNoAsignados(conDesvio, estado, parametros)
                < evaluador.penalidadPorNoAsignados(plan, estado, parametros)) {
            for (Ruta liberada : desviables) {
                enCurso.remove(liberada.getVehiculo().getId());
            }
            return conDesvio;
        }
        return plan;
    }

    /** Planifica todo lo que no está reservado y suma las entregas reservadas al plan. */
    private Solucion planificarReservando(EstadoOperacion estado, List<Ruta> continuaciones) {
        Set<String> unidadesReservadas = new HashSet<>();
        Set<String> pedidosReservados = new HashSet<>();
        for (Ruta ruta : continuaciones) {
            unidadesReservadas.add(ruta.getVehiculo().getId());
            pedidosReservados.add(ruta.getPedidos().get(0).getId());
        }
        EstadoOperacion restante = new EstadoOperacion(estado.getReloj(),
                estado.getPedidos().stream().filter(p -> !pedidosReservados.contains(p.getId())).toList(),
                estado.getAlmacenes(),
                estado.getVehiculos().stream().filter(v -> !unidadesReservadas.contains(v.getId())).toList());
        Solucion plan = restante.getPedidos().isEmpty() || restante.getVehiculos().isEmpty()
                ? new Solucion() : planificador.planificar(restante, parametros);
        if (restante.getVehiculos().isEmpty()) plan.agregarPedidosNoAsignados(restante.getPedidos());
        for (Ruta ruta : continuaciones) plan.agregarRuta(ruta);
        evaluador.sincronizarMetricas(plan, estado);
        return plan;
    }

    /**
     * Reservas que convendría soltar: las de pedidos menos urgentes que el más urgente de los que
     * el plan dejó sin atender. Si lo que quedó afuera no apremia, no se suelta ninguna.
     */
    private List<Ruta> desviablesPorUrgencia(Solucion plan, List<Ruta> reservas, LocalDateTime reloj) {
        double urgenciaSinAtender = 1.0;
        boolean hayNuevos = false;
        for (Pedido sinAtender : plan.getPedidosNoAsignados()) {
            double urgencia = evaluador.urgencia(sinAtender, reloj);
            if (urgencia > 1.0) {
                urgenciaSinAtender = Math.max(urgenciaSinAtender, urgencia);
                hayNuevos |= desvioIntentadoPor.add(sinAtender.getIdOriginal());
            }
        }
        // Se intenta una vez por pedido. El desvío rinde en el corte en que entra lo urgente:
        // ahí la flota entera va comprometida con lo holgado. En los cortes siguientes las
        // unidades desviadas ya van reservadas a lo urgente, y repetir el intento duplicaba el
        // tiempo de cada planificación durante todo el colapso sin salvar casi nada más.
        if (urgenciaSinAtender <= 1.0 || !hayNuevos) {
            return List.of();
        }
        List<Ruta> desviables = new ArrayList<>();
        for (Ruta reserva : reservas) {
            if (evaluador.urgencia(reserva.getPedidos().get(0), reloj) < urgenciaSinAtender) {
                desviables.add(reserva);
            }
        }
        return desviables;
    }

    /**
     * Mueve la unidad hacia un punto sin pasarse del corte.
     *
     * Si alcanza a llegar devuelve el destino y la hora de llegada. Si el corte la sorprende en
     * camino devuelve la última esquina que llegó a pisar, y desde ahí la vuelve a planificar la
     * iteración siguiente. Eso es lo que permite redirigir a una unidad que ya salió, que es lo
     * que el caso describe y lo que la hoja de respuestas pide al decir que toda unidad, en el
     * almacén o en ruta, se replanifica en cada iteración.
     *
     * El camino solo se pide cuando hace falta ubicarla a mitad de tramo. Mientras el tramo
     * quepa entero antes del corte basta con su longitud, que el enrutador responde desde su
     * caché; pedir el recorrido esquina por esquina en cada tramo multiplicaría el costo.
     */
    private Avance avanzar(
            Ubicacion origen,
            Ubicacion destino,
            LocalDateTime salida,
            LocalDateTime corte,
            Vehiculo unidad
    ) {
        return avanzar(origen, destino, salida, corte, unidad, true);
    }

    /**
     * @param terminaLaCuadra si el corte encuentra a la unidad a mitad de una cuadra, la termina:
     *     queda en la esquina siguiente, ocupada hasta la hora en que llega. Sin esto el tramo ya
     *     recorrido se perdía en cada corte, y con cortes más cortos que una cuadra (los 20 s de la
     *     operación día a día; un auto tarda 1,5 min por cuadra) la unidad nunca salía. Es falso
     *     cuando el límite es duro, como la medianoche de un mantenimiento.
     */
    private Avance avanzar(
            Ubicacion origen,
            Ubicacion destino,
            LocalDateTime salida,
            LocalDateTime corte,
            Vehiculo unidad,
            boolean terminaLaCuadra
    ) {
        if (origen.equals(destino)) {
            return new Avance(origen, salida, 0.0, true);
        }

        double kilometros = recorrido(origen, destino, salida, unidad);
        if (Double.isInfinite(kilometros)) {
            // Sin camino abierto no se mueve; espera donde está a la siguiente planificación.
            return new Avance(origen, salida, 0.0, false);
        }

        LocalDateTime llegada = unidad.avanzar(salida, kilometros / unidad.getVelocidadKmH());
        if (!llegada.isAfter(corte)) {
            return new Avance(destino, llegada, kilometros, true);
        }
        return hastaDondeLlego(origen, destino, salida, corte, unidad, terminaLaCuadra);
    }

    private static final double UN_SEGUNDO_EN_HORAS = 1.0 / 3600;

    /** Recorre el camino esquina por esquina y se detiene en la última que alcanzó antes del corte. */
    private Avance hastaDondeLlego(
            Ubicacion origen,
            Ubicacion destino,
            LocalDateTime salida,
            LocalDateTime corte,
            Vehiculo unidad,
            boolean terminaLaCuadra
    ) {
        List<Ubicacion> camino = distancias.camino(
                origen, destino, salida, unidad);
        if (camino.isEmpty()) {
            return new Avance(origen, salida, 0.0, false);
        }

        double horasPorCuadra = Ciudad.KM_POR_ARISTA / unidad.getVelocidadKmH();
        Ubicacion posicion = camino.get(0);
        LocalDateTime instante = salida;
        double kilometros = 0.0;

        for (int i = 1; i < camino.size(); i++) {
            LocalDateTime siguiente = unidad.avanzar(instante, horasPorCuadra);
            boolean despuesDelCorte = siguiente.isAfter(corte);
            // Solo termina la cuadra si de verdad avanzó en ella antes del corte: no si el
            // refrigerio la tenía detenida desde la esquina.
            if (despuesDelCorte && !(terminaLaCuadra && !unidad.avanzar(instante, UN_SEGUNDO_EN_HORAS).isAfter(corte))) {
                break;
            }
            posicion = camino.get(i);
            instante = siguiente;
            kilometros += Ciudad.KM_POR_ARISTA;
            if (despuesDelCorte) {
                break;
            }
        }

        // Si la esquina terminada es el destino, la llegada es posterior al corte: se registra en
        // el corte siguiente, cuando la unidad ya está allí (origen igual a destino).
        boolean llego = posicion.equals(destino) && !instante.isAfter(corte);
        return new Avance(posicion, terminaLaCuadra || llego ? instante : corte, kilometros, llego);
    }

    /** Hasta dónde y hasta cuándo avanzó una unidad dentro de un salto del reloj. */
    private record Avance(
            Ubicacion posicion,
            LocalDateTime instante,
            double kilometros,
            boolean llego
    ) {
    }

    /**
     * Parte en dos los pedidos que el planificador dejó sin asignar y que no caben enteros en
     * ninguna unidad de la flota.
     *
     * El corte se hace en la mayor capacidad que alguna unidad pueda ofrecer por debajo de lo
     * que pide el pedido: así la primera mitad entra justa en la unidad más grande que quedaba y
     * el resto queda chico, que es el reparto que menos visitas genera.
     *
     * Un pedido que sí cabe en alguna unidad pero quedó sin asignar (las que pueden llevarlo
     * entero están ocupadas y no llegan a tiempo) se parte a la medida de las unidades que este
     * plan dejó libres y que alcanzan a entregarla en plazo: la mayor de esas capacidades por
     * debajo de lo que pide. Así una moto o una
     * bicicleta desocupada puede llevarse una parte en lugar de mirar cómo vence el pedido. No
     * suma acondicionamiento: solo la primera parte de un pedido paga esa hora. Cada corte parte
     * una vez más, de modo que en pocos cortes las partes se ajustan a lo que hay libre.
     *
     * Cada unidad libre da para <b>una</b> partición por corte, y se reparten empezando por lo
     * que vence antes. Antes se partía todo lo que quedaba sin asignar contra la misma unidad
     * libre: con doce bicicletas desocupadas, cien pedidos holgados terminaban partidos en trozos
     * de cuatro en cada corte. La cola se multiplicaba sin que nadie pudiera llevarse esos trozos,
     * y el tiempo de cada planificación crecía con ella hasta pasarse del salto.
     */
    private Pedido pedidoDeColapsoForzado(LocalDateTime inicio, LocalDateTime fin,
                                          List<Pedido> ventas) {
        if (colapsoForzadoEn == null || colapsoForzadoEn.isAfter(fin)) return null;
        int plazo = 4;
        LocalDateTime registro = colapsoForzadoEn.minusHours(plazo);
        if (registro.isBefore(inicio)) return null;
        Set<String> usados = new HashSet<>();
        int ultimo = 0;
        for (Pedido venta : ventas) {
            usados.add(venta.getId());
            java.util.regex.Matcher m = java.util.regex.Pattern.compile("^P-(\\d+)$").matcher(venta.getId());
            if (m.matches()) ultimo = Math.max(ultimo, Integer.parseInt(m.group(1)));
        }
        String id;
        do { id = String.format("P-%05d", ++ultimo); } while (usados.contains(id));
        Ciudad.Dimensiones ciudad = Ciudad.dimensiones();
        return new Pedido(id, String.format("c%04d", 1000 + (ultimo * 7919) % 9000),
                new Ubicacion(ciudad.ancho() / 2, ciudad.alto() / 2), 12, registro, plazo);
    }

    private void partirLosQueNadiePudoTomar(
            Solucion plan,
            List<Pedido> pendientes,
            Map<String, Vehiculo> unidades,
            EstadoOperacion estado
    ) {
        if (!permiteEntregasParciales || plan.getPedidosNoAsignados().isEmpty()) {
            return;
        }

        Set<String> conViajes = new HashSet<>();
        for (Ruta ruta : plan.getRutas()) {
            if (!ruta.estaVacia()) {
                conViajes.add(ruta.getVehiculo().getId());
            }
        }
        int mayorCapacidad = 0;
        // Una unidad libre por capacidad y esquina basta para probar: las demás iguales darían
        // lo mismo. Sí se cuenta cuántas hay, porque cada una se lleva una sola parte.
        Map<String, Vehiculo> libres = new LinkedHashMap<>();
        Map<String, Integer> cupos = new HashMap<>();
        for (Vehiculo unidad : unidades.values()) {
            if (unidad.getEstado().admiteAsignacion()) {
                mayorCapacidad = Math.max(mayorCapacidad, unidad.getCapacidad());
                if (!conViajes.contains(unidad.getId())) {
                    String clave = unidad.getCapacidad() + "@" + unidad.getUbicacion()
                            + "@" + unidad.getVelocidadKmH();
                    libres.putIfAbsent(clave, unidad);
                    cupos.merge(clave, 1, Integer::sum);
                }
            }
        }
        if (mayorCapacidad == 0) {
            return;
        }

        List<Pedido> porVencimiento = new ArrayList<>(plan.getPedidosNoAsignados());
        porVencimiento.sort(java.util.Comparator.comparing(Pedido::getFechaLimite));
        for (Pedido sinAsignar : porVencimiento) {
            if (!pendientes.contains(sinAsignar) || sinAsignar.getId().equals(pedidoForzadoId)) {
                continue;
            }
            int cantidad = sinAsignar.getCantidad();
            int corte = 0;
            String usada = null;
            if (cantidad > mayorCapacidad) {
                corte = mayorCapacidad;
            } else {
                if (libres.isEmpty()) {
                    continue;
                }
                for (Map.Entry<String, Vehiculo> libre : libres.entrySet()) {
                    int capacidad = libre.getValue().getCapacidad();
                    if (capacidad < cantidad && capacidad > corte
                            && llegaATiempo(libre.getValue(), sinAsignar.partirEn(capacidad).get(0), estado)) {
                        corte = capacidad;
                        usada = libre.getKey();
                    }
                }
            }
            if (corte == 0) {
                continue;
            }
            if (usada != null && cupos.merge(usada, -1, Integer::sum) <= 0) {
                libres.remove(usada);
            }
            pendientes.remove(sinAsignar);
            pendientes.addAll(sinAsignar.partirEn(corte));
        }
    }

    /**
     * Un pedido más grande que la unidad más grande entra a la cola ya partido a su medida.
     *
     * Entero no lo puede colocar ningún algoritmo, porque no cabe en ningún viaje, y quedaba
     * para la pasada final de reparto, que llega cuando lo holgado ya ocupó la flota. Partido
     * desde la llegada compite por urgencia como cualquier otro pedido: noventa productos con
     * cuatro horas de plazo pasan delante de los de treinta y seis en el mismo corte en que
     * llegan, en lugar de esperar a que el simulador los vaya partiendo de a uno por corte.
     */
    private List<Pedido> aLaMedidaDeLaFlota(Pedido pedido, Map<String, Vehiculo> unidades) {
        if (!permiteEntregasParciales) {
            return List.of(pedido);
        }
        int mayorCapacidad = 0;
        for (Vehiculo unidad : unidades.values()) {
            mayorCapacidad = Math.max(mayorCapacidad, unidad.getCapacidad());
        }
        List<Pedido> partes = new ArrayList<>();
        Pedido resto = pedido;
        while (mayorCapacidad > 0 && resto.getCantidad() > mayorCapacidad) {
            List<Pedido> dos = resto.partirEn(mayorCapacidad);
            partes.add(dos.get(0));
            resto = dos.get(1);
        }
        partes.add(resto);
        return partes;
    }

    /** Si la unidad, saliendo ahora y cargando en algún almacén, entregaría esa parte en plazo. */
    private boolean llegaATiempo(Vehiculo unidad, Pedido parte, EstadoOperacion estado) {
        for (Almacen almacen : estado.getAlmacenes()) {
            Ruta prueba = new Ruta("PRUEBA-" + unidad.getId(), almacen, unidad);
            prueba.insertarPedido(0, parte);
            if (evaluador.evaluarRuta(prueba, estado.getReloj()).factible()) {
                return true;
            }
        }
        return false;
    }

    /**
     * Saca de servicio a las unidades que se averiaron desde el corte anterior.
     *
     * Los pedidos no se pierden: solo salen de la cola cuando se entregan, así que los que esa
     * unidad tenía planificados siguen pendientes y la próxima planificación los reparte entre
     * las demás.
     *
     * El producto que llevaba encima sí desaparece de la unidad en las averías 2 y 3, porque se
     * va con ella al almacén central, tal como indica el caso. En la avería menor se queda a
     * bordo: la unidad se arregla en el sitio y sigue repartiendo lo mismo.
     *
     * Lo que <b>no</b> está modelado es el trasvase a otra unidad durante las cuatro horas que
     * permanece en el lugar. El caso lo menciona pero no lo especifica: no hay tiempo de
     * trasvase publicado ni regla sobre qué unidad acude ni si continúa su ruta o se devuelve.
     *
     * La unidad queda donde se averió durante su permanencia y, en los tipos 2 y 3, aparece
     * después en el central. La fase de traslado se procesa al alcanzar el fin de permanencia;
     * el reingreso se procesa por separado para conservar posición y disponibilidad reales.
     */
    private void aplicarAverias(
            LocalDateTime reloj,
            Map<String, Vehiculo> unidades,
            Map<String, CargaEnAlmacen> cargaDeLaUnidad,
            Map<String, Averia> averiadas,
            List<Averia> ocurridas
    ) {
        List<Averia> nuevas = new ArrayList<>(averias.entre(ultimoCorteAplicado, reloj));
        synchronized (this) {
            for (Averia averia : List.copyOf(averiasRegistradasEnVivo)) {
                if (!averia.instante().isAfter(reloj)) {
                    nuevas.add(averia);
                    averiasRegistradasEnVivo.remove(averia);
                }
            }
        }
        for (Averia averia : nuevas) {
            Vehiculo unidad = unidades.get(averia.unidadId());
            if (unidad == null || averiadas.containsKey(averia.unidadId())) {
                continue;
            }

            Ubicacion donde = unidad.getUbicacion();

            // La carga permanece físicamente a bordo hasta el traslado al central. En el tipo
            // menor la reparación ocurre en el sitio, sin traslado ni descarga ficticia.
            int carga = unidad.getCargaABordo();

            unidades.put(averia.unidadId(), unidad.con(EstadoVehiculo.AVERIADO)
                    .tras(donde, averia.reingreso(), carga));
            averiadas.put(averia.unidadId(), averia);
            ocurridas.add(averia);
        }
        ultimoCorteAplicado = reloj;
    }

    /** El traslado ocurre al finalizar la permanencia, nunca al registrar la incidencia. */
    private void trasladarAveriadas(LocalDateTime reloj, Map<String, Vehiculo> unidades,
            Map<String, CargaEnAlmacen> cargas, Map<String, Averia> averiadas) {
        for (Averia averia : averiadas.values()) {
            if (!averia.regresaAlCentral() || reloj.isBefore(
                    averia.instante().plus(averia.permanenciaEnElLugar()))) continue;
            Vehiculo unidad = unidades.get(averia.unidadId());
            unidades.put(unidad.getId(), unidad.con(EstadoVehiculo.AVERIADO)
                    .tras(almacenes.get(0).getUbicacion(), averia.reingreso(), 0));
            cargas.remove(unidad.getId());
        }
    }

    /** Devuelve al servicio a las unidades cuya avería ya venció. */
    private void reincorporarReparadas(
            LocalDateTime reloj,
            Map<String, Vehiculo> unidades,
            Map<String, Averia> averiadas
    ) {
        for (Map.Entry<String, Averia> entrada : List.copyOf(averiadas.entrySet())) {
            if (entrada.getValue().reingreso().isAfter(reloj)) {
                continue;
            }
            Vehiculo unidad = unidades.get(entrada.getKey());
            unidades.put(entrada.getKey(), unidad.con(EstadoVehiculo.DISPONIBLE));
            averiadas.remove(entrada.getKey());
        }
    }

    /**
     * Espera lo que falte para completar el salto del algoritmo.
     *
     * Sin ritmo fijado no se espera nada y la corrida va a fondo. Con ritmo, si la planificación
     * ya consumió todo el salto no se espera —no se puede recuperar el tiempo perdido— y el
     * resumen lo contabiliza como un salto rebasado.
     */
    private void esperarElSalto(long arranqueDelSalto) {
        if (ritmo == null) {
            return;
        }
        long restante = ritmo.milisegundosDelSalto() - (System.currentTimeMillis() - arranqueDelSalto);
        if (restante <= 0) {
            return;
        }
        try {
            Thread.sleep(restante);
        } catch (InterruptedException interrupcion) {
            Thread.currentThread().interrupt();
        }
    }

    /**
     * Hasta cuándo avanza el reloj antes de volver a planificar.
     *
     * Se toma el primer evento que ocurra después del intervalo mínimo —la llegada de un pedido
     * o un cambio en los bloqueos— y, si no hay ninguno cerca, el latido.
     *
     * <h2>Con ritmo fijado no hay eventos</h2>
     *
     * La planificación programada avanza exactamente el salto del consumo, sin adelantarse por
     * nada. No es una simplificación sino la definición: si un pedido que llega pudiera adelantar
     * el corte, cada salto consumiría menos de {@code Sc} de operación y la proporcionalidad K
     * dejaría de cumplirse. La corrida duraría más de lo anunciado en pantalla y el eje de tiempo
     * del mapa avanzaría a saltos irregulares.
     *
     * Los pedidos que llegan dentro de un salto entran igual: se incorporan a la cola al empezar
     * la vuelta siguiente, que es como funciona la planificación programada.
     */
    private LocalDateTime proximoCorte(
            LocalDateTime reloj,
            LocalDateTime fin,
            List<Pedido> porLlegar
    ) {
        if (ritmo != null) {
            LocalDateTime corteFijo = reloj.plus(ritmo.saltoDelConsumo());
            return corteFijo.isAfter(fin) ? fin : corteFijo;
        }

        LocalDateTime piso = reloj.plus(intervaloMinimo);
        LocalDateTime corte = reloj.plus(intervalo);

        // La llegada de un pedido adelanta el corte solo en la lectura clásica. Con bloques no
        // puede: si el corte se parara en cada llegada, el bloque vendría siempre vacío y no
        // habría nada que anticipar.
        if (!leePorBloques && !porLlegar.isEmpty()) {
            LocalDateTime llegada = porLlegar.get(0).getFechaRegistro();
            if (llegada.isAfter(reloj) && llegada.isBefore(corte)) {
                corte = llegada;
            }
        }

        LocalDateTime cambioDeBloqueo = bloqueos.proximoCambioDesde(reloj.plusNanos(1));
        if (cambioDeBloqueo != null && cambioDeBloqueo.isBefore(corte)) {
            corte = cambioDeBloqueo;
        }

        // Una avería deja a la operación con una unidad menos y con su carga sin repartir: no
        // tiene sentido esperar al latido para enterarse.
        LocalDateTime proximaAveria = averias.proximaDespuesDe(reloj);
        synchronized (this) {
            for (Averia registrada : averiasRegistradasEnVivo) {
                if (registrada.instante().isAfter(reloj)
                        && (proximaAveria == null || registrada.instante().isBefore(proximaAveria))) {
                    proximaAveria = registrada.instante();
                }
            }
        }
        if (proximaAveria != null && proximaAveria.isBefore(corte)) {
            corte = proximaAveria;
        }

        if (corte.isBefore(piso)) {
            corte = piso;
        }
        return corte.isAfter(fin) ? fin : corte;
    }

    /**
     * ¿Existió algún momento de su ventana en que una unidad hubiera podido entregarlo?
     *
     * Se recorren los instantes de replanificación entre la llegada del pedido y su fecha
     * límite, y en cada uno se comprueba si desde algún almacén se alcanzaba el destino a
     * tiempo, usando la unidad más rápida de la flota. Si la respuesta es que no en todos, el
     * destino estuvo cerrado o aislado durante toda la ventana y el vencimiento no es
     * atribuible a la operación: ninguna unidad habría llegado.
     *
     * Es una cota optimista a propósito —ignora si la unidad estaba libre y si tenía carga—,
     * porque solo busca descartar lo físicamente imposible.
     */
    private boolean huboMomentoDeEntregarlo(Pedido pedido, LocalDateTime inicioDeLaCorrida) {
        double velocidadMaxima = 0.0;
        for (TipoVehiculo tipo : TipoVehiculo.values()) {
            velocidadMaxima = Math.max(
                    velocidadMaxima, tipo.getEspecificacionDelCaso().velocidadKmH());
        }

        LocalDateTime instante = pedido.getFechaRegistro().isBefore(inicioDeLaCorrida)
                ? inicioDeLaCorrida
                : pedido.getFechaRegistro();

        while (!instante.isAfter(pedido.getFechaLimite())) {
            for (Almacen almacen : almacenes) {
                double km = distancias.calcularKm(
                        almacen.getUbicacion(), pedido.getDestino(), instante, velocidadMaxima);
                if (Double.isInfinite(km)) {
                    continue;
                }
                LocalDateTime llegada = Evaluador.sumarHoras(instante, km / velocidadMaxima);
                if (!llegada.isAfter(pedido.getFechaLimite())) {
                    return true;
                }
            }
            instante = instante.plus(intervalo);
        }
        return false;
    }

    /** Qué pasa con el pedido seguido en esta replanificación. */
    private void informarSeguimiento(
            LocalDateTime reloj,
            EstadoOperacion estado,
            Solucion plan,
            List<Pedido> pendientes
    ) {
        Pedido seguido = null;
        for (Pedido pendiente : pendientes) {
            if (pendiente.getId().equals(pedidoEnSeguimiento)) {
                seguido = pendiente;
                break;
            }
        }
        if (seguido == null) {
            return;
        }

        boolean entroAPlanificar = estado.getPedidos().contains(seguido);
        String ubicacionEnElPlan = "no asignado";

        List<Ruta> viajes = plan.getRutas();
        Map<String, List<Integer>> porVehiculo = Evaluador.indicesPorVehiculo(viajes);
        buscar:
        for (Map.Entry<String, List<Integer>> programa : porVehiculo.entrySet()) {
            int lugar = 0;
            for (int indice : programa.getValue()) {
                for (Pedido entrega : viajes.get(indice).getPedidos()) {
                    lugar++;
                    if (entrega.getId().equals(seguido.getId())) {
                        ubicacionEnElPlan = programa.getKey() + ", entrega " + lugar
                                + " de su programa";
                        break buscar;
                    }
                }
            }
        }

        System.out.printf(
                "  [seguimiento %s] %s | cola=%d | planificado=%s | %s%s%n",
                seguido.getId(), reloj, pendientes.size(),
                entroAPlanificar ? "si" : "NO (quedo fuera del corte)",
                ubicacionEnElPlan,
                ubicacionEnElPlan.equals("no asignado") ? porQueNoSeAsigna(seguido, reloj, estado) : "");
    }

    /**
     * Para un pedido que quedó sin asignar: cuál es la entrega más temprana que alguna unidad
     * podría lograr y por cuánto se pasa del plazo. Deja ver si el problema es que la flota está
     * ocupada, que el destino es inalcanzable, o que simplemente no da el tiempo.
     */
    private String porQueNoSeAsigna(Pedido pedido, LocalDateTime reloj, EstadoOperacion estado) {
        LocalDateTime masTemprana = null;
        String mejorUnidad = null;
        boolean algunCaminoAbierto = false;

        for (Vehiculo unidad : estado.getVehiculos()) {
            if (!unidad.getEstado().admiteAsignacion()
                    || pedido.getCantidad() > unidad.getCapacidad()) {
                continue;
            }
            LocalDateTime libre = Evaluador.libreDesde(unidad, reloj);
            double velocidad = unidad.getVelocidadKmH();

            for (Almacen almacen : almacenes) {
                double alAlmacen = distancias.calcularKm(
                        unidad.getUbicacion(), almacen.getUbicacion(), libre, unidad);
                if (Double.isInfinite(alAlmacen)) {
                    continue;
                }
                LocalDateTime carga = Evaluador.sumarHoras(libre, alAlmacen / velocidad);
                double alCliente = distancias.calcularKm(
                        almacen.getUbicacion(), pedido.getDestino(), carga, unidad);
                if (Double.isInfinite(alCliente)) {
                    continue;
                }
                algunCaminoAbierto = true;
                LocalDateTime llegada = Evaluador.sumarHoras(carga, alCliente / velocidad);
                if (masTemprana == null || llegada.isBefore(masTemprana)) {
                    masTemprana = llegada;
                    mejorUnidad = unidad.getId();
                }
            }
        }

        if (!algunCaminoAbierto) {
            return " | destino inalcanzable: ningun camino abierto";
        }
        long minutosTarde = java.time.Duration.between(pedido.getFechaLimite(), masTemprana).toMinutes();
        return String.format(" | lo antes posible %s con %s (%+d min respecto del plazo)",
                masTemprana.toLocalTime(), mejorUnidad, minutosTarde);
    }

    /**
     * La flota tal como está el día de hoy: las unidades con mantenimiento programado se marcan
     * fuera de servicio, de modo que el planificador no les asigne rutas.
     */
    private List<Vehiculo> disponiblesEn(LocalDateTime reloj, Map<String, Vehiculo> unidades) {
        List<Vehiculo> vigentes = new ArrayList<>(unidades.size());
        for (Vehiculo unidad : unidades.values()) {
            vigentes.add(mantenimiento.enMantenimiento(unidad.getId(), reloj)
                    ? unidad.con(EstadoVehiculo.EN_MANTENIMIENTO)
                    : unidad);
        }
        return vigentes;
    }


    /**
     * Adopta en la cola las particiones que decidio el planificador.
     *
     * Los tres algoritmos pueden repartir un pedido entre varios huecos cuando no cabe entero en
     * ninguno. El plan devuelve entonces las partes, con identificadores derivados del original
     * -una letra al final- mientras la cola del simulador sigue teniendo el pedido completo.
     *
     * Se empareja por prefijo y no por {@code idOriginal}: cuando un pedido ya venia partido de
     * una iteracion anterior, la cola tiene varias partes del mismo original y solo el prefijo
     * dice de cual de ellas salio cada trozo nuevo.
     *
     * La sustitucion solo se hace si las partes suman exactamente lo que pedia el pedido que
     * reemplazan. Si no cuadrara habria producto inventado o perdido, y es preferible detenerse a
     * seguir con una contabilidad rota.
     */
    private void reconciliarParticiones(Solucion plan, List<Pedido> pendientes) {
        Set<String> enLaCola = new HashSet<>();
        for (Pedido pendiente : pendientes) {
            enLaCola.add(pendiente.getId());
        }

        List<Pedido> delPlan = new ArrayList<>();
        for (Ruta viaje : plan.getRutas()) {
            delPlan.addAll(viaje.getPedidos());
        }
        delPlan.addAll(plan.getPedidosNoAsignados());

        Map<String, List<Pedido>> partesPorPadre = new LinkedHashMap<>();
        for (Pedido pedido : delPlan) {
            if (enLaCola.contains(pedido.getId())) {
                continue;
            }
            String padre = padreEnLaCola(pedido.getId(), enLaCola);
            if (padre != null) {
                partesPorPadre.computeIfAbsent(padre, id -> new ArrayList<>()).add(pedido);
            }
        }

        for (Map.Entry<String, List<Pedido>> entrada : partesPorPadre.entrySet()) {
            Pedido padre = null;
            for (Pedido pendiente : pendientes) {
                if (pendiente.getId().equals(entrada.getKey())) {
                    padre = pendiente;
                    break;
                }
            }
            if (padre == null) {
                continue;
            }

            int suman = 0;
            for (Pedido parte : entrada.getValue()) {
                suman += parte.getCantidad();
            }
            if (suman != padre.getCantidad()) {
                throw new IllegalStateException(
                        "Las partes de " + padre.getId() + " suman " + suman
                                + " y el pedido pedia " + padre.getCantidad() + ".");
            }

            pendientes.remove(padre);
            pendientes.addAll(entrada.getValue());
        }
    }

    /** El pedido de la cola del que salio este trozo: el prefijo mas largo que esta en ella. */
    private static String padreEnLaCola(String idDelTrozo, Set<String> enLaCola) {
        String mejor = null;
        for (String candidato : enLaCola) {
            if (idDelTrozo.length() > candidato.length() && idDelTrozo.startsWith(candidato)
                    && (mejor == null || candidato.length() > mejor.length())) {
                mejor = candidato;
            }
        }
        return mejor;
    }

    /** Los pedidos de una lista de entregas, para poder contar su producto. */
    private static List<Pedido> entregados(List<Entrega> entregas) {
        List<Pedido> pedidos = new ArrayList<>(entregas.size());
        for (Entrega entrega : entregas) {
            pedidos.add(entrega.pedido());
        }
        return pedidos;
    }

    /** Cuánto producto suman estos pedidos. */
    private static int productosEn(List<Pedido> pedidos) {
        int unidades = 0;
        for (Pedido pedido : pedidos) {
            unidades += pedido.getCantidad();
        }
        return unidades;
    }

    /** Stock realmente disponible en cada almacén al momento de planificar. */
    private List<Almacen> almacenesEn(LocalDateTime reloj, Inventario inventario) {
        List<Almacen> vigentes = new ArrayList<>(almacenes.size());
        for (Almacen almacen : almacenes) {
            vigentes.add(almacen.esInventarioInfinito()
                    ? almacen
                    : Almacen.intermedio(
                            almacen.getId(),
                            almacen.getUbicacion(),
                            inventario.disponible(almacen, reloj)));
        }
        return vigentes;
    }

    private double recorrido(Ubicacion origen, Ubicacion destino, LocalDateTime salida, Vehiculo unidad) {
        return origen.equals(destino)
                ? 0.0
                : distancias.calcularKm(origen, destino, salida, unidad);
    }

    /** Kilómetros y costo realmente incurridos, incluidos los traslados sin carga. */
    private static final class Acumulado {
        private double kilometros;
        private double costo;

        private void sumar(double kilometros, double costoPorKm) {
            this.kilometros += kilometros;
            this.costo += kilometros * costoPorKm;
        }
    }
}
