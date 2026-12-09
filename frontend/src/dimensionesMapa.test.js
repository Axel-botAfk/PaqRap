import test from 'node:test';
import assert from 'node:assert/strict';
import { dimensionesDe, MAPA_POR_OMISION, publicarDimensiones, dimensionesIniciales } from './dimensionesMapa.js';

test('sin datos del servidor el mapa es el del caso: 70 × 50', () => {
  assert.deepEqual(dimensionesDe(undefined), { ancho: 70, alto: 50 });
  assert.deepEqual(dimensionesDe(null), MAPA_POR_OMISION);
  assert.deepEqual(dimensionesDe({}), MAPA_POR_OMISION);
});

test('un par válido se respeta y uno imposible se descarta entero', () => {
  assert.deepEqual(dimensionesDe({ ancho: 80, alto: 60 }), { ancho: 80, alto: 60 });
  assert.deepEqual(dimensionesDe({ ancho: '90', alto: '40' }), { ancho: 90, alto: 40 });
  assert.deepEqual(dimensionesDe({ ancho: 0, alto: 50 }), MAPA_POR_OMISION);
  assert.deepEqual(dimensionesDe({ ancho: 70, alto: 256 }), MAPA_POR_OMISION);
  assert.deepEqual(dimensionesDe({ ancho: 70.5, alto: 50 }), MAPA_POR_OMISION);
  assert.deepEqual(dimensionesDe({ ancho: 'x', alto: 50 }), MAPA_POR_OMISION);
});

test('lo publicado antes de cargar la aplicación es lo que leen los módulos', () => {
  try {
    publicarDimensiones({ ancho: 100, alto: 80 });
    assert.deepEqual(dimensionesIniciales(), { ancho: 100, alto: 80 });
  } finally {
    delete globalThis.__PAQRAP_MAPA__;
  }
  assert.deepEqual(dimensionesIniciales(), MAPA_POR_OMISION);
});
