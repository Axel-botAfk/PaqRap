/** Horarios enviados por el motor; eje UTC ficticio de reloj.js, sin aplicar la zona del navegador. */
export function pausasEntre(desdeMs, hastaMs, horario) {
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
