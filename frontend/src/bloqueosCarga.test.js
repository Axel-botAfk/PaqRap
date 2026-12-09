import test from 'node:test';
import assert from 'node:assert/strict';
import { parsearBloqueos, periodoDelNombreBloqueo, instanteDelMes, nodosDeLaPoligonal } from './bloqueosCarga.js';

test('el periodo sale del nombre en las dos formas que acepta el backend', () => {
  assert.equal(periodoDelNombreBloqueo('bloqueo.2612.txt'), '202612');
  assert.equal(periodoDelNombreBloqueo('202609.bloqueadas'), '202609');
  assert.equal(periodoDelNombreBloqueo('bloqueos.txt'), '');
});

test('24h00m es la medianoche del día siguiente y cruza el fin de mes', () => {
  assert.equal(instanteDelMes('202612', 1, 24, 0), '2026-12-02T00:00');
  assert.equal(instanteDelMes('202612', 31, 24, 0), '2027-01-01T00:00');
  assert.equal(instanteDelMes('202612', 1, 10, 5), '2026-12-01T10:05');
});

test('cuenta los nodos de la poligonal sin repetir los vértices compartidos', () => {
  assert.equal(nodosDeLaPoligonal([{ x: 23, y: 17 }, { x: 28, y: 17 }]), 6);
  assert.equal(nodosDeLaPoligonal([{ x: 1, y: 1 }, { x: 3, y: 1 }, { x: 3, y: 3 }]), 5);
  assert.equal(nodosDeLaPoligonal([{ x: 5, y: 5 }]), 1);
});

test('acepta el bloqueo del ensayo del profesor y guarda sus vértices', () => {
  const r = parsearBloqueos('01d01h10m-31d23h40m:23,17,28,17,28,22,23,22', '202612');
  assert.equal(r.errores.length, 0);
  assert.equal(r.bloqueos.length, 1);
  assert.equal(r.bloqueos[0].inicio, '2026-12-01T01:10');
  assert.equal(r.bloqueos[0].fin, '2026-12-31T23:40');
  assert.equal(r.bloqueos[0].vertices.length, 4);
});

test('reúne todos los fallos con su línea, sin detenerse en el primero', () => {
  const texto = [
    '# comentario', '',
    '01d00h00m-01d01h00m:10,10,20,10',          // 3: válida
    'basura',                                    // 4
    '40d00h00m-41d01h00m:1,1,2,1',               // 5: día
    '01d00h00m-01d01h00m:1,1,99,1',              // 6: fuera de la retícula
    '01d05h00m-01d01h00m:1,1,2,1',               // 7: fin antes que inicio
    '01d00h00m-01d01h00m:10,10,20,30',           // 8: diagonal
    '01d00h00m-01d01h00m:10,10,20',              // 9: impar
    '01d25h00m-01d26h00m:1,1,2,1',               // 10: hora
    '01d00h00m-01d24h00m:1,1,2,1'                // 11: válida (24h00m)
  ].join('\n');
  const r = parsearBloqueos(texto, '202612');
  assert.equal(r.leidas, 9);
  assert.deepEqual(r.bloqueos.map(b => b.numero), [3, 11]);
  assert.deepEqual(r.errores.map(e => e.numero), [4, 5, 6, 7, 8, 9, 10]);
  assert.match(r.errores[2].motivo, /retícula/);
  assert.match(r.errores[4].motivo, /horizontal o vertical/);
});

test('un periodo inválido o un archivo enorme se rechazan completos', () => {
  assert.equal(parsearBloqueos('01d00h00m-01d01h00m:1,1,2,1', '').archivoInvalido, true);
  assert.equal(parsearBloqueos('x'.repeat(5 * 1024 * 1024), '202612').archivoInvalido, true);
});

test('rechaza coordenadas decimales o negativas y líneas de más de 255 caracteres', () => {
  const r = parsearBloqueos(['01d00h00m-01d01h00m:1.5,1,2,1', '01d00h00m-01d01h00m:-1,1,2,1',
    `01d00h00m-01d01h00m:${Array(120).fill('1,1').join(',')}`].join('\n'), '202612');
  assert.equal(r.bloqueos.length, 0);
  assert.equal(r.errores.length, 3);
  assert.match(r.errores[2].motivo, /255/);
});
