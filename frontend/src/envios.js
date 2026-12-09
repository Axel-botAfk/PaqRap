import { aMs } from './reloj.js';
import { descartarPadresSustituidos } from './fracciones.js';

/** Asignaciones por fracción. Un hito solo es real cuando el reloj visible lo alcanza. */
export function enviosEn(planes, instante) {
  const t = aMs(instante);
  if (!Number.isFinite(t)) return [];
  const filas = new Map();
  const entregados = new Map();
  for (const plan of [...(planes || [])].filter(p => aMs(p.reloj) <= t)
    .sort((a, b) => aMs(a.reloj) - aMs(b.reloj) || a.indice - b.indice)) {
    descartarPadresSustituidos(filas,
      [...(plan.rutas || []).flatMap(r => r.paradas || []), ...(plan.noAsignados || [])]
        .filter(p => !p.fechaRegistro || aMs(p.fechaRegistro) <= t), new Set(entregados.keys()));
    for (const ruta of plan.rutas || []) {
      const pasos = (plan.trayectos || []).filter(v => v.vehiculoId === ruta.vehiculoId)
        .flatMap(v => v.pasos || []).sort((a, b) => aMs(a.instante) - aMs(b.instante));
      for (const pedido of ruta.paradas || []) {
        if (pedido.fechaRegistro && aMs(pedido.fechaRegistro) > t) continue;
        const entrega = pasos.find(p => p.pedidoId === pedido.id && p.hito === 'ENTREGA');
        const llegada = entrega?.instante || ruta.llegadasPrevistas?.[pedido.id] || null;
        const salida = pasos.filter(p => (p.hito === 'CARGA' || p.hito === 'SALIDA')
          && (!llegada || aMs(p.instante) <= aMs(llegada))).at(-1)?.instante || null;
        const carga = pasos.filter(p => p.hito === 'CARGA'
          && (!llegada || aMs(p.instante) <= aMs(llegada))).at(-1)?.instante || null;
        const anterior = filas.get(pedido.id);
        const mismoViaje = anterior?.unidad === ruta.vehiculoId && anterior?.almacen === ruta.almacenId;
        const fila = { ...pedido, original: pedido.idOriginal || pedido.id,
          unidad: ruta.vehiculoId, ruta: ruta.id, almacen: ruta.almacenId,
          salida: carga || (mismoViaje ? anterior.salida : null) || salida || ruta.salidaPrevista || null, llegada,
          entregaReal: !!entrega && aMs(entrega.instante) <= t,
          productos: pedido.cantidad };
        filas.set(pedido.id, fila);
        if (fila.entregaReal && !entregados.has(pedido.id)) entregados.set(pedido.id, fila);
      }
    }
  }
  for (const [id, fila] of entregados) filas.set(id, fila);
  return [...filas.values()];
}

export function ventanaDeEnvios(filas, instante, modo, horas = 4) {
  const t = aMs(instante), ancho = horas * 3600000;
  if (!Number.isFinite(t) || !Number.isFinite(ancho) || ancho <= 0) return [];
  return (filas || []).filter(f => {
    const s = aMs(f.salida), l = aMs(f.llegada);
    if (modo === 'transito') return Number.isFinite(s) && s <= t && !f.entregaReal;
    if (modo === 'salidas') return Number.isFinite(s) && s >= t && s < t + ancho;
    if (modo === 'entregados') return f.entregaReal && l > t - ancho && l <= t;
    if (modo === 'proximos') return !f.entregaReal && Number.isFinite(l) && l >= t && l < t + ancho;
    return true;
  });
}

export function agruparOriginales(filas) {
  const grupos = new Map();
  for (const fila of filas || []) {
    const id = fila.original || fila.idOriginal || fila.id;
    if (!grupos.has(id)) grupos.set(id, { id, fracciones: [], productos: 0 });
    const grupo = grupos.get(id);
    if (grupo.fracciones.some(f => f.id === fila.id)) continue;
    grupo.fracciones.push(fila);
    grupo.productos += fila.cantidad;
  }
  return [...grupos.values()];
}

/** Solo resalta rutas que contienen la fracción en el plan dibujado para el reloj visible. */
export function rutasDeEnvioEnMapa(filas, seleccion, rutasVisibles) {
  if (!seleccion) return { fracciones: [], rutas: [], sinRutaVisible: [] };
  const fracciones = (filas || []).filter(fila => seleccion.tipo === 'original'
    ? (fila.original || fila.idOriginal || fila.id) === seleccion.id
    : fila.id === seleccion.id);
  const rutas = new Set();
  const sinRutaVisible = [];
  for (const fraccion of fracciones) {
    const visible = (rutasVisibles || []).some(ruta => ruta.id === fraccion.ruta
      && ruta.vehiculoId === fraccion.unidad && ruta.almacenId === fraccion.almacen
      && (ruta.paradas || []).some(parada => parada.id === fraccion.id));
    if (visible) rutas.add(fraccion.ruta);
    else sinRutaVisible.push(fraccion);
  }
  return { fracciones, rutas: [...rutas], sinRutaVisible };
}

/**
 * Identificadores de producto de un envío. El caso maneja un único producto (P) y solo publica
 * cantidades, así que cada unidad se numera dentro de su envío original: P-<envío>-01, -02…
 * Las fracciones se numeran en orden de su ID, para que el rango no cambie entre cortes.
 */
/** Rótulo corto de un pedido: los registrados a mano llevan un UUID que no cabe en una línea. */
export function etiquetaPedido(id) {
  const texto = String(id ?? '');
  const manual = /^(MAN-)([0-9a-f]{6})[0-9a-f]{2}-[0-9a-f-]{27}$/i.exec(texto);
  return manual ? `${manual[1]}${manual[2]}` : texto;
}

export function identificadoresDeProductos(idOriginal, fracciones) {
  const ordenadas = [...(fracciones || [])].sort((a, b) =>
    String(a.id).localeCompare(String(b.id), 'es', { numeric: true }));
  const total = ordenadas.reduce((n, f) => n + (Number(f.cantidad) || 0), 0);
  const ancho = Math.max(2, String(total).length);
  const id = n => `P-${etiquetaPedido(idOriginal)}-${String(n).padStart(ancho, '0')}`;
  const rangos = new Map();
  let siguiente = 1;
  for (const fraccion of ordenadas) {
    const cantidad = Number(fraccion.cantidad) || 0;
    if (cantidad <= 0) { rangos.set(fraccion.id, ''); continue; }
    const desde = siguiente, hasta = siguiente + cantidad - 1;
    siguiente = hasta + 1;
    rangos.set(fraccion.id, desde === hasta ? id(desde)
      : `${id(desde)} … ${String(hasta).padStart(ancho, '0')}`);
  }
  return rangos;
}
