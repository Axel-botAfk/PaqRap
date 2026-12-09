package com.paqrap.planificador.ruteo;

import com.paqrap.modelo.Ciudad;
import com.paqrap.modelo.Turnos;
import com.paqrap.modelo.Vehiculo;
import com.paqrap.modelo.Ubicacion;

import java.time.LocalDateTime;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Recorrido más corto sobre la retícula sin atravesar nodos cerrados.
 *
 * <h2>Un nodo cerrado es absorbente, no prohibido</h2>
 *
 * Por un nodo bloqueado no se pasa ni se gira: la unidad que llega hasta él tiene que volver por
 * donde vino. Pero <b>llegar sí puede</b>, y por eso puede entregarle a un cliente ubicado sobre
 * el tramo cerrado: entra, deja el paquete y sale dando media vuelta. Es lo que sostiene la
 * garantía del caso de que en una poligonal abierta se llega a todos sus puntos.
 *
 * La búsqueda en anchura lo refleja de la forma más simple posible: a un nodo cerrado se le
 * registra la distancia, de modo que sirve como destino, pero nunca se expande, de modo que no
 * sirve como paso hacia ningún otro lado.
 *
 * Todas las aristas de la ciudad miden lo mismo, de modo que no hace falta A*: un recorrido en
 * anchura desde el origen da de una sola vez la distancia a todos los nodos alcanzables.
 *
 * <h2>Cómo se combina con la hora</h2>
 *
 * Una unidad no puede pasar por una esquina que estará cerrada cuando llegue a ella, aunque
 * estuviera abierta al momento de salir. Resolver eso nodo por nodo en cada consulta sería
 * caro, así que se aprovecha que los bloqueos solo cambian en instantes conocidos:
 *
 * <ul>
 *   <li>Se calcula el recorrido con la ciudad tal como está al salir. Ese resultado se guarda
 *       por origen y se reutiliza mientras no cambien los bloqueos.</li>
 *   <li>Si durante el tramo no empieza ni termina ningún bloqueo, la ciudad no cambió en todo
 *       el trayecto y ese recorrido <b>es</b> el exacto.</li>
 *   <li>Si algo cambia, se recorre el camino encontrado esquina por esquina comprobando que
 *       siga abierta en el momento en que la unidad pasaría por ella. Son unas decenas de
 *       comprobaciones y casi siempre alcanzan, porque lo que cambia suele estar en otra
 *       parte de la ciudad.</li>
 *   <li>Solo si el camino queda efectivamente cortado se resuelve de nuevo, ubicando cada
 *       esquina en el tiempo. Es el caso verdaderamente raro.</li>
 * </ul>
 *
 * El recorrido exacto nunca hace esperar a la unidad a que una calle reabra: avanza sin
 * detenerse. En el peor caso, entonces, informa un camino válido más largo que el óptimo, o
 * declara inalcanzable un destino al que se llegaría esperando frente a la barrera. Nunca al
 * revés: no planifica atravesar una esquina que estará cerrada cuando la unidad pase por ella.
 *
 * <h2>Lo que no modela</h2>
 *
 * La media vuelta obliga a salir del nodo cerrado por la misma calle por la que se entró. Aquí
 * no se arrastra esa dirección de entrada de un tramo al siguiente, así que el tramo que sale de
 * una entrega hecha sobre un nodo cerrado puede quedar hasta 2 km por debajo de lo real. Solo
 * ocurre en las entregas sobre un tramo bloqueado, que son una minoría.
 */
public final class EnrutadorBloqueos implements CalculadorDistancia {
    public static long CONSULTAS;
    public static long BUSQUEDAS;

    private static final int NO_ALCANZABLE = -1;

    /**
     * Tope de recorridos guardados, sumando todas las ventanas de bloqueo.
     *
     * Cada recorrido ocupa dos arreglos del tamaño de la ciudad, unos 29 KB: 2 048 son unos
     * 60 MB. Al llenarse se descarta el que lleva más tiempo sin usarse, no una ventana entera.
     * Antes había un tope de 128 orígenes por ventana que, al superarse, vaciaba la ventana: con
     * la flota del caso (144 unidades) más los clientes en cola hay varios cientos de orígenes
     * vivos, y la ventana se vaciaba una y otra vez. Con los cientos de cierres mensuales de los
     * archivos reales eso llevaba un plan de menos de un segundo a más de veinte.
     *
     * Hace falta guardar varias ventanas a la vez: al evaluar el programa de una unidad el reloj
     * avanza horas y va cruzando ventanas, y con un único juego de recorridos se recalcularía en
     * casi cada tramo.
     */
    private static final int MAXIMO_RECORRIDOS_EN_CACHE = 2048;

