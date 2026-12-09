package com.paqrap.modelo;

/**
 * Retícula sobre la que opera PaqRap.
 *
 * El caso define una ciudad rectangular de 70 km en el eje X por 50 km en el eje Y,
 * conceptualizada como nodos (esquinas) separados 1 km. No hay calles diagonales ni curvas
 * y todas son de doble sentido, de modo que la distancia entre dos nodos alcanzables es la
 * distancia Manhattan. El origen de coordenadas (0,0) está en la esquina inferior izquierda.
 *
 * Los extremos se consideran incluidos: un lado de 70 km con nodos cada kilómetro contiene
 * los nodos 0..70.
 */
public final class Ciudad {
    /** Dimensiones del caso; son los valores por defecto del parámetro editable del mapa. */
    public static final int ANCHO_POR_DEFECTO_KM = 70;
    public static final int ALTO_POR_DEFECTO_KM = 50;
    /** Tope físico: las coordenadas de la base son TINYINT sin signo. */
    public static final int LADO_MAXIMO_KM = 255;

    public static final double KM_POR_ARISTA = 1.0;

    /** Dimensiones de la retícula en un instante; inmutable, para leer ancho y alto de forma coherente. */
    public record Dimensiones(int ancho, int alto) {
        public Dimensiones {
            if (ancho < 1 || ancho > LADO_MAXIMO_KM || alto < 1 || alto > LADO_MAXIMO_KM) {
                throw new IllegalArgumentException("Cada lado del mapa debe medir entre 1 y "
                        + LADO_MAXIMO_KM + " km y se pidió " + ancho + " × " + alto + ".");
            }
        }

        public boolean contiene(int x, int y) {
            return x >= 0 && x <= ancho && y >= 0 && y <= alto;
        }

        public boolean esEsquina(int x, int y) {
            return (x == 0 || x == ancho) && (y == 0 || y == alto);
        }

        /** Ver {@link Ciudad#permiteArista}; aquí con las dimensiones explícitas. */
        public boolean permiteArista(int ax, int ay, int bx, int by) {
            boolean sobreMarco = (ax == bx && (ax == 0 || ax == ancho))
                    || (ay == by && (ay == 0 || ay == alto));
            return !sobreMarco || esEsquina(ax, ay) || esEsquina(bx, by);
        }
    }

    /**
     * Dimensiones en uso. Valen lo del caso (70 × 50) salvo que el backend las lea de la base
     * (parámetro del mapa) o que se indiquen con las propiedades del sistema
     * {@code paqrap.mapa.ancho_km} y {@code paqrap.mapa.alto_km}.
     *
     * Se pueden cambiar en caliente con {@link #establecer}: no hace falta reiniciar. Quien
     * necesite una vista coherente de ancho y alto (un recorrido completo sobre la retícula) debe
     * tomar {@link #dimensiones()} una sola vez y usar ese valor hasta terminar.
     */
    private static volatile Dimensiones actual = new Dimensiones(
            lado("paqrap.mapa.ancho_km", ANCHO_POR_DEFECTO_KM),
            lado("paqrap.mapa.alto_km", ALTO_POR_DEFECTO_KM));
    /** Sube cada vez que cambian las dimensiones, para que los cachés de recorridos se invaliden. */
    private static volatile int version;

    private Ciudad() {
    }

    public static Dimensiones dimensiones() {
        return actual;
    }

    public static int anchoKm() {
        return actual.ancho();
    }

    public static int altoKm() {
        return actual.alto();
    }

    public static int version() {
        return version;
    }

    /** Cambia las dimensiones de inmediato. Devuelve verdadero si hubo un cambio. */
    public static synchronized boolean establecer(int ancho, int alto) {
        Dimensiones nueva = new Dimensiones(ancho, alto);
        if (nueva.equals(actual)) {
            return false;
        }
        actual = nueva;
        version++;
        return true;
    }

    /** Vuelve al mapa del caso, 70 × 50. */
    public static boolean restablecer() {
        return establecer(ANCHO_POR_DEFECTO_KM, ALTO_POR_DEFECTO_KM);
    }

    private static int lado(String propiedad, int porDefecto) {
        String texto = System.getProperty(propiedad);
        if (texto == null || texto.isBlank()) return porDefecto;
        try {
            int valor = Integer.parseInt(texto.trim());
            if (valor >= 1 && valor <= LADO_MAXIMO_KM) return valor;
        } catch (NumberFormatException ignorada) {
            // se informa abajo
        }
        throw new IllegalStateException("La propiedad " + propiedad + " debe ser un entero entre 1 y "
                + LADO_MAXIMO_KM + " y vale «" + texto + "».");
    }

    public static boolean contiene(int x, int y) {
        return actual.contiene(x, y);
    }

    public static boolean esEsquina(Ubicacion nodo) {
        return actual.esEsquina(nodo.x(), nodo.y());
    }

    /** El marco no es una calle de tránsito. Solo se accede a él para atender un extremo.
     * Una esquina necesita una arista de acceso; nunca se expande como nodo intermedio.
     */
    public static boolean permiteArista(Ubicacion a, Ubicacion b) {
        return actual.permiteArista(a.x(), a.y(), b.x(), b.y());
    }

    /** Mayor distancia posible entre dos nodos, útil para acotar vecindarios. */
    public static double distanciaMaximaKm() {
        Dimensiones d = actual;
        return (d.ancho() + d.alto()) * KM_POR_ARISTA;
    }
}
