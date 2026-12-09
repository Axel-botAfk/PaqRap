/**
 * Dimensiones de la retícula del mapa (B01).
 *
 * Las define el servidor, que las guarda en la base y las cambia en caliente: no hace falta
 * reiniciar nada. `main.jsx` las consulta antes de cargar la aplicación y las deja aquí; después,
 * cada vez que se guardan en la pantalla Parámetros (o que el servidor informa otras al
 * sincronizar) se llama a `publicarDimensiones`, que avisa a quien se haya suscrito. `mapa.js`
 * actualiza sus valores y los componentes que dibujan el mapa se vuelven a pintar con
 * `useDimensionesMapa`, así que la grilla, el encuadre y las validaciones cambian al instante.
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

let actual = dimensionesIniciales();
const oyentes = new Set();

/** Las dimensiones vigentes. Devuelve el mismo objeto mientras no cambien (apto para useSyncExternalStore). */
export const dimensionesActuales = () => actual;

/** Avisa de cada cambio de dimensiones; devuelve la función que cancela la suscripción. */
export function suscribirDimensiones(oyente) {
  oyentes.add(oyente);
  return () => oyentes.delete(oyente);
}

/** Fija las dimensiones y avisa si cambiaron. Un par inválido deja el mapa del caso. */
export function publicarDimensiones(origen) {
  const nuevas = dimensionesDe(origen);
  globalThis.__PAQRAP_MAPA__ = nuevas;
  if (nuevas.ancho === actual.ancho && nuevas.alto === actual.alto) return false;
  actual = nuevas;
  for (const oyente of [...oyentes]) oyente(nuevas);
  return true;
}