    /**
     * Decide si por el nodo se puede seguir avanzando, sabiendo que la unidad llegaría a él en el
     * paso indicado. Un nodo cerrado responde que no: se llega, pero no se continúa.
     */
    @FunctionalInterface
    private interface Admision {
        boolean dejaSeguir(int nodo, int paso);
    }

    /** Distancias desde un origen y el árbol de caminos que las produce. */
    private record Recorrido(int[] distancia, int[] anterior) {
    }

    private final MapaBloqueos mapa;

    /**
     * Dimensiones de la ciudad con las que se numeran los nodos de esta instancia. El mapa se
     * puede cambiar en caliente ({@link Ciudad#establecer}); por eso se toman una sola vez al
     * entrar a cada consulta ({@link #sincronizarConLaCiudad}) y se usan hasta terminarla, de
     * modo que un recorrido nunca mezcla dos retículas. Si cambiaron, los recorridos guardados
     * se descartan porque estaban numerados para otro ancho.
     */
    private Ciudad.Dimensiones ciudad = Ciudad.dimensiones();
    private int versionDeLaCiudad = Ciudad.version();
    private int nodosPorFila = ciudad.ancho() + 1;
    private int totalNodos = nodosPorFila * (ciudad.alto() + 1);
    /** Versión del mapa con la que se calcularon los recorridos guardados. */
    private int versionDelMapa;

    /** Tope de tramos que cruzan un cambio de bloqueo cuya distancia exacta se recuerda. */
    private static final int MAXIMO_TRAMOS_EN_CACHE = 100_000;

    /**
     * Un tramo que cruza el inicio o el fin de un cierre: origen, destino, hora de salida y
     * quién lo recorre (velocidad y agenda de refrigerio, que deciden a qué hora pasa por cada
     * esquina). El horario se compara por identidad: cada unidad conserva el suyo.
     */
    private record Tramo(int origen, int destino, LocalDateTime salida, double velocidadKmH,
                         Turnos.Horario horario) {
    }

