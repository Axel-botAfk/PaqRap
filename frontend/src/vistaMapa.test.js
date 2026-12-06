import test from 'node:test';
import assert from 'node:assert/strict';
import { encuadreCiudad, VISTA_CIUDAD } from './vistaMapa.js';
import { colorDeRuta } from './formato.js';

test('el encuadre inicial incluye los cuatro extremos y margen para sus iconos', () => {
  const marco = encuadreCiudad(VISTA_CIUDAD);
  assert.ok(marco.x < 0 && marco.y < 0);
  assert.ok(marco.x + marco.ancho > 700);
  assert.ok(marco.y + marco.alto > 500);
});

test('arrastrar con zoom no permite perder la ciudad fuera del marco', () => {
  for (const centro of [-10000, 10000]) {
    const marco = encuadreCiudad({ cx: centro, cy: centro, z: 4 });
    assert.ok(marco.x >= -18 && marco.y >= -18);
    assert.ok(marco.x + marco.ancho <= 718);
    assert.ok(marco.y + marco.alto <= 518);
  }
});

test('las rutas conservan el color de la unidad y evitan los tonos del semáforo', () => {
  for (let n = 1; n <= 100; n++) {
    const color = colorDeRuta({ id: `ruta-${n}`, vehiculoId: `unidad-${n}` });
    assert.equal(color, colorDeRuta({ id: `otra-ruta-${n}`, vehiculoId: `unidad-${n}` }));
    const tono = Number(color.match(/^hsl\((\d+)/)[1]);
    assert.ok(tono >= 205 && tono <= 285);
  }
});
