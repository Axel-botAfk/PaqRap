import test from 'node:test';
import assert from 'node:assert/strict';
import { refrigerioEn, pausasEntre, agruparRefrigerios, pausaDeUnidad } from './refrigerio.js';
import { prepararTrayectos, posicionContinuaEnTrayecto, trazosConRecorrido, segmentosEnInstante } from './mapa.js';
import { aMs } from './reloj.js';
const horario = { horasInicio: [3, 11, 19], duracionMinutos: 60 };
const ms = h => aMs(`2026-09-01T${h}`);

test('agenda individual mantiene una unidad en comida mientras otra circula y excluye averías', () => {
  const horarios = agruparRefrigerios({ intervalos: [
    { unidadId: 'A', inicio: '2026-09-01T08:00:00', fin: '2026-09-01T09:00:00' },
    { unidadId: 'B', inicio: '2026-09-01T12:00:00', fin: '2026-09-01T13:00:00' }
  ] });
  assert.ok(pausaDeUnidad({ id: 'A', estado: 'DISPONIBLE' }, ms('08:30:00'), horarios));
  for (const estado of ['AVERIADO', 'EN_MANTENIMIENTO'])
    assert.equal(pausaDeUnidad({ id: 'A', estado }, ms('08:30:00'), horarios), null);
  assert.equal(pausaDeUnidad({ id: 'B' }, ms('08:30:00'), horarios), null);
  assert.equal(pausaDeUnidad({ id: 'A' }, ms('09:00:00'), horarios), null);
  const preparados = prepararTrayectos(['A', 'B'].map(vehiculoId => ({ vehiculoId, pasos: [
    { ubicacion: { x: 10, y: 10 }, instante: '2026-09-01T07:30:00', hito: 'SALIDA' },
    { ubicacion: { x: 30, y: 10 }, instante: '2026-09-01T09:30:00', hito: 'CORTE' }
  ] })), aMs, new Set(), horarios);
  const posicion = (id, hora) => posicionContinuaEnTrayecto(preparados.get(id), ms(hora));
  assert.deepEqual(posicion('A', '08:00:00'), posicion('A', '08:45:00'));
  assert.notDeepEqual(posicion('B', '08:00:00'), posicion('B', '08:45:00'));
});

test('indicador activo solo desde el inicio hasta antes del fin, usando el horario recibido', () => {
  for (const hora of ['03', '11', '19']) {
    const inicio = ms(`${hora}:00:00`), fin = inicio + 3600000;
    assert.equal(refrigerioEn(inicio, horario).desde, inicio);
    assert.equal(refrigerioEn(inicio + 1800000, horario).hasta, fin);
    assert.ok(refrigerioEn(fin, horario).desde > fin);
  }
  assert.equal(refrigerioEn(ms('11:30:00'), null), null);
  assert.equal(pausasEntre(ms('10:00:00'), ms('20:00:00'), horario).length, 2);
});
test('unidad y trazo permanecen quietos durante el refrigerio y reanudan después', () => {
  const preparados = prepararTrayectos([{ vehiculoId: 'TA02', pasos: [
    { ubicacion: { x: 10, y: 10 }, instante: '2026-09-01T10:30:00', hito: 'SALIDA' },
    { ubicacion: { x: 30, y: 10 }, instante: '2026-09-01T12:30:00', hito: 'CORTE' }
  ] }], aMs, new Set(), horario);
  const t = preparados.get('TA02');
  const detenido = posicionContinuaEnTrayecto(t, ms('11:00:00'));
  assert.deepEqual(detenido, { x: 20, y: 10 });
  for (const hora of ['11:01:00', '11:30:00', '11:59:59', '12:00:00'])
    assert.deepEqual(posicionContinuaEnTrayecto(t, ms(hora)), detenido);
  assert.ok(posicionContinuaEnTrayecto(t, ms('12:01:00')).x > detenido.x);
  const detalle = trazosConRecorrido([{ id: 'R1', vehiculoId: 'TA02', origen: {x:10,y:10}, paradas: [] }], preparados)[0].detalles[0];
  assert.deepEqual(segmentosEnInstante(detalle, ms('11:01:00')), segmentosEnInstante(detalle, ms('11:59:00')));
});
