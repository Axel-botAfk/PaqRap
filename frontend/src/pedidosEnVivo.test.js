import test from 'node:test';
import assert from 'node:assert/strict';
import { pedidosEnInstante } from './pedidosEnVivo.js';
import { estadosDePedido } from './mapa.js';
import { aMs } from './reloj.js';

const hora = m => `2029-01-15T08:${String(m).padStart(2, '0')}:00`;
const p = (id, minuto = 0) => ({ id, fechaRegistro: hora(minuto), destino: { x: 5, y: 5 } });
const ruta = (id, vehiculoId, paradas) => ({ id, vehiculoId, tipoVehiculo: 'AUTO', paradas });

test('conserva tres pedidos simultáneos y dos destinos coincidentes al cambiar el plan', () => {
  const planes = [
    { indice: 0, reloj: hora(0), rutas: [ruta('r1', 'TA01', [p('p1'), p('p2')]), ruta('r2', 'TA02', [p('p3')])] },
    { indice: 1, reloj: hora(10), rutas: [ruta('r3', 'TA03', [p('p2')])] }
  ];
  const visibles = pedidosEnInstante(planes, aMs(hora(12)), aMs);
  assert.deepEqual(visibles.map(p => p.id).sort(), ['p1', 'p2', 'p3']);
  assert.equal(visibles.find(p => p.id === 'p2').vehiculo, 'TA03');
  assert.deepEqual(visibles[0].destino, visibles[2].destino);
});

test('no incorpora planes futuros ni pedidos cuya recepción todavía no ocurrió', () => {
  const planes = [
    { reloj: hora(0), rutas: [ruta('r1', 'TA01', [p('p1'), p('futuro', 20)])] },
    { reloj: hora(15), rutas: [ruta('r2', 'TA02', [p('p2')])] }
  ];
  assert.deepEqual(pedidosEnInstante(planes, aMs(hora(10)), aMs).map(p => p.id), ['p1']);
});

test('reconoce entrega pasada y conserva fracciones separadas del mismo original', () => {
  const planes = [{ reloj: hora(0), rutas: [ruta('r1', 'TA01', [
    { ...p('p1a'), idOriginal: 'p1' }, { ...p('p1b'), idOriginal: 'p1' }
  ])] }];
  const visibles = pedidosEnInstante(planes, aMs(hora(10)), aMs, new Map([['p1a', 'ENTREGADO']]));
  assert.equal(visibles.length, 2);
  assert.equal(visibles.find(p => p.id === 'p1a').situacion, 'ENTREGADO');
  assert.equal(visibles.find(p => p.id === 'p1b').situacion, 'PLANIFICADO');
});

test('no deja en ruta una asignación que volvió a no asignado', () => {
  const planes = [{ reloj: hora(0), rutas: [ruta('r1', 'TA01', [p('p1')])] },
    { reloj: hora(10), rutas: [], noAsignados: [p('p1')] }];
  assert.equal(pedidosEnInstante(planes, aMs(hora(12)), aMs,
    new Map([['p1', 'EN_RUTA']]))[0].situacion, 'NO_ASIGNADO');
});

test('los hitos de un plan futuro no anticipan una entrega', () => {
  const planes = [{ reloj: hora(20), trayectos: [{ vehiculoId: 'TA01', pasos: [
    { instante: hora(5), hito: 'ENTREGA', pedidoId: 'p1' }
  ] }] }];
  assert.equal(estadosDePedido(planes, aMs(hora(10)), aMs).has('p1'), false);
});


test('al fraccionar un pedido no suma también su versión anterior completa', () => {
  const original = { ...p('P'), idOriginal: 'P', cantidad: 10 };
  const a = { ...original, id: 'Pa', cantidad: 6 }, b = { ...original, id: 'Pb', cantidad: 4 };
  const planes = [
    { reloj: hora(0), rutas: [ruta('r1', 'TA01', [original])] },
    { reloj: hora(10), rutas: [ruta('r2', 'TA02', [a]), ruta('r3', 'TM01', [b])] }
  ];
  const antes = pedidosEnInstante(planes, aMs(hora(5)), aMs);
  assert.deepEqual(antes.map(p => p.id), ['P']);
  const despues = pedidosEnInstante(planes, aMs(hora(12)), aMs);
  assert.deepEqual(despues.map(p => p.id).sort(), ['Pa', 'Pb']);
  assert.equal(despues.reduce((n, p) => n + p.cantidad, 0), 10);
});

