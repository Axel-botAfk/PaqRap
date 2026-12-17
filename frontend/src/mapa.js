import { pausasEntre, progresoSinPausas } from './refrigerio.js';
import { aMs as msOperacion } from './reloj.js';
import { dimensionesActuales, suscribirDimensiones } from './dimensionesMapa.js';
// Retícula con aristas de 1 km y sin diagonales. El caso usa nodos 0..70 y 0..50; el tamaño real
// es un parámetro del sistema (B01) que se puede cambiar en caliente. ANCHO y ALTO son enlaces
// vivos de módulo: quien los lea después de un cambio ve los valores nuevos.
export let ANCHO = dimensionesActuales().ancho;
export let ALTO = dimensionesActuales().alto;
let COLUMNAS = ANCHO + 1;
let TOTAL = COLUMNAS * (ALTO + 1);
suscribirDimensiones(({ ancho, alto }) => {
  ANCHO = ancho;
  ALTO = alto;
  COLUMNAS = ANCHO + 1;
  TOTAL = COLUMNAS * (ALTO + 1);
});
/** Proyección de los nodos de la API al lienzo SVG (origen visual arriba a la izquierda). */
export const xEnMapa = valor => Math.max(0, Math.min(ANCHO * 10, (valor ?? 0) * 10));
export const yEnMapa = valor => Math.max(0, Math.min(ALTO * 10, (ALTO - (valor ?? 0)) * 10));

/** Los pictogramas miran originalmente a la derecha; el eje Y del SVG va hacia abajo. */
export function anguloMovimiento(origen, destino) {
  if (!origen || !destino) return null;
  const dx = destino.x - origen.x;
  const dy = origen.y - destino.y;
  if (!Number.isFinite(dx) || !Number.isFinite(dy) || (dx === 0 && dy === 0)) return null;
  return Math.atan2(dy, dx) * 180 / Math.PI;
}

export const giroMasCorto = (desde, hasta) => ((hasta - desde + 540) % 360) - 180;

/**
 * Las motos y las bicicletas se dibujan de perfil: girarlas como al auto, que se ve desde
 * arriba, las deja con las ruedas hacia arriba cuando avanzan a la izquierda (y a mitad de la
 * vuelta al cambiar de sentido). En lugar de eso se reflejan cuando el frente apunta a la
 * izquierda. `angulo` es el giro aplicado al ícono con el frente hacia arriba (rumbo + 90),
 * así que el frente va a la izquierda cuando su seno es negativo. Yendo en vertical, no hay
 * arriba ni abajo que cuidar y se conserva el reflejo anterior, para que no parpadee.
 */
export function espejoDePerfil(angulo, anterior = 1) {
  const seno = Math.sin(angulo * Math.PI / 180);
  if (!Number.isFinite(seno) || Math.abs(seno) < 1e-9) return anterior === -1 ? -1 : 1;
  return seno > 0 ? 1 : -1;
}

/** Transformación SVG del ícono: el reflejo va en el marco del dibujo, antes del giro. */
export const transformacionDeGiro = (angulo, espejo = 1) =>
  espejo === -1 ? `rotate(${angulo}) scale(-1 1)` : `rotate(${angulo})`;

/** Orientación cronológica en los cortes de la API, independiente del sentido de reproducción. */
export function orientacionEnFotogramas(fotogramas, indiceActual, vehiculoId) {
  const actual = fotogramas[indiceActual]?.vehiculos?.find(v => v.id === vehiculoId)?.ubicacion;
  if (!actual) return null;
  for (let i = indiceActual - 1; i >= 0; i--) {
    const anterior = fotogramas[i]?.vehiculos?.find(v => v.id === vehiculoId)?.ubicacion;
    const angulo = anguloMovimiento(anterior, actual);
    if (angulo !== null) return angulo;
  }
  return null;
}

/** El historial usa el corte elegido; en vivo nunca toma una instantánea futura. */
export function fotogramaObservadoEn(fotogramas, indice, ejecucion, enVivo, instante, aMs) {
  const tiempo = aMs(instante);
  if (!enVivo) return fotogramas[indice]
    ?? (ejecucion ? { reloj: ejecucion.reloj, vehiculos: ejecucion.vehiculos } : null);
  const corte = [...fotogramas].reverse().find(f => aMs(f.reloj) <= tiempo);
  const tiempoActual = aMs(ejecucion?.reloj);
  if (Number.isFinite(tiempoActual) && tiempoActual <= tiempo
      && (!corte || tiempoActual >= aMs(corte.reloj))) {
    return { reloj: ejecucion.reloj, vehiculos: ejecucion.vehiculos ?? [] };
  }
  return corte ?? null;
}

