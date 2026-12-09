package com.paqrap.modelo;

import java.util.EnumMap;
import java.util.Map;
import java.util.Objects;

/**
 * Reglas vigentes de cada tipo de avería. Arranca con los valores del caso ({@link
 * TipoAveria#porDefecto()}) y el backend la reemplaza con lo guardado en la base cuando levanta,
 * y cada vez que alguien edita los parámetros desde la pantalla.
 *
 * Es estado compartido de toda la JVM, igual que {@link ConfiguracionFlota}. Las lecturas no
 * bloquean: se publica una copia nueva del mapa en cada cambio.
 */
public final class ConfiguracionAverias {
    private static volatile Map<TipoAveria, ReglaAveria> vigentes = valoresDelCaso();

    private ConfiguracionAverias() {
    }

    public static ReglaAveria vigente(TipoAveria tipo) {
        return vigentes.get(Objects.requireNonNull(tipo, "El tipo de avería es obligatorio."));
    }

    public static synchronized void establecer(TipoAveria tipo, ReglaAveria regla) {
        Objects.requireNonNull(tipo, "El tipo de avería es obligatorio.");
        Objects.requireNonNull(regla, "La regla es obligatoria.");
        validar(tipo, regla);
        Map<TipoAveria, ReglaAveria> copia = new EnumMap<>(vigentes);
        copia.put(tipo, normalizar(tipo, regla));
        vigentes = copia;
    }

    /** Vuelve a los valores del caso (los mismos que la base guarda como "por defecto"). */
    public static synchronized void restablecer() {
        vigentes = valoresDelCaso();
    }

    /** Comprueba lo que depende del tipo; el rango de cada campo ya lo valida {@link ReglaAveria}. */
    public static void validar(TipoAveria tipo, ReglaAveria regla) {
        if (tipo.usaTaller() && regla.diasTaller() < 1) {
            throw new IllegalArgumentException(
                    "La avería con taller necesita al menos 1 día de taller.");
        }
    }

    private static ReglaAveria normalizar(TipoAveria tipo, ReglaAveria regla) {
        // Los tipos sin taller no usan días ni hora: se guardan en 0 para no dejar basura.
        return tipo.usaTaller() ? regla : new ReglaAveria(regla.permanencia(), regla.regresaAlCentral());
    }

    private static Map<TipoAveria, ReglaAveria> valoresDelCaso() {
        Map<TipoAveria, ReglaAveria> mapa = new EnumMap<>(TipoAveria.class);
        for (TipoAveria tipo : TipoAveria.values()) mapa.put(tipo, tipo.porDefecto());
        return mapa;
    }
}
