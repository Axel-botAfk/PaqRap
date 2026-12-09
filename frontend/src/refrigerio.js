import { aMs } from './reloj.js';

/** Agrupa la agenda real del motor por unidad; nunca sortea horarios en el navegador. */
export function agruparRefrigerios(agenda) {
  const horarios = new Map();
  for (const pausa of agenda?.intervalos || []) {
    if (!horarios.has(pausa.unidadId)) horarios.set(pausa.unidadId, { intervalos: [] });
    horarios.get(pausa.unidadId).intervalos.push(pausa);
  }
  return horarios;
}

/** Horarios enviados por el motor; eje UTC ficticio de reloj.js, sin aplicar la zona del navegador. */
export function pausasEntre(desdeMs, hastaMs, horario) {
  if (horario?.intervalos) return horario.intervalos
    .map(p => ({ desde: aMs(p.inicio), hasta: aMs(p.fin) }))
    .filter(p => Number.isFinite(p.desde) && Number.isFinite(p.hasta)
      && p.desde <= hastaMs && p.hasta > desdeMs)
    .sort((a, b) => a.desde - b.desde);
  if (!Number.isFinite(desdeMs) || !Number.isFinite(hastaMs) || hastaMs < desdeMs
      || !horario?.horasInicio?.length || !(horario.duracionMinutos > 0)) return [];
  const dia = new Date(desdeMs);
  dia.setUTCHours(0, 0, 0, 0);
  dia.setUTCDate(dia.getUTCDate() - 1); // También admite una pausa que cruce medianoche.
  const pausas = [];
  while (dia.getTime() <= hastaMs) {
    for (const hora of horario.horasInicio) {
      const inicio = new Date(dia);
      inicio.setUTCHours(hora, 0, 0, 0);
      const desde = inicio.getTime(), hasta = desde + horario.duracionMinutos * 60000;
      if (desde <= hastaMs && hasta > desdeMs) pausas.push({ desde, hasta });
    }
    dia.setUTCDate(dia.getUTCDate() + 1);
  }
  return pausas.sort((a, b) => a.desde - b.desde);
}

export function pausaDeUnidad(unidad, instanteMs, horarios) {
  if (['AVERIADO', 'EN_MANTENIMIENTO'].includes(unidad.estado)) return null;
  const pausa = refrigerioEn(instanteMs, horarios.get(unidad.id));
  return pausa && instanteMs >= pausa.desde && instanteMs < pausa.hasta ? pausa : null;
}

export function refrigerioEn(instanteMs, horario) {
  return pausasEntre(instanteMs, instanteMs + 86400000, horario)
    .find(p => p.hasta > instanteMs) ?? null;
}

/** El reloj visual solo consume distancia fuera de los intervalos de comida. */
export function progresoSinPausas(desde, hasta, ahora, pausas = []) {
  if (ahora >= hasta) return 1;
  if (ahora <= desde) return 0;
  const trabajo = fin => Math.max(0, fin - desde - pausas.reduce((total, p) =>
    total + Math.max(0, Math.min(fin, p.hasta) - Math.max(desde, p.desde)), 0));
  const total = trabajo(hasta);
  return total > 0 ? Math.min(1, trabajo(ahora) / total) : 0;
}