export function vehiculosObservadosEn(fotogramas, indice, ejecucion, enVivo, instante, aMs) {
  return fotogramaObservadoEn(fotogramas, indice, ejecucion, enVivo, instante, aMs)?.vehiculos ?? [];
}
// Igual orden de vecinos que EnrutadorBloqueos: izquierda, derecha, abajo, arriba.
const DIRECCIONES = [[-1, 0], [1, 0], [0, -1], [0, 1]];

function valido(punto) {
  return punto && Number.isInteger(punto.x) && Number.isInteger(punto.y)
    && punto.x >= 0 && punto.x <= ANCHO && punto.y >= 0 && punto.y <= ALTO;
}

const indice = punto => punto.y * COLUMNAS + punto.x;
const esEsquina = p => (p.x === 0 || p.x === ANCHO) && (p.y === 0 || p.y === ALTO);
const permiteArista = (a, b) => !((a.x === b.x && (a.x === 0 || a.x === ANCHO))
  || (a.y === b.y && (a.y === 0 || a.y === ALTO))) || esEsquina(a) || esEsquina(b);

// Camino visual del plan vigente. Los bloqueos se evalúan en la instantánea mostrada;
// no representa el itinerario histórico ni sustituye la evaluación temporal del motor.
export function caminoEnGrilla(origen, destino, bloqueados = new Set()) {
  if (!valido(origen) || !valido(destino)) return [];
  const inicio = indice(origen);
  const fin = indice(destino);
  if (inicio === fin) return [origen];

  const anterior = new Int32Array(TOTAL).fill(-1);
  const cola = new Int32Array(TOTAL);
  let primero = 0;
  let ultimo = 0;
  cola[ultimo++] = inicio;
  anterior[inicio] = inicio;

  while (primero < ultimo && anterior[fin] === -1) {
    const actual = cola[primero++];
    const x = actual % COLUMNAS;
    const y = Math.floor(actual / COLUMNAS);
    for (const [dx, dy] of DIRECCIONES) {
      const siguiente = { x: x + dx, y: y + dy };
      if (!valido(siguiente) || !permiteArista({ x, y }, siguiente)) continue;
      const posicion = indice(siguiente);
      if (anterior[posicion] !== -1) continue;
      anterior[posicion] = actual;
      // Un nodo cerrado puede ser destino, pero no se atraviesa.
      if (!esEsquina(siguiente) && !bloqueados.has(posicion)) cola[ultimo++] = posicion;
    }
  }

  if (anterior[fin] === -1) return [];
  const camino = [];
  for (let actual = fin; actual !== inicio; actual = anterior[actual]) {
    camino.push({ x: actual % COLUMNAS, y: Math.floor(actual / COLUMNAS) });
  }
  camino.push(origen);
  return camino.reverse();
}

export function nodosBloqueados(bloqueos) {
  return new Set(bloqueos.flatMap(b => b.nodos || []).filter(valido).map(indice));
}

export function tramosDeRuta(ruta, bloqueados) {
  const destinos = (ruta.paradas || []).map(p => p.destino);
  const tramos = [];
  let origen = ruta.origen;
  for (const destino of destinos) {
    const tramo = caminoEnGrilla(origen, destino, bloqueados);
    if (tramo.length > 1) tramos.push(tramo);
    origen = destino;
  }
  return tramos;
}

/** Última versión del plan conocida al instante reproducido (cadenas ISO locales). */
export function planVigenteEn(planes, instante) {
  if (!instante) return null;
  let vigente = null;
  for (const plan of planes) {
    if (plan.reloj > instante) break;
    vigente = plan;
  }
  return vigente;
}

// Transición visual entre dos posiciones observadas. Los nodos intermedios son
// esquemáticos; el servidor solo confirma los extremos al cierre de cada salto.
export function posicionVisual(origen, destino, progreso, bloqueados = new Set()) {
  if (!valido(destino)) return origen;
  if (!valido(origen)) return destino;
  return posicionEnCamino(caminoEnGrilla(origen, destino, bloqueados),
    origen, destino, progreso);
}

export function posicionEnCamino(camino, origen, destino, progreso) {
  if (!camino.length) return progreso >= 1 ? destino : origen;
  const paso = Math.min(camino.length - 1,
    Math.floor(Math.max(0, Math.min(1, progreso)) * (camino.length - 1)));
  return camino[paso];
}

