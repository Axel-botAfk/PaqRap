import { api } from './services/api.js';
import { configurarAverias } from './averias.js';
import { publicarDimensiones } from './dimensionesMapa.js';
import { normalizarUmbrales, leerUmbrales } from './umbrales.js';

/**
 * Parámetros del sistema que antes estaban fijos en el código (B01, B06 a B09): dimensiones del
 * mapa, rangos del semáforo y atributos de las averías. El servidor los guarda en la base; aquí
 * están las conversiones entre su forma JSON y la que usa la interfaz, y la consulta inicial que
 * `main.jsx` hace una sola vez antes de cargar la aplicación.
 */

const ESPERA_INICIAL_MS = 4000;
/** Cada cuánto se vuelve a preguntar al servidor, por si otra pantalla cambió los parámetros. */
export const SINCRONIZACION_MS = 15000;

/** Cortes del semáforo del servidor -> forma de `umbrales.js` ({carga:{baja,intermedia}, stock:{...}}). */
export function umbralesDeServidor(semaforo) {
  const de = tipo => (semaforo || []).find(fila => fila?.tipo === tipo);
  const carga = de('CARGA');
  const stock = de('STOCK');
  return normalizarUmbrales({
    carga: carga ? { baja: carga.corteBajo, intermedia: carga.corteAlto } : null,
    stock: stock ? { critico: stock.corteBajo, advertencia: stock.corteAlto } : null
  });
}

/** Forma de `umbrales.js` -> filas del servidor, una por indicador. */
export function umbralesParaServidor(umbrales) {
  const n = normalizarUmbrales(umbrales);
  return [
    { tipo: 'CARGA', corteBajo: n.carga.baja, corteAlto: n.carga.intermedia },
    { tipo: 'STOCK', corteBajo: n.stock.critico, corteAlto: n.stock.advertencia }
  ];
}

/** Las dimensiones que el servidor tiene aplicadas en este momento (el mapa se cambia en caliente). */
export function dimensionesEnUso(parametros) {
  return { ancho: parametros?.mapa?.enUsoAnchoKm, alto: parametros?.mapa?.enUsoAltoKm };
}

/** Vuelca las averías del servidor al módulo que dibuja el mapa. */
export function aplicarAverias(parametros) {
  configurarAverias(parametros?.averias);
}

/**
 * Aplica lo que informa el servidor: las averías y, si trae un mapa válido, sus dimensiones. Si
 * cambiaron, el mapa se vuelve a dibujar de inmediato. Devuelve verdadero cuando cambió el mapa.
 */
export function aplicarParametros(parametros) {
  aplicarAverias(parametros);
  const { ancho, alto } = dimensionesEnUso(parametros);
  if (!Number.isInteger(ancho) || !Number.isInteger(alto)) return false;
  return publicarDimensiones({ ancho, alto });
}

/** Cortes con los que arranca la pantalla: los de la base si hay base, y si no, los del navegador. */
export function umbralesIniciales(parametros) {
  return parametros?.editable ? umbralesDeServidor(parametros.semaforo) : leerUmbrales();
}

/**
 * Consulta los parámetros antes de pintar nada. Nunca falla: sin servidor (o tras unos segundos)
 * la aplicación arranca con los valores del caso. Devuelve lo consultado, o null.
 */
export async function precargarParametros(consultar = api.parametros, espera = ESPERA_INICIAL_MS) {
  let reloj;
  try {
    const limite = new Promise((_, rechazar) => { reloj = setTimeout(() => rechazar(new Error('tiempo')), espera); });
    const parametros = await Promise.race([consultar(), limite]);
    if (!parametros || typeof parametros !== 'object') return null;
    aplicarParametros(parametros);
    globalThis.__PAQRAP_PARAMETROS__ = parametros;
    return parametros;
  } catch {
    return null;
  } finally {
    clearTimeout(reloj);
  }
}

/**
 * Vuelve a leer los parámetros cada cierto tiempo y los aplica, de modo que un cambio hecho desde
 * otra ventana (el mapa, las averías) también llega a esta sin recargar. Devuelve la función que
 * lo detiene. Un fallo de red se ignora: se reintenta en el siguiente turno.
 */
export function sincronizarParametros(aplicar, consultar = api.parametros, cadaMs = SINCRONIZACION_MS) {
  let vigente = true;
  const turno = async () => {
    try {
      const parametros = await consultar();
      if (vigente && parametros && typeof parametros === 'object') aplicar(parametros);
    } catch { /* sin servidor: se reintenta */ }
  };
  const reloj = setInterval(turno, cadaMs);
  return () => { vigente = false; clearInterval(reloj); };
}

export const parametrosPrecargados = () => globalThis.__PAQRAP_PARAMETROS__ || null;

/** Validaciones del formulario, las mismas que aplica el servidor (que tiene la última palabra). */
export function errorDeMapa(ancho, alto, minimo = { ancho: 1, alto: 1 }, maximo = 255) {
  const lado = valor => Number.isInteger(valor) && valor >= 1 && valor <= maximo;
  if (!lado(ancho) || !lado(alto)) return `Cada lado debe ser un número entero entre 1 y ${maximo} km.`;
  if (ancho < minimo.ancho || alto < minimo.alto) {
    return `Hay datos cargados hasta ${minimo.ancho} × ${minimo.alto} km; el mapa no puede ser menor.`;
  }
  return '';
}

export function errorDeAveria(datos, usaTaller) {
  const entero = valor => Number.isInteger(valor);
  if (!entero(datos.permanenciaMinutos) || datos.permanenciaMinutos < 1 || datos.permanenciaMinutos > 10080) {
    return 'La permanencia debe ser un número entero de minutos entre 1 y 10 080 (7 días).';
  }
  if (usaTaller) {
    if (!entero(datos.diasTaller) || datos.diasTaller < 1 || datos.diasTaller > 30) {
      return 'Los días de taller deben estar entre 1 y 30.';
    }
    if (!entero(datos.horaReingreso) || datos.horaReingreso < 0 || datos.horaReingreso > 23) {
      return 'La hora de reingreso debe estar entre 0 y 23.';
    }
  }
  return '';
}