    /**
     * Distancias exactas de los tramos que cruzan un cambio. Resolverlos exige revisar esquina
     * por esquina a qué hora pasa la unidad, o una búsqueda entera sin caché; el planificador
     * pregunta por el mismo tramo muchas veces (cada alternativa de inserción reevalúa el
     * programa completo de la unidad), y con cientos de cierres al mes casi todos los tramos
     * largos cruzan alguno.
     */
    private final Map<Tramo, Double> tramosExactos =
            new LinkedHashMap<>(1024, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Tramo, Double> viejo) {
                    return size() > MAXIMO_TRAMOS_EN_CACHE;
                }
            };

    /** Recorridos ya calculados, por ventana de bloqueo y nodo de origen; se sueltan los menos usados. */
    private final Map<Long, Recorrido> recorridos =
            new LinkedHashMap<>(MAXIMO_RECORRIDOS_EN_CACHE * 2, 0.75f, true) {
                @Override
                protected boolean removeEldestEntry(Map.Entry<Long, Recorrido> viejo) {
                    return size() > MAXIMO_RECORRIDOS_EN_CACHE;
                }
            };

    /** Adopta la ciudad vigente. Debe llamarse al comenzar cada consulta pública. */
    private void sincronizarConLaCiudad() {
        int version = Ciudad.version();
        Ciudad.Dimensiones vigente = Ciudad.dimensiones();
        if (version == versionDeLaCiudad && vigente.equals(ciudad)) {
            return;
        }
        ciudad = vigente;
        versionDeLaCiudad = version;
        nodosPorFila = vigente.ancho() + 1;
        totalNodos = nodosPorFila * (vigente.alto() + 1);
        recorridos.clear();
        tramosExactos.clear();
    }

    public EnrutadorBloqueos(MapaBloqueos mapa) {
        this.mapa = Objects.requireNonNull(mapa, "El mapa de bloqueos es obligatorio.");
    }

    @Override
    public LocalDateTime finDelAccesoA(
            Ubicacion destino,
            LocalDateTime desde,
            LocalDateTime hasta
    ) {
        return mapa.finDeLaVentanaDeAcceso(destino, desde, hasta);
    }

    @Override
    public double calcularKm(
            Ubicacion origen,
            Ubicacion destino,
            LocalDateTime instanteSalida,
            double velocidadKmH
    ) {
        return calcularKm(origen, destino, instanteSalida, velocidadKmH, Turnos.HORARIO_FIJO);
    }

    @Override
    public double calcularKm(Ubicacion origen, Ubicacion destino, LocalDateTime salida, Vehiculo unidad) {
        return calcularKm(origen, destino, salida, unidad.getVelocidadKmH(), unidad.getHorarioRefrigerio());
    }

    private double calcularKm(Ubicacion origen, Ubicacion destino, LocalDateTime instanteSalida,
                              double velocidadKmH, Turnos.Horario horario) {
        CONSULTAS++;
        if (origen.equals(destino)) {
            return 0.0;
        }
        sincronizarConLaCiudad();
        if (!ciudad.contiene(origen.x(), origen.y()) || !ciudad.contiene(destino.x(), destino.y())) {
            // Un extremo quedó fuera del mapa tras reducirlo: no hay camino hasta ahí.
            return Double.POSITIVE_INFINITY;
        }

        Recorrido recorrido = recorridoDesde(origen, instanteSalida);
        int meta = indice(destino);
        int pasos = recorrido.distancia()[meta];
        if (pasos == NO_ALCANZABLE) {
            return Double.POSITIVE_INFINITY;
        }

        if (!cruzaUnCambio(instanteSalida, pasos, velocidadKmH, horario)) {
            return pasos * Ciudad.KM_POR_ARISTA;
        }

        Tramo tramo = new Tramo(indice(origen), meta, instanteSalida, velocidadKmH, horario);
        Double conocido = tramosExactos.get(tramo);
        if (conocido != null) {
            return conocido;
        }
        double km;
        if (siguenAbiertasAlPasar(recorrido, meta, instanteSalida, velocidadKmH, horario)) {
            km = pasos * Ciudad.KM_POR_ARISTA;
        } else {
            int exactos = recorrer(
                    indice(origen),
                    admisionPorHoraDePaso(instanteSalida, velocidadKmH, horario),
                    null
            )[meta];
            km = exactos == NO_ALCANZABLE
                    ? Double.POSITIVE_INFINITY
                    : exactos * Ciudad.KM_POR_ARISTA;
        }
        tramosExactos.put(tramo, km);
        return km;
    }

    /**
     * Secuencia de nodos que recorre la unidad, para el monitoreo en el mapa. Siempre se
     * resuelve ubicando cada esquina en el tiempo, porque no está en el camino crítico.
     *
     * @return el camino desde el origen hasta el destino, o una lista vacía si no es alcanzable.
     */
    public List<Ubicacion> camino(
            Ubicacion origen,
            Ubicacion destino,
            LocalDateTime instanteSalida,
            double velocidadKmH
    ) {
        return camino(origen, destino, instanteSalida, velocidadKmH, Turnos.HORARIO_FIJO);
    }

    @Override
    public List<Ubicacion> camino(Ubicacion origen, Ubicacion destino, LocalDateTime salida, Vehiculo unidad) {
        return camino(origen, destino, salida, unidad.getVelocidadKmH(), unidad.getHorarioRefrigerio());
    }

    private List<Ubicacion> camino(Ubicacion origen, Ubicacion destino, LocalDateTime instanteSalida,
                                   double velocidadKmH, Turnos.Horario horario) {
        if (origen.equals(destino)) {
            return List.of(origen);
        }
        sincronizarConLaCiudad();
        if (!ciudad.contiene(origen.x(), origen.y()) || !ciudad.contiene(destino.x(), destino.y())) {
            return List.of();
        }

        int inicio = indice(origen);
        int meta = indice(destino);

        int[] anterior = new int[totalNodos];
        Arrays.fill(anterior, NO_ALCANZABLE);
        recorrer(inicio, admisionPorHoraDePaso(instanteSalida, velocidadKmH, horario), anterior);

        if (anterior[meta] == NO_ALCANZABLE) {
            return List.of();
        }

        List<Ubicacion> camino = new ArrayList<>();
        for (int nodo = meta; nodo != inicio; nodo = anterior[nodo]) {
            camino.add(ubicacion(nodo));
        }
        camino.add(origen);
        Collections.reverse(camino);
        return List.copyOf(camino);
    }

    /**
     * Recorre el camino encontrado comprobando que cada esquina intermedia siga abierta en el
     * momento en que la unidad pasaría por ella.
     *
     * Quedan exentos los dos extremos: el origen porque la unidad ya está ahí, y el destino
     * porque a un nodo cerrado se le puede entregar entrando y saliendo en media vuelta.
     */
    private boolean siguenAbiertasAlPasar(
            Recorrido recorrido,
            int meta,
            LocalDateTime salida,
            double velocidadKmH, Turnos.Horario horario
    ) {
        double horasPorArista = Ciudad.KM_POR_ARISTA / velocidadKmH;
        for (int nodo = recorrido.anterior()[meta];
                recorrido.distancia()[nodo] > 0;
                nodo = recorrido.anterior()[nodo]) {
            if (mapa.estaBloqueado(ubicacion(nodo), Turnos.avanzar(salida,
                    recorrido.distancia()[nodo] * horasPorArista, horario))) {
                return false;
            }
        }
        return true;
    }

    /** ¿Empieza o termina algún bloqueo mientras la unidad recorre el tramo? */
    private boolean cruzaUnCambio(LocalDateTime salida, int pasos, double velocidadKmH, Turnos.Horario horario) {
        double horas = pasos * Ciudad.KM_POR_ARISTA / velocidadKmH;
        return mapa.hayCambioEntre(salida, Turnos.avanzar(salida, horas, horario));
    }

    private Admision admisionPorHoraDePaso(LocalDateTime salida, double velocidadKmH, Turnos.Horario horario) {
        double horasPorArista = Ciudad.KM_POR_ARISTA / velocidadKmH;
        return (nodo, paso) -> !mapa.estaBloqueado(
                ubicacion(nodo),
                Turnos.avanzar(salida, paso * horasPorArista, horario)
        );
    }

    /** Recorrido desde un origen con la ciudad tal como está al salir. */
    private Recorrido recorridoDesde(Ubicacion origen, LocalDateTime instante) {
        if (versionDelMapa != mapa.version()) {
            // Se agregó un bloqueo en vivo: las ventanas se renumeraron y los caminos guardados
            // pueden atravesar la calle recién cerrada.
            recorridos.clear();
            tramosExactos.clear();
            versionDelMapa = mapa.version();
        }
        int origenIndice = indice(origen);
        long clave = ((long) mapa.ventanaDe(instante) << 32) | (origenIndice & 0xffffffffL);
        Recorrido conocido = recorridos.get(clave);
        if (conocido != null) {
            return conocido;
        }

        boolean[] cerrado = nodosCerrados(instante);
        int[] anterior = new int[totalNodos];
        Arrays.fill(anterior, NO_ALCANZABLE);
        int[] distancia = recorrer(origenIndice, (nodo, paso) -> !cerrado[nodo], anterior);

        Recorrido calculado = new Recorrido(distancia, anterior);
        recorridos.put(clave, calculado);
        return calculado;
    }

    /**
     * Recorrido en anchura desde un nodo.
     *
     * A un nodo cerrado se le registra la distancia —se puede llegar a entregarle— pero no se lo
     * expande, porque de ahí solo se sale dando media vuelta y no lleva a ninguna parte. El
     * origen siempre se expande: la unidad ya está ahí y tiene que poder salir. Si se entrega
     * {@code anterior}, queda registrado el árbol de caminos.
     */
    private int[] recorrer(int inicio, Admision admision, int[] anterior) {
        BUSQUEDAS++;
        int[] distancia = new int[totalNodos];
        Arrays.fill(distancia, NO_ALCANZABLE);
        distancia[inicio] = 0;
        if (anterior != null) {
            anterior[inicio] = inicio;
        }

        Deque<Integer> cola = new ArrayDeque<>();
        cola.add(inicio);

        while (!cola.isEmpty()) {
            int actual = cola.poll();
            int siguientePaso = distancia[actual] + 1;
            for (int vecino : vecinos(actual)) {
                if (distancia[vecino] != NO_ALCANZABLE) {
                    continue;
                }
                distancia[vecino] = siguientePaso;
                if (anterior != null) {
                    anterior[vecino] = actual;
                }
                if (!ciudad.esEsquina(vecino % nodosPorFila, vecino / nodosPorFila) && admision.dejaSeguir(vecino, siguientePaso)) {
                    cola.add(vecino);
                }
            }
        }

        return distancia;
    }

    private boolean[] nodosCerrados(LocalDateTime instante) {
        boolean[] cerrado = new boolean[totalNodos];
        for (Ubicacion nodo : mapa.nodosBloqueadosEn(instante)) {
            if (!ciudad.contiene(nodo.x(), nodo.y())) {
                continue; // un cierre que quedó fuera del mapa reducido no afecta a nadie
            }
            cerrado[indice(nodo)] = true;
        }
        return cerrado;
    }

    private int[] vecinos(int nodo) {
        int x = nodo % nodosPorFila;
        int y = nodo / nodosPorFila;

        int cantidad = 0;
        int[] resultado = new int[4];
        if (x > 0) {
            resultado[cantidad++] = nodo - 1;
        }
        if (x < ciudad.ancho()) {
            resultado[cantidad++] = nodo + 1;
        }
        if (y > 0) {
            resultado[cantidad++] = nodo - nodosPorFila;
        }
        if (y < ciudad.alto()) {
            resultado[cantidad++] = nodo + nodosPorFila;
        }
        int admitidos = 0;
        for (int i = 0; i < cantidad; i++) {
            if (ciudad.permiteArista(x, y,
                    resultado[i] % nodosPorFila, resultado[i] / nodosPorFila)) {
                resultado[admitidos++] = resultado[i];
            }
        }
        return Arrays.copyOf(resultado, admitidos);
    }

    private int indice(Ubicacion nodo) {
        return nodo.y() * nodosPorFila + nodo.x();
    }

    private Ubicacion ubicacion(int nodo) {
        return new Ubicacion(nodo % nodosPorFila, nodo / nodosPorFila);
    }
}