/**
 * Misma marcha que `posicionEnCamino`, pero sin saltar de nodo en nodo: entre dos nodos
 * consecutivos la posición se reparte de forma lineal. Siempre cae sobre una arista del camino
 * (una coordenada entera) y coincide con el nodo exacto cuando el progreso lo alcanza. Es para
 * dibujar; la lógica de rutas, tooltips y trazos sigue usando el nodo entero.
 */
export function posicionContinuaEnCamino(camino, origen, destino, progreso) {
  if (camino.length < 2) return posicionEnCamino(camino, origen, destino, progreso);
  const recorrido = Math.max(0, Math.min(1, progreso)) * (camino.length - 1);
  const arista = Math.min(camino.length - 2, Math.floor(recorrido));
  const fraccion = recorrido - arista;
  const desde = camino[arista];
  const hasta = camino[arista + 1];
  return { x: desde.x + (hasta.x - desde.x) * fraccion, y: desde.y + (hasta.y - desde.y) * fraccion };
}

// Recorridos de la ventana (hitos con hora, informados por el simulador) listos para
// interpolar: el camino de cada tramo se calcula una vez, no en cada cuadro.
export function prepararTrayectos(trayectos, aMs, bloqueados = new Set(), horarioRefrigerio = null) {
  return new Map((trayectos || []).map(trayecto => {
    const pasos = trayecto.pasos.map(paso => ({ ...paso, ms: aMs(paso.instante) }));
    const tramos = [];
    for (let i = 1; i < pasos.length; i++) {
      const origen = pasos[i - 1];
      const destino = pasos[i];
      tramos.push({ origen, destino, pausas: pausasEntre(origen.ms, destino.ms,
        horarioRefrigerio instanceof Map ? horarioRefrigerio.get(trayecto.vehiculoId) : horarioRefrigerio),
        camino: caminoEnGrilla(origen.ubicacion, destino.ubicacion, bloqueados) });
    }
    return [trayecto.vehiculoId, { pasos, tramos }];
  }));
}

/**
 * Trazo de cada ruta en vivo, hecho con los mismos caminos por los que se mueve la unidad: lo
 * que recorre en la ventana y, desde donde queda, las paradas que le faltan. Así la unidad va
 * siempre encima de su línea. Las rutas de una unidad sin recorrido se trazan desde su almacén.
 */
export function trazosConRecorrido(rutas, preparados, bloqueados = new Set()) {
  const porVehiculo = new Map();
  for (const ruta of rutas) {
    if (!porVehiculo.has(ruta.vehiculoId)) porVehiculo.set(ruta.vehiculoId, []);
    porVehiculo.get(ruta.vehiculoId).push(ruta);
  }
  const tramosObservados = new Map(rutas.map(ruta => [ruta.id, []]));
  for (const [vehiculoId, rutasDeUnidad] of porVehiculo) {
    const preparado = preparados?.get(vehiculoId);
    if (!preparado) continue;
    const rutaDePedido = new Map(rutasDeUnidad.flatMap(ruta =>
      (ruta.paradas || []).map(parada => [parada.id, ruta])));
    const entregas = preparado.tramos.flatMap((tramo, indice) =>
      tramo.destino.hito === 'ENTREGA' && rutaDePedido.has(tramo.destino.pedidoId)
        ? [{ indice, ruta: rutaDePedido.get(tramo.destino.pedidoId) }] : []);
    let ultimaRuta = rutasDeUnidad[0];
    for (let indice = 0; indice < preparado.tramos.length; indice++) {
      const tramo = preparado.tramos[indice];
      // El regreso al almacén se dibuja aparte y no pertenece a la ruta de entregas.
      if (tramo.origen.hito === 'INICIO_RETORNO') continue;
      const ruta = entregas.find(entrega => entrega.indice >= indice)?.ruta || ultimaRuta;
      ultimaRuta = ruta;
      if (tramo.camino.length > 1) tramosObservados.get(ruta.id).push({
        camino: tramo.camino, origenMs: tramo.origen.ms, destinoMs: tramo.destino.ms, pausas: tramo.pausas
      });
    }
  }
  return rutas.map(ruta => {
    const preparado = preparados?.get(ruta.vehiculoId);
    if (!preparado?.pasos.length) {
      const tramos = tramosDeRuta(ruta, bloqueados);
      return { ruta, tramos, detalles: tramos.map(camino => ({ camino })) };
    }
    const entregados = new Set(preparado.pasos
      .filter(paso => paso.hito === 'ENTREGA' && paso.pedidoId).map(paso => paso.pedidoId));
    const paradas = ruta.paradas || [];
    const detalles = [...tramosObservados.get(ruta.id)];
    let origen = detalles.at(-1)?.camino.at(-1) || ruta.origen;
    for (const parada of paradas) {
      if (entregados.has(parada.id)) continue;
      const tramo = caminoEnGrilla(origen, parada.destino, bloqueados);
      if (tramo.length > 1) detalles.push({ camino: tramo });
      origen = parada.destino;
    }
    return { ruta, tramos: detalles.map(detalle => detalle.camino), detalles };
  });
}

