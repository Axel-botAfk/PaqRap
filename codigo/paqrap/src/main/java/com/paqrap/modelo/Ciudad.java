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
    public static final int ANCHO_KM = 70;
    public static final int ALTO_KM = 50;
    public static final double KM_POR_ARISTA = 1.0;

    private Ciudad() {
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
