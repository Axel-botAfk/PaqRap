import test from 'node:test';
import assert from 'node:assert/strict';
import { dimensionesDe, MAPA_POR_OMISION, publicarDimensiones, dimensionesIniciales,
  dimensionesActuales, suscribirDimensiones } from './dimensionesMapa.js';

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
    publicarDimensiones(undefined);
    delete globalThis.__PAQRAP_MAPA__;
  }
  assert.deepEqual(dimensionesIniciales(), MAPA_POR_OMISION);
});

test('cambiar las dimensiones avisa a los suscritos una sola vez y se puede cancelar', () => {
  const avisos = [];
  const cancelar = suscribirDimensiones(d => avisos.push(d));
  try {
    assert.equal(publicarDimensiones({ ancho: 90, alto: 60 }), true);
    assert.equal(publicarDimensiones({ ancho: 90, alto: 60 }), false);
    assert.deepEqual(dimensionesActuales(), { ancho: 90, alto: 60 });
    cancelar();
    publicarDimensiones({ ancho: 91, alto: 60 });
    assert.deepEqual(avisos, [{ ancho: 90, alto: 60 }]);
  } finally {
    publicarDimensiones(undefined);
  }
});

test('el objeto de dimensiones no cambia mientras no cambien los valores (apto para React)', () => {
  publicarDimensiones({ ancho: 80, alto: 70 });
  const primero = dimensionesActuales();
  publicarDimensiones({ ancho: 80, alto: 70 });
  assert.equal(dimensionesActuales(), primero);
  publicarDimensiones(undefined);
});
