import { aMs } from './reloj.js';

/**
 * Las averías vistas desde el mapa (D10 a D13).
 *
 * El caso define dos tiempos por tipo y conviene no confundirlos: la *permanencia en el lugar*
 * —la ventana en que la unidad sigue donde se averió y se le puede trasvasar la carga— y el
 * *reingreso*, que depende de turnos y lo resuelve el backend. El mapa solo necesita el primero:
 * mientras dura, la avería se dibuja en el nodo; después la unidad queda fuera de servicio y se
 * marca atenuada mientras el corte la siga informando como AVERIADO.
 */
/**
 * Los atributos de cada tipo (permanencia y si regresa al central) son parámetros del sistema
 * (B07 a B09): el servidor los guarda en la base y `configurarAverias` los vuelca aquí. Los
 * valores iniciales son los del caso, de modo que sin servidor todo se ve igual que siempre.
 * Los dos objetos exportados se actualizan en su sitio para que quien ya los importó vea el cambio.
 */
const REGLAS_DEL_CASO = Object.freeze({
  TIPO_1: Object.freeze({ permanenciaMinutos: 120, regresaAlCentral: false }),
  TIPO_2: Object.freeze({ permanenciaMinutos: 240, regresaAlCentral: true }),
  TIPO_3: Object.freeze({ permanenciaMinutos: 240, regresaAlCentral: true })
});
const NOMBRE_DEL_TIPO = { TIPO_1: 'tipo 1', TIPO_2: 'tipo 2', TIPO_3: 'tipo 3' };

export const PERMANENCIA_HORAS = {};
export const ETIQUETAS_AVERIA = {};

/** «2 h», «1 h 30 min», «45 min». */
export function duracionTexto(minutos) {
  const total = Math.max(0, Math.round(Number(minutos) || 0));
  const horas = Math.floor(total / 60);
  const resto = total % 60;
  if (horas === 0) return `${resto} min`;
  return resto === 0 ? `${horas} h` : `${horas} h ${resto} min`;
}

/** Texto de la leyenda del mapa para un tipo, con la regla que tenga en ese momento. */
export function etiquetaDeAveria(tipo, regla = REGLAS_DEL_CASO[tipo]) {
  const duracion = duracionTexto(regla.permanenciaMinutos);
  const que = tipo === 'TIPO_3' ? 'mantenimiento prolongado'
    : regla.regresaAlCentral ? 'vuelve al central' : 'reparación en sitio';
  const detalle = tipo === 'TIPO_1' && !regla.regresaAlCentral ? duracion : `${duracion} en el lugar`;
  return `Avería ${NOMBRE_DEL_TIPO[tipo]} · ${que} (${detalle})`;
}

/**
 * Aplica las reglas que informó el servidor ({codigo, permanenciaMinutos, regresaAlCentral}). Lo
 * que falta o no es válido se queda con el valor del caso.
 */
export function configurarAverias(lista) {
  for (const tipo of Object.keys(REGLAS_DEL_CASO)) {
    const fila = (lista || []).find(item => item?.codigo === tipo);
    const minutos = Number(fila?.permanenciaMinutos);
    const regla = Number.isFinite(minutos) && minutos >= 1
      ? { permanenciaMinutos: minutos, regresaAlCentral: Boolean(fila.regresaAlCentral) }
      : REGLAS_DEL_CASO[tipo];
    PERMANENCIA_HORAS[tipo] = regla.permanenciaMinutos / 60;
    ETIQUETAS_AVERIA[tipo] = etiquetaDeAveria(tipo, regla);
  }
}

configurarAverias(null);

const HORA_MS = 3600000;

/**
 * La avería que corresponde mostrar para cada unidad en el instante dado: la última registrada
 * hasta ese momento, con la fase en que está. Sin instante válido no se afirma ninguna.
 */
export function averiasEn(averias, instante) {
  const momento = aMs(instante);
  const vigentes = new Map();
  if (!Number.isFinite(momento)) return vigentes;
  for (const averia of averias || []) {
    const inicio = aMs(averia?.instante);
    if (!averia?.unidadId || !Number.isFinite(inicio) || inicio > momento) continue;
    if (averia.estado === 'NO_APLICADA' || averia.estado === 'REGISTRADA') continue;
    const permanencia = PERMANENCIA_HORAS[averia.tipo];
    if (!Number.isFinite(permanencia)) continue;
    const fin = inicio + permanencia * HORA_MS;
    const anterior = vigentes.get(averia.unidadId);
    if (anterior && anterior.inicio >= inicio) continue;
    vigentes.set(averia.unidadId, { tipo: averia.tipo, inicio, fin,
      fase: momento < fin ? 'en-sitio' : 'fuera' });
  }
  return vigentes;
}

/** Lo que se dibuja sobre el ícono: solo los tipos con permanencia en curso en el instante. */
export function averiaDeGrupo(grupo, vigentes) {
  for (const vehiculo of grupo) {
    const averia = vigentes.get(vehiculo?.id);
    if (averia?.fase === 'en-sitio') return averia;
  }
  return null;
}