/** Regresos publicados que están en curso en el reloj visible, sin inventar una ruta de pedido. */
export function retornosEnInstante(preparados, instanteMs) {
  const retornos = [];
  if (!Number.isFinite(instanteMs)) return retornos;
  for (const [vehiculoId, preparado] of preparados || []) {
    for (const tramo of preparado.tramos || []) {
      if (tramo.origen.hito !== 'INICIO_RETORNO' || tramo.camino.length < 2
          || instanteMs < tramo.origen.ms || instanteMs >= tramo.destino.ms) continue;
      retornos.push({ vehiculoId, camino: tramo.camino,
        origenMs: tramo.origen.ms, destinoMs: tramo.destino.ms, pausas: tramo.pausas });
    }
  }
  return retornos;
}

/**
 * Divide una polilínea en lo ya recorrido y lo pendiente. El corte cae exactamente donde se dibuja
 * la unidad (la misma cuenta que `posicionContinuaEnCamino`), no en el último nodo que pasó: así lo
 * pendiente arranca bajo el vehículo y no una celda atrás.
 */
export function segmentosEnInstante(detalle, instanteMs) {
  const { camino, origenMs, destinoMs } = detalle;
  if (!Number.isFinite(origenMs) || !Number.isFinite(destinoMs)
      || !Number.isFinite(instanteMs) || instanteMs < origenMs
      || (instanteMs === origenMs && destinoMs > origenMs)) {
    return [{ camino, recorrido: false }];
  }
  const progreso = progresoSinPausas(origenMs, destinoMs, instanteMs, detalle.pausas);
  if (progreso >= 1 || camino.length < 2) return [{ camino, recorrido: true }];
  const avance = Math.max(0, progreso) * (camino.length - 1);
  if (avance <= 0) return [{ camino, recorrido: false }];
  const arista = Math.min(camino.length - 2, Math.floor(avance));
  const fraccion = avance - arista;
  if (fraccion === 0) {
    return [{ camino: camino.slice(0, arista + 1), recorrido: true },
      { camino: camino.slice(arista), recorrido: false }];
  }
  const desde = camino[arista];
  const hasta = camino[arista + 1];
  const punto = { x: desde.x + (hasta.x - desde.x) * fraccion, y: desde.y + (hasta.y - desde.y) * fraccion };
  // `desfase` (km desde el último nodo) permite anclar el patrón discontinuo a la calle: sin él,
  // las rayas avanzarían pegadas a la unidad.
  return [{ camino: [...camino.slice(0, arista + 1), punto], recorrido: true },
    { camino: [punto, ...camino.slice(arista + 1)], recorrido: false,
      desfase: Math.hypot(punto.x - desde.x, punto.y - desde.y) }];
}

/** La ruta termina al concluir cada entrega; algunas no tienen tiempo de acondicionamiento. */
export function rutaFinalizadaEn(ruta, preparado, instanteMs) {
  if (!ruta.paradas?.length || !Number.isFinite(instanteMs)) return false;
  const pasos = preparado?.pasos || [];
  return ruta.paradas.every(parada => {
    const fin = pasos.find(paso => paso.hito === 'FIN_ENTREGA' && paso.pedidoId === parada.id);
    const entrega = fin || pasos.find(paso => paso.hito === 'ENTREGA' && paso.pedidoId === parada.id);
    return entrega && entrega.ms <= instanteMs;
  });
}

/**
 * Posición de la unidad en el instante dado según sus hitos; null si no tiene recorrido.
 * `colocar` decide cómo ubicarla sobre el camino del tramo vigente (por nodo o continua).
 */
