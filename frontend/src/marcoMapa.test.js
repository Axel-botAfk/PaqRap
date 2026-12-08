import test from 'node:test';
import assert from 'node:assert/strict';
import { caminoEnGrilla } from './mapa.js';

test('el marco no es una calle entre clientes de los cuatro límites', () => {
  for (const [a, b] of [[{x:0,y:5},{x:0,y:15}], [{x:70,y:5},{x:70,y:15}],
    [{x:5,y:0},{x:15,y:0}], [{x:5,y:50},{x:15,y:50}]]) {
    const camino = caminoEnGrilla(a, b);
    assert.equal(camino.length, 13);
    assert.deepEqual(camino[0], a);
    assert.deepEqual(camino.at(-1), b);
    assert.ok(camino.slice(1,-1).every(p => p.x > 0 && p.x < 70 && p.y > 0 && p.y < 50));
  }
});
test('se puede entrar y salir de las esquinas sin usarlas como atajo', () => {
  for (const p of [{x:0,y:0},{x:70,y:0},{x:0,y:50},{x:70,y:50}]) {
    assert.deepEqual(caminoEnGrilla({x:27,y:14}, p).at(-1), p);
    assert.deepEqual(caminoEnGrilla(p, {x:27,y:14})[0], p);
  }
});
