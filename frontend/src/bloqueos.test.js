import test from 'node:test';
import assert from 'node:assert/strict';
import { bloqueosEn, parsearBloqueos, periodoDeBloqueos, nodosDePoligonal } from './bloqueos.js';
import { readFileSync, existsSync } from 'node:fs';

test('el bloqueo cruza medianoche con inicio inclusivo y fin exclusivo', () => {
  const b = [{ inicio: '2026-09-01T23:59:00', fin: '2026-09-02T00:01:00' }];
  assert.equal(bloqueosEn(b, '2026-09-01T23:58:59').length, 0);
  assert.equal(bloqueosEn(b, '2026-09-01T23:59').length, 1);
  assert.equal(bloqueosEn(b, '2026-09-02T00:00:59').length, 1);
  assert.equal(bloqueosEn(b, '2026-09-02T00:01:00').length, 0);
  assert.equal(bloqueosEn(b, null).length, 0);
});

test('bordes de vigencia: solo se dibujan los bloqueos activos en el instante (D04)', () => {
  const b = [
    { inicio: '2029-01-15T08:00:00', fin: '2029-01-15T10:00:00' },
    { inicio: '2029-01-15T10:00:00', fin: '2029-01-15T12:00:00' },
    { inicio: '2029-01-15T09:30:00', fin: '2029-01-15T09:30:00' }
  ];
  // En el relevo exacto termina uno y empieza el otro: nunca se muestran los dos.
  assert.deepEqual(bloqueosEn(b, '2029-01-15T10:00:00'), [b[1]]);
  assert.deepEqual(bloqueosEn(b, '2029-01-15T09:59:59'), [b[0]]);
  assert.deepEqual(bloqueosEn(b, '2029-01-15T07:59:59'), []);
  assert.deepEqual(bloqueosEn(b, '2029-01-15T12:00:00'), []);
  // Un bloqueo de duración cero nunca está vigente.
  assert.deepEqual(bloqueosEn(b, '2029-01-15T09:30:00'), [b[0]]);
  assert.deepEqual(bloqueosEn(null, '2029-01-15T09:30:00'), []);
  assert.deepEqual(bloqueosEn(b, 'no-es-fecha'), []);
});

test('el periodo sale del nombre con aaaamm o con aamm, como en LectorBloqueos', () => {
  assert.equal(periodoDeBloqueos('202609.bloqueadas'), '202609');
  assert.equal(periodoDeBloqueos('bloqueo.2609.txt'), '202609');
  assert.equal(periodoDeBloqueos('bloqueos.txt'), '');
  assert.equal(periodoDeBloqueos('bloqueo.2613.txt'), '');
});

test('la poligonal se expande a todos los nodos de cada tramo', () => {
  const nodos = nodosDePoligonal([{ x: 15, y: 3 }, { x: 17, y: 3 }, { x: 17, y: 1 }]);
  assert.deepEqual(nodos.map(n => `${n.x},${n.y}`), ['15,3', '16,3', '17,3', '17,2', '17,1']);
});

test('la validación del archivo de bloqueos junta todos los errores y conserva las válidas', () => {
  const texto = [
    '# comentario',
    '01d06h00m-01d15h00m:31,21,34,21',
    '30d10h00m-30d11h00m:10,20,10,25',
    '02d10h00m-02d09h00m:10,20,10,25',
    '02d09h00m-02d10h00m:71,20,72,20',
    '02d09h00m-02d10h00m:10,20,12,22',
    '02d09h00m-02d10h00m:10,20,12',
    'esto no es un bloqueo',
    '',
    '28d22h00m-28d24h00m:15,03,22,03,22,08'
  ].join('\r\n');
  const r = parsearBloqueos(texto, '202602');
  assert.equal(r.leidas, 8);
  assert.equal(r.bloqueos.length, 2);
  assert.deepEqual(r.errores.map(e => e.numero), [3, 4, 5, 6, 7, 8]);
  assert.match(r.errores[0].motivo, /día 30/);
  assert.match(r.errores[3].motivo, /horizontal ni vertical/);
  assert.equal(r.bloqueos[0].inicio, '2026-02-01T06:00');
  assert.equal(r.bloqueos[0].nodos.length, 4);
  assert.equal(r.bloqueos[1].fin, '2026-03-01T00:00');
  assert.deepEqual(r.bloqueos[1].vertices, [{ x: 15, y: 3 }, { x: 22, y: 3 }, { x: 22, y: 8 }]);
});

test('el archivo oficial de bloqueos de septiembre de 2026 no tiene líneas con error', () => {
  const ruta = new URL('../../codigo/paqrap/datos/reales/bloqueo.2609.txt', import.meta.url);
  if (!existsSync(ruta)) return;
  const r = parsearBloqueos(readFileSync(ruta, 'utf8'), '202609');
  assert.equal(r.errores.length, 0);
  assert.equal(r.bloqueos.length, 558);
});
