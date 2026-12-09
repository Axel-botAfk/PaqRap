import test from 'node:test';
import assert from 'node:assert/strict';
import { encuadreCiudad, vistaCiudad, MARGEN_CIUDAD, marcoExterior } from './vistaMapa.js';
import { colorDeRuta } from './formato.js';

test('el encuadre inicial incluye los cuatro extremos y margen para sus iconos', () => {
  const marco = encuadreCiudad(vistaCiudad());
  assert.ok(marco.x < 0 && marco.y < 0);
  assert.ok(marco.x + marco.ancho > 700);
  assert.ok(marco.y + marco.alto > 500);
});

test('arrastrar con zoom no permite perder la ciudad fuera del marco', () => {
  for (const centro of [-10000, 10000]) {
    const marco = encuadreCiudad({ cx: centro, cy: centro, z: 4 });
    assert.ok(marco.x >= -MARGEN_CIUDAD && marco.y >= -MARGEN_CIUDAD);
    assert.ok(marco.x + marco.ancho <= 700 + MARGEN_CIUDAD);
    assert.ok(marco.y + marco.alto <= 500 + MARGEN_CIUDAD);
  }
});

test('los vehículos de cualquier nodo quedan dentro del marco, sin tocarlo', () => {
  const mitadIcono = 8;
  const MARCO_EXTERIOR = marcoExterior();
  for (let x = 0; x <= 700; x += 10) for (let y = 0; y <= 500; y += 10) {
    assert.ok(x - mitadIcono > MARCO_EXTERIOR.x && x + mitadIcono < MARCO_EXTERIOR.x + MARCO_EXTERIOR.ancho);
    assert.ok(y - mitadIcono > MARCO_EXTERIOR.y && y + mitadIcono < MARCO_EXTERIOR.y + MARCO_EXTERIOR.alto);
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
