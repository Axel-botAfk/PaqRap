import { useSyncExternalStore } from 'react';
import { dimensionesActuales, suscribirDimensiones } from './dimensionesMapa.js';

/**
 * {ancho, alto} del mapa en este momento. El componente que lo usa se vuelve a pintar en cuanto
 * cambian las dimensiones (por ejemplo al guardarlas en Parámetros), sin recargar la página.
 */
export const useDimensionesMapa = () => useSyncExternalStore(suscribirDimensiones, dimensionesActuales);
