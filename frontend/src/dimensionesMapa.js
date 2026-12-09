/**
 * Dimensiones de la retícula del mapa (B01).
 *
 * Antes eran dos literales en `mapa.js` (70 y 50). Ahora las define el servidor, que las guarda en
 * la base: `main.jsx` las consulta una sola vez, antes de cargar la aplicación, y las deja en
 * `globalThis.__PAQRAP_MAPA__`. `mapa.js` las lee al evaluarse, así que todo el dibujo (grilla,
 * encuadre, validaciones de pedidos y bloqueos) usa el mismo mapa que el planificador.
 *
 * Si el servidor no responde, o no usa base de datos, se conserva el mapa del caso.
 */
export const MAPA_POR_OMISION = Object.freeze({ ancho: 70, alto: 50 });
export const LADO_MAXIMO = 255;

const lado = valor => Number.isInteger(valor) && valor >= 1 && valor <= LADO_MAXIMO;

/** Un par válido {ancho, alto}, o el del caso: nunca se dibuja una retícula imposible. */
export function dimensionesDe(origen) {
  const ancho = Number(origen?.ancho);
  const alto = Number(origen?.alto);
  return lado(ancho) && lado(alto) ? { ancho, alto } : { ...MAPA_POR_OMISION };
}

export const dimensionesIniciales = () => dimensionesDe(globalThis.__PAQRAP_MAPA__);

export function publicarDimensiones(origen) {
  globalThis.__PAQRAP_MAPA__ = dimensionesDe(origen);
}
