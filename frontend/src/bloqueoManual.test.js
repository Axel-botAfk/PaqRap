import test from 'node:test';
import assert from 'node:assert/strict';
import { periodoDelReloj, nombreDelPeriodo, lineaDelBorrador, validarLineas, situacionDelBloqueo,
  BORRADOR_VACIO } from './bloqueoManual.js';
import { parsearBloqueos } from './bloqueosCarga.js';

const borrador = (i, f, v) => ({ inicio: { dia: i[0], hora: i[1], minuto: i[2] },
  fin: { dia: f[0], hora: f[1], minuto: f[2] }, vertices: v.map(([x, y]) => ({ x, y })) });

test('el mes y el nombre salen del reloj de la operación', () => {
  assert.equal(periodoDelReloj('2026-12-09T03:11:00'), '202612');
  assert.equal(periodoDelReloj(''), '');
  assert.equal(nombreDelPeriodo('202612'), 'bloqueo.2612.txt');
  assert.equal(nombreDelPeriodo(''), 'bloqueo.txt');
});

test('el bloqueo de la prueba del profesor se arma tal cual lo escribe el curso', () => {
  const linea = lineaDelBorrador(borrador(['1', '1', '10'], ['31', '23', '40'], [[23, 17], [28, 17]]));
  assert.equal(linea, '01d01h10m-31d23h40m:23,17,28,17');
  const leido = parsearBloqueos(linea, '202612');
  assert.equal(leido.errores.length, 0);
  assert.equal(leido.bloqueos.length, 1);
  assert.equal(leido.bloqueos[0].inicio, '2026-12-01T01:10');
  assert.equal(leido.bloqueos[0].fin, '2026-12-31T23:40');
  assert.equal(leido.bloqueos[0].nodos, 6);
});

test('una poligonal de varios vértices se escribe en orden', () => {
  assert.equal(lineaDelBorrador(borrador([2, 3, 4], [2, 9, 0], [[10, 10], [10, 15], [20, 15]])),
    '02d03h04m-02d09h00m:10,10,10,15,20,15');
});

test('con algún campo vacío o no numérico no hay línea todavía', () => {
  assert.equal(lineaDelBorrador(BORRADOR_VACIO), null);
  assert.equal(lineaDelBorrador(borrador(['1', '1', ''], [2, 1, 1], [[1, 1], [1, 2]])), null);
  assert.equal(lineaDelBorrador(borrador([1, 1, 1], [2, 1, 1], [[1, 1], ['x', 2]])), null);
  assert.equal(lineaDelBorrador(borrador([1, 1, 1], [2, 1, 1], [[1, 1]])), null);
});

test('la validación usa las reglas del servidor: diagonales, fuera del mapa y fin antes del inicio', () => {
  assert.match(validarLineas('01d01h00m-01d02h00m:1,1,5,5', '202612').errores[0].motivo, /horizontal o vertical/);
  assert.match(validarLineas('01d01h00m-01d02h00m:1,1,1,99', '202612').errores[0].motivo, /fuera de la retícula/);
  assert.match(validarLineas('05d01h00m-01d02h00m:1,1,1,5', '202612').errores[0].motivo, /posterior a su inicio/);
  assert.match(validarLineas('32d01h00m-33d02h00m:1,1,1,5', '202612').errores[0].motivo, /no existe/);
});

test('un bloqueo que ya terminó respecto de la operación se avisa, igual que lo descarta el servidor', () => {
  const r = validarLineas('01d00h00m-02d00h00m:1,1,1,5', '202612', '2026-12-09T03:11:00');
  assert.equal(r.bloqueos.length, 0);
  assert.equal(r.vencidos, 1);
  assert.match(r.errores[0].motivo, /ya terminó/);
  const ok = validarLineas('01d00h00m-31d23h40m:1,1,1,5', '202612', '2026-12-09T03:11:00');
  assert.equal(ok.bloqueos.length, 1);
  assert.equal(ok.errores.length, 0);
});

test('varias líneas se validan una por una', () => {
  const r = validarLineas('01d01h10m-31d23h40m:23,17,28,17\n\n# comentario\n01d01h00m-01d02h00m:1,1,5,5', '202612');
  assert.equal(r.bloqueos.length, 1);
  assert.equal(r.errores.length, 1);
  assert.equal(r.errores[0].numero, 4);
});

test('situación respecto de la hora de la operación', () => {
  const reloj = '2026-12-09T03:11:00';
  assert.equal(situacionDelBloqueo({ inicio: '2026-12-01T01:10:00', fin: '2026-12-31T23:40:00' }, reloj), 'VIGENTE');
  assert.equal(situacionDelBloqueo({ inicio: '2026-12-10T00:00:00', fin: '2026-12-11T00:00:00' }, reloj), 'PROXIMO');
  assert.equal(situacionDelBloqueo({ inicio: '2026-12-01T00:00:00', fin: '2026-12-02T00:00:00' }, reloj), 'TERMINADO');
  assert.equal(situacionDelBloqueo({ inicio: '2026-12-01T00:00:00', fin: '2026-12-31T00:00:00' }, null), 'PROXIMO');
});
