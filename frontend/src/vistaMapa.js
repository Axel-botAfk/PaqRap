import { ANCHO, ALTO } from './mapa.js';

export const SEPARACION_MARCO = 20;
export const MARGEN_CIUDAD = 34;
/** Marco que rodea la ciudad con el tamaño vigente del mapa. */
export const marcoExterior = () => ({ x: -SEPARACION_MARCO, y: -SEPARACION_MARCO,
  ancho: ANCHO * 10 + 2 * SEPARACION_MARCO, alto: ALTO * 10 + 2 * SEPARACION_MARCO });
/** Encuadre que muestra la ciudad completa con el tamaño vigente del mapa. */
export const vistaCiudad = () => ({ cx: ANCHO * 5, cy: ALTO * 5, z: 1 });

/** El encuadre inicial conserva los cuatro extremos y un margen para sus marcadores. */
export function encuadreCiudad({ cx, cy, z }) {
  const anchoTotal = ANCHO * 10 + 2 * MARGEN_CIUDAD;
  const altoTotal = ALTO * 10 + 2 * MARGEN_CIUDAD;
  const ancho = anchoTotal / z, alto = altoTotal / z;
  const limitar = (v, min, max) => Math.max(min, Math.min(max, v));
  const centroX = limitar(cx, -MARGEN_CIUDAD + ancho / 2, ANCHO * 10 + MARGEN_CIUDAD - ancho / 2);
  const centroY = limitar(cy, -MARGEN_CIUDAD + alto / 2, ALTO * 10 + MARGEN_CIUDAD - alto / 2);
  return { ancho, alto, cx: centroX, cy: centroY, x: centroX - ancho / 2, y: centroY - alto / 2 };
}