test('no elimina una cantidad con ID original que el mismo plan todavía publica', () => {
  const original = { ...p('P'), idOriginal: 'P', cantidad: 6 };
  const fraccion = { ...original, id: 'Pa', cantidad: 4 };
  const planes = [{ reloj: hora(0), rutas: [ruta('r1', 'TA01', [original])] },
    { reloj: hora(10), rutas: [ruta('r2', 'TA02', [fraccion])], noAsignados: [original] }];
  assert.equal(pedidosEnInstante(planes, aMs(hora(12)), aMs).length, 2);
});

test('un pedido que venció sin entregarse queda vencido, no congelado en ruta', () => {
  const urgente = { ...p('u1'), fechaLimite: hora(30) };
  const planes = [
    { reloj: hora(0), rutas: [ruta('r1', 'TA01', [urgente])], trayectos: [{ vehiculoId: 'TA01', pasos: [
      { hito: 'SALIDA', instante: hora(0), pedidoId: null }] }] },
    // Vence a las 08:30 sin entregarse: el plan siguiente ya no lo publica.
    { reloj: hora(40), rutas: [ruta('r2', 'TA02', [p('otro')])] }
  ];
  const estados = estadosDePedido(planes, aMs(hora(45)), aMs);
  const visibles = pedidosEnInstante(planes, aMs(hora(45)), aMs, estados);
  assert.equal(visibles.find(x => x.id === 'u1').situacion, 'VENCIDO');
  const antes = pedidosEnInstante(planes, aMs(hora(20)), aMs, estadosDePedido(planes, aMs(hora(20)), aMs));
  assert.equal(antes.find(x => x.id === 'u1').situacion, 'EN_RUTA');
});

test('«en ruta» se deduce del plan vigente: una reasignación posterior lo deja planificado', () => {
  const planes = [
    { reloj: hora(0), rutas: [ruta('r1', 'TA01', [p('p1')])], trayectos: [{ vehiculoId: 'TA01', pasos: [
      { hito: 'SALIDA', instante: hora(0), pedidoId: null }] }] },
    // Al replanificar, p1 pasa a una unidad que todavía no sale.
    { reloj: hora(10), rutas: [ruta('r2', 'TA02', [p('p1')])], trayectos: [{ vehiculoId: 'TA02', pasos: [
      { hito: 'SALIDA', instante: hora(30), pedidoId: null }] }] }
  ];
  const estados = estadosDePedido(planes, aMs(hora(15)), aMs);
  assert.equal(estados.get('p1'), undefined);
  assert.equal(pedidosEnInstante(planes, aMs(hora(15)), aMs, estados)[0].situacion, 'PLANIFICADO');
});

test('solo el primer viaje de una unidad que salió va a bordo; los siguientes siguen planificados', () => {
  const planes = [{ reloj: hora(0),
    rutas: [ruta('v1', 'TA01', [p('a')]), ruta('v2', 'TA01', [p('b')])],
    trayectos: [{ vehiculoId: 'TA01', pasos: [
      { hito: 'SALIDA', instante: hora(0), pedidoId: null },
      { hito: 'CARGA', instante: hora(5), pedidoId: null },
      { hito: 'ENTREGA', instante: hora(20), pedidoId: 'a' },
      { hito: 'CARGA', instante: hora(40), pedidoId: null },
      { hito: 'ENTREGA', instante: hora(55), pedidoId: 'b' }] }] }];
  const estados = estadosDePedido(planes, aMs(hora(10)), aMs);
  assert.equal(estados.get('a'), 'EN_RUTA');
  assert.equal(estados.get('b'), undefined, 'el segundo viaje todavía no se cargó');
  assert.equal(estadosDePedido(planes, aMs(hora(45)), aMs).get('b'), 'EN_RUTA');
});