function posicionSegunTrayecto(preparado, instanteMs, colocar) {
  if (!preparado?.pasos.length) return null;
  const { pasos, tramos } = preparado;
  if (!(instanteMs > pasos[0].ms)) return pasos[0].ubicacion;
  for (const { origen, destino, camino, pausas } of tramos) {
    if (instanteMs < destino.ms) {
      const progreso = progresoSinPausas(origen.ms, destino.ms, instanteMs, pausas);
      return colocar(camino, origen.ubicacion, destino.ubicacion, progreso);
    }
  }
  return pasos[pasos.length - 1].ubicacion;
}

/** Dónde está la unidad en el instante dado según sus hitos, en el nodo que le corresponde. */
export const posicionEnTrayecto = (preparado, instanteMs) =>
  posicionSegunTrayecto(preparado, instanteMs, posicionEnCamino);

/** Lo mismo, pero deslizándose entre nodos: la posición con la que se dibuja la unidad. */
export const posicionContinuaEnTrayecto = (preparado, instanteMs) =>
  posicionSegunTrayecto(preparado, instanteMs, posicionContinuaEnCamino);

/** Dirección de la arista recorrida en el instante; las esperas conservan la última válida. */
export function orientacionEnTrayecto(preparado, instanteMs) {
  if (!preparado?.pasos.length || !Number.isFinite(instanteMs)) return null;
  if (instanteMs <= preparado.pasos[0].ms) return null;
  let ultima = null;
  for (const { origen, destino, camino, pausas } of preparado.tramos) {
    if (instanteMs < origen.ms) break;
    if (camino.length < 2) continue;
    if (instanteMs >= destino.ms) {
      ultima = anguloMovimiento(camino[camino.length - 2], camino.at(-1)) ?? ultima;
      continue;
    }
    if (instanteMs === origen.ms) return ultima;
    const progreso = progresoSinPausas(origen.ms, destino.ms, instanteMs, pausas);
    const paso = Math.min(camino.length - 2, Math.floor(progreso * (camino.length - 1)));
    return anguloMovimiento(camino[paso], camino[paso + 1]) ?? ultima;
  }
  return ultima;
}

/** Última carga observada en un hito del trayecto, sin tomar eventos futuros. */
export function cargaEnTrayecto(preparado, instanteMs, cargaDelCorte) {
  let carga = cargaDelCorte;
  for (const paso of preparado?.pasos || []) {
    if (paso.ms > instanteMs) break;
    if (Number.isFinite(paso.cargaAbordo)) carga = paso.cargaAbordo;
  }
  return carga;
}

/** Explica paradas válidas sin confundir producto fungible a bordo con pedidos asignados. */
export function actividadDeUnidad(vehiculo, instanteMs, rutas, preparado) {
  if (vehiculo.estado !== 'DISPONIBLE') return null;
  const finAtencion = msOperacion(vehiculo.disponibleDesde);
  if (Number.isFinite(finAtencion) && finAtencion > instanteMs) {
    return { texto: 'Atendiendo entrega', hasta: vehiculo.disponibleDesde };
  }
  for (const tramo of preparado?.tramos || []) {
    if (instanteMs >= tramo.origen.ms && instanteMs < tramo.destino.ms) {
      if (tramo.destino.hito === 'FIN_ENTREGA' && tramo.origen.ubicacion.x === tramo.destino.ubicacion.x
          && tramo.origen.ubicacion.y === tramo.destino.ubicacion.y) {
        return { texto: 'Atendiendo entrega', hasta: tramo.destino.instante };
      }
      if (tramo.camino.length > 1) return { texto: 'En recorrido' };
    }
  }
  const asignada = rutas.some(r => r.vehiculoId === vehiculo.id && r.paradas?.length);
  if (!asignada) return { texto: vehiculo.cargaAbordo > 0 ? 'Con carga, sin entrega asignada' : 'Sin entrega asignada' };
  return { texto: 'Entrega programada' };
}

/**
 * Estado de cada pedido en el instante reproducido, deducido de los hitos del simulador.
 *
 * La API solo distingue PLANIFICADO y NO_ASIGNADO: «en ruta» y «entregado» no existen en
 * PedidoVista, así que se derivan aquí.
 *
 * Entregado: su hito ENTREGA (o FIN_ENTREGA) ya ocurrió, en cualquier plan publicado.
 *
 * En ruta: se mira solo el plan vigente, porque cada replanificación puede mover un pedido a
 * otra unidad o devolverlo a la cola; un «en ruta» de un plan anterior ya no dice nada. Cuenta
 * lo que la unidad lleva encima: las entregas de su trayecto que todavía no ocurren y que no
 * esperan una carga posterior al instante, y las paradas del primer viaje de una unidad que ya
 * salió (los trayectos solo cubren hasta el corte, así que una unidad que sale a las 08:00 con
 * entregas a las 09:30 no informa ningún hito ENTREGA). Los viajes siguientes todavía no se
 * cargaron: siguen planificados.
 */
