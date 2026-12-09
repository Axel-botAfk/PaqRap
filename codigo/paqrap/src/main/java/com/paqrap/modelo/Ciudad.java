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

    /**
     * Dimensiones en uso. Valen lo del caso salvo que el arranque del backend las lea de la base
     * (parámetro del mapa) y las deje en las propiedades del sistema {@code paqrap.mapa.ancho_km}
     * y {@code paqrap.mapa.alto_km}. Se fijan una sola vez al cargar la clase: cambiar el mapa
     * exige reiniciar el servidor, para que ninguna corrida vea dos retículas distintas.
     */
    public static final int ANCHO_KM = lado("paqrap.mapa.ancho_km", ANCHO_POR_DEFECTO_KM);
    public static final int ALTO_KM = lado("paqrap.mapa.alto_km", ALTO_POR_DEFECTO_KM);
    public static final double KM_POR_ARISTA = 1.0;

    private Ciudad() {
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
        return x >= 0 && x <= ANCHO_KM && y >= 0 && y <= ALTO_KM;
    }

    public static boolean esEsquina(Ubicacion nodo) {
        return (nodo.x() == 0 || nodo.x() == ANCHO_KM)
                && (nodo.y() == 0 || nodo.y() == ALTO_KM);
    }

    /** El marco no es una calle de tránsito. Solo se accede a él para atender un extremo.
     * Una esquina necesita una arista de acceso; nunca se expande como nodo intermedio.
     */
    public static boolean permiteArista(Ubicacion a, Ubicacion b) {
        boolean sobreMarco = (a.x() == b.x() && (a.x() == 0 || a.x() == ANCHO_KM))
                || (a.y() == b.y() && (a.y() == 0 || a.y() == ALTO_KM));
        return !sobreMarco || esEsquina(a) || esEsquina(b);
    }

    /** Mayor distancia posible entre dos nodos, útil para acotar vecindarios. */
    public static double distanciaMaximaKm() {
        return (ANCHO_KM + ALTO_KM) * KM_POR_ARISTA;
    }
}
