import { descartarPadresSustituidos } from './fracciones.js';

/** Pedidos conocidos hasta T, conservados por fracción y sin anticipar planes futuros. */
export function pedidosEnInstante(planes, instanteMs, aMs, estados = new Map()) {
  if (!Number.isFinite(instanteMs)) return [];
  const pedidos = new Map();
  const ordenados = (planes || []).filter(p => aMs(p.reloj) <= instanteMs)
    .slice().sort((a, b) => aMs(a.reloj) - aMs(b.reloj) || a.indice - b.indice);
  for (const plan of ordenados) {
    const publicados = [...(plan.rutas || []).flatMap(r => r.paradas || []), ...(plan.noAsignados || [])]
      .filter(p => !p.fechaRegistro || aMs(p.fechaRegistro) <= instanteMs);
    descartarPadresSustituidos(pedidos, publicados,
      new Set([...estados].filter(([, estado]) => estado === 'ENTREGADO').map(([id]) => id)));
    for (const ruta of plan.rutas || []) {
      for (const pedido of ruta.paradas || []) {
        if (pedido.fechaRegistro && aMs(pedido.fechaRegistro) > instanteMs) continue;
        pedidos.set(pedido.id, { ...pedido, ruta: ruta.id, vehiculo: ruta.vehiculoId,
          tipoVehiculo: ruta.tipoVehiculo, situacion: 'PLANIFICADO' });
      }
    }
    for (const pedido of plan.noAsignados || []) {
      if (pedido.fechaRegistro && aMs(pedido.fechaRegistro) > instanteMs) continue;
      pedidos.set(pedido.id, { ...pedido, ruta: null, vehiculo: null, situacion: 'NO_ASIGNADO' });
    }
  }
  // Un pedido que vence sin entregarse sale de los planes siguientes: sin esto quedaría
  // congelado en el último estado en que apareció («en ruta» o «planificado»).
  const vencido = pedido => pedido.fechaLimite && aMs(pedido.fechaLimite) < instanteMs;
  return [...pedidos.values()].map(pedido => ({ ...pedido,
    situacion: estados.get(pedido.id) === 'ENTREGADO' ? 'ENTREGADO'
      : vencido(pedido) ? 'VENCIDO'
        : pedido.situacion === 'NO_ASIGNADO' ? 'NO_ASIGNADO'
          : estados.get(pedido.id) || pedido.situacion }));
}
