import test from 'node:test';
import assert from 'node:assert/strict';
import { prepararTrayectos, retornosEnInstante, trazosConRecorrido } from './mapa.js';
import { aMs } from './reloj.js';
import { ultimoPlanEstable } from './reporte.js';

const hora = min => `2026-09-01T10:${String(min).padStart(2, '0')}:00`;
const preparados = prepararTrayectos([{ vehiculoId: 'TA01', pasos: [
  { ubicacion: { x: 8, y: 0 }, instante: hora(0), hito: 'INICIO_RETORNO', cargaAbordo: 0 },
  { ubicacion: { x: 0, y: 0 }, instante: hora(30), hito: 'FIN_RETORNO', cargaAbordo: 0 }
] }], aMs);

test('el retorno operativo no reemplaza el reporte del último plan calculado', () => {
  const plan = { indice: 0, reloj: hora(0), rutas: [] };
  const regreso = { indice: 1, reloj: hora(30), rutas: [], soloRetorno: true };
  assert.equal(ultimoPlanEstable([plan, regreso]), plan);
});

test('el regreso tiene trazo sin rutas de pedidos y solo durante su intervalo', () => {
  assert.equal(retornosEnInstante(preparados, aMs('2026-09-01T09:59:00')).length, 0);
  const visibles = retornosEnInstante(preparados, aMs(hora(15)));
  assert.equal(visibles.length, 1);
  assert.equal(visibles[0].vehiculoId, 'TA01');
  assert.deepEqual(visibles[0].camino.at(-1), { x: 0, y: 0 });
  assert.equal(retornosEnInstante(preparados, aMs(hora(30))).length, 0);
});

test('sin hitos de retorno no se inventa un regreso al central', () => {
  assert.deepEqual(retornosEnInstante(new Map(), aMs(hora(0))), []);
  assert.deepEqual(retornosEnInstante(preparados, NaN), []);
  const ruta = prepararTrayectos([{ vehiculoId: 'TA01', pasos: [
    { ubicacion: { x: 8, y: 0 }, instante: hora(0), hito: 'SALIDA' },
    { ubicacion: { x: 0, y: 0 }, instante: hora(30), hito: 'ENTREGA' }
  ] }], aMs);
  assert.deepEqual(retornosEnInstante(ruta, aMs(hora(15))), []);
});

test('el trayecto vacío no se incorpora como parte de la entrega anterior', () => {
  const pasos = prepararTrayectos([{ vehiculoId: 'TA01', pasos: [
    { ubicacion: { x: 0, y: 0 }, instante: '2026-09-01T08:00:00', hito: 'SALIDA' },
    { ubicacion: { x: 8, y: 0 }, instante: '2026-09-01T08:12:00', hito: 'ENTREGA', pedidoId: 'P1' },
    { ubicacion: { x: 8, y: 0 }, instante: hora(0), hito: 'INICIO_RETORNO' },
    { ubicacion: { x: 0, y: 0 }, instante: hora(30), hito: 'FIN_RETORNO' }
  ] }], aMs);
  const [ruta] = trazosConRecorrido([{ id: 'R1', vehiculoId: 'TA01', origen: { x: 0, y: 0 },
    paradas: [{ id: 'P1', destino: { x: 8, y: 0 } }] }], pasos);
  assert.equal(ruta.detalles.length, 1);
  assert.deepEqual(ruta.detalles[0].camino.at(-1), { x: 8, y: 0 });
});