export function estadosDePedido(planes, instanteMs, aMs) {
  const estados = new Map();
  if (!Number.isFinite(instanteMs)) return estados;
  const pasados = (planes || []).filter(plan => !plan.reloj || aMs(plan.reloj) <= instanteMs);
  for (const plan of pasados) {
    for (const trayecto of plan.trayectos || []) {
      for (const paso of trayecto.pasos || []) {
        if (paso.pedidoId && (paso.hito === 'ENTREGA' || paso.hito === 'FIN_ENTREGA')
          && aMs(paso.instante) <= instanteMs) estados.set(paso.pedidoId, 'ENTREGADO');
      }
    }
  }

  const vigente = planVigenteDeEntregas(pasados, aMs);
  if (!vigente) return estados;
  const salidas = new Map();
  for (const trayecto of vigente.trayectos || []) {
    let cargaPendiente = false;
    for (const paso of trayecto.pasos || []) {
      const ms = aMs(paso.instante);
      if (paso.hito === 'SALIDA' && !salidas.has(trayecto.vehiculoId)) {
        salidas.set(trayecto.vehiculoId, ms);
      }
      // Lo que se entrega después de una carga futura todavía no va a bordo.
      if (paso.hito === 'CARGA' && ms > instanteMs) cargaPendiente = true;
      if (!paso.pedidoId || paso.hito !== 'ENTREGA' || estados.has(paso.pedidoId)) continue;
      const salida = salidas.get(trayecto.vehiculoId);
      if (salida !== undefined && salida <= instanteMs && !cargaPendiente) {
        estados.set(paso.pedidoId, 'EN_RUTA');
      }
    }
  }
  const primerViaje = new Set();
  for (const ruta of vigente.rutas || []) {
    if (primerViaje.has(ruta.vehiculoId)) continue;
    primerViaje.add(ruta.vehiculoId);
    const salida = salidas.get(ruta.vehiculoId);
    if (salida === undefined || salida > instanteMs) continue;
    for (const parada of ruta.paradas || []) {
      if (!estados.has(parada.id)) estados.set(parada.id, 'EN_RUTA');
    }
  }
  return estados;
}

/** Último plan de entregas publicado hasta el instante (los de solo retorno no reparten). */
function planVigenteDeEntregas(pasados, aMs) {
  let vigente = null;
  for (const plan of pasados) {
    if (plan.soloRetorno) continue;
    if (!vigente || aMs(plan.reloj) > aMs(vigente.reloj)
      || (aMs(plan.reloj) === aMs(vigente.reloj) && (plan.indice ?? 0) >= (vigente.indice ?? 0))) {
      vigente = plan;
    }
  }
  return vigente;
}

/**
 * Seguimiento de una unidad: la ruta vigente y su próxima parada pendiente. Con varias rutas
 * (viajes) se toma la primera que aún tiene entregas; `estadoDe` dice si una parada ya se entregó.
 */
export function proximaParadaDeUnidad(rutas, vehiculoId, estadoDe) {
  for (const ruta of (rutas || []).filter(r => r.vehiculoId === vehiculoId)) {
    const indice = (ruta.paradas || []).findIndex(parada => estadoDe(parada) !== 'ENTREGADO');
    if (indice >= 0) return { ruta, parada: ruta.paradas[indice], orden: indice + 1 };
  }
  return null;
}

/**
 * Tramos que llevan a la próxima parada: se descarta lo ya recorrido y lo que viene después de
 * llegar, para que al seguir una unidad el mapa muestre solo su destino inmediato.
 */
export function tramosHastaParada(detalles, destino, instanteMs) {
  if (!destino) return [];
  const vigentes = (detalles || []).filter(d => !Number.isFinite(instanteMs)
    || !Number.isFinite(d.destinoMs) || d.destinoMs > instanteMs);
  const fin = vigentes.findIndex(d => {
    const ultimo = d.camino?.at(-1);
    return ultimo && ultimo.x === destino.x && ultimo.y === destino.y;
  });
  return fin < 0 ? vigentes : vigentes.slice(0, fin + 1);
}
