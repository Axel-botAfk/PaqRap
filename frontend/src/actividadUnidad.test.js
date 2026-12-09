import test from 'node:test';
import assert from 'node:assert/strict';
import { actividadDeUnidad } from './mapa.js';
import { aMs } from './reloj.js';

const v = { id: 'TA02', estado: 'DISPONIBLE', cargaAbordo: 8, disponibleDesde: '2026-09-01T12:30:00' };
test('explica una atención pendiente y deja de mostrarla al terminar', () => {
  assert.deepEqual(actividadDeUnidad(v, aMs('2026-09-01T12:00:00'), [], null),
    { texto: 'Atendiendo entrega', hasta: v.disponibleDesde });
  assert.deepEqual(actividadDeUnidad(v, aMs(v.disponibleDesde), [], null),
    { texto: 'Con carga, sin entrega asignada' });
});
test('no confunde una avería o mantenimiento con atención al cliente', () => {
  for (const estado of ['AVERIADO', 'EN_MANTENIMIENTO'])
    assert.equal(actividadDeUnidad({ ...v, estado }, aMs('2026-09-01T12:00:00'), [], null), null);
});
