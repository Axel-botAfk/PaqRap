import test from 'node:test';
import assert from 'node:assert/strict';
import { umbralesDeServidor, umbralesParaServidor, precargarParametros, errorDeMapa, errorDeAveria,
  umbralesIniciales, dimensionesEnUso, aplicarParametros, sincronizarParametros } from './parametros.js';
import { dimensionesActuales, publicarDimensiones, suscribirDimensiones } from './dimensionesMapa.js';
import * as mapa from './mapa.js';
import { PERMANENCIA_HORAS, ETIQUETAS_AVERIA, configurarAverias, etiquetaDeAveria, duracionTexto } from './averias.js';
import { UMBRALES_POR_OMISION } from './umbrales.js';

const RESPUESTA = {
  editable: true, fuente: 'MYSQL',
  mapa: { anchoKm: 80, altoKm: 60, enUsoAnchoKm: 70, enUsoAltoKm: 50, defectoAnchoKm: 70, defectoAltoKm: 50,
    minimoAnchoKm: 67, minimoAltoKm: 48, maximoLadoKm: 255 },
  semaforo: [{ tipo: 'CARGA', corteBajo: 30, corteAlto: 80, defectoBajo: 40, defectoAlto: 70 },
    { tipo: 'STOCK', corteBajo: 10, corteAlto: 50, defectoBajo: 20, defectoAlto: 60 }],
  averias: [
    { codigo: 'TIPO_1', permanenciaMinutos: 90, regresaAlCentral: false },
    { codigo: 'TIPO_2', permanenciaMinutos: 240, regresaAlCentral: true },
    { codigo: 'TIPO_3', permanenciaMinutos: 300, regresaAlCentral: true, diasTaller: 3, horaReingreso: 18 }]
};

function limpiar() {
  delete globalThis.__PAQRAP_MAPA__;
  delete globalThis.__PAQRAP_PARAMETROS__;
  configurarAverias(null);
}

test('el semáforo del servidor se traduce a la forma de la interfaz y vuelta', () => {
  const umbrales = umbralesDeServidor(RESPUESTA.semaforo);
  assert.deepEqual(umbrales, { carga: { baja: 30, intermedia: 80 }, stock: { critico: 10, advertencia: 50 } });
  assert.deepEqual(umbralesParaServidor(umbrales), [
    { tipo: 'CARGA', corteBajo: 30, corteAlto: 80 }, { tipo: 'STOCK', corteBajo: 10, corteAlto: 50 }]);
});

test('sin filas o con cortes invertidos el semáforo vuelve a los valores del caso', () => {
  assert.deepEqual(umbralesDeServidor(undefined), UMBRALES_POR_OMISION);
  assert.deepEqual(umbralesDeServidor([{ tipo: 'CARGA', corteBajo: 80, corteAlto: 30 }]).carga, UMBRALES_POR_OMISION.carga);
});

test('con base de datos la pantalla arranca con los cortes del servidor; sin ella, con los del navegador', () => {
  assert.equal(umbralesIniciales(RESPUESTA).carga.baja, 30);
  assert.deepEqual(umbralesIniciales({ editable: false }), UMBRALES_POR_OMISION);
  assert.deepEqual(umbralesIniciales(null), UMBRALES_POR_OMISION);
});

test('la consulta inicial publica el mapa en uso (no el guardado) y las averías', async () => {
  try {
    const parametros = await precargarParametros(async () => RESPUESTA);
    assert.equal(parametros, RESPUESTA);
    assert.deepEqual(dimensionesEnUso(RESPUESTA), { ancho: 70, alto: 50 });
    assert.deepEqual(globalThis.__PAQRAP_MAPA__, { ancho: 70, alto: 50 });
    assert.equal(PERMANENCIA_HORAS.TIPO_1, 1.5);
    assert.equal(PERMANENCIA_HORAS.TIPO_3, 5);
    assert.equal(ETIQUETAS_AVERIA.TIPO_1, 'Avería tipo 1 · reparación en sitio (1 h 30 min)');
  } finally { limpiar(); }
});

test('si el servidor no responde, falla o tarda, se arranca con los valores del caso', async () => {
  try {
    assert.equal(await precargarParametros(async () => { throw new Error('sin conexión'); }), null);
    assert.equal(await precargarParametros(() => new Promise(() => {}), 20), null);
    assert.equal(await precargarParametros(async () => null), null);
    assert.equal(globalThis.__PAQRAP_MAPA__, undefined);
    assert.equal(PERMANENCIA_HORAS.TIPO_1, 2);
  } finally { limpiar(); }
});

test('las leyendas de averías del caso no cambian y siguen las reglas editadas', () => {
  assert.equal(ETIQUETAS_AVERIA.TIPO_1, 'Avería tipo 1 · reparación en sitio (2 h)');
  assert.equal(ETIQUETAS_AVERIA.TIPO_2, 'Avería tipo 2 · vuelve al central (4 h en el lugar)');
  assert.equal(ETIQUETAS_AVERIA.TIPO_3, 'Avería tipo 3 · mantenimiento prolongado (4 h en el lugar)');
  assert.equal(etiquetaDeAveria('TIPO_1', { permanenciaMinutos: 45, regresaAlCentral: true }),
    'Avería tipo 1 · vuelve al central (45 min en el lugar)');
  assert.equal(duracionTexto(0), '0 min');
  assert.equal(duracionTexto(1440), '24 h');
});

test('una regla inválida del servidor se ignora y queda la del caso', () => {
  try {
    configurarAverias([{ codigo: 'TIPO_2', permanenciaMinutos: 0, regresaAlCentral: false }, { codigo: 'TIPO_9' }]);
    assert.equal(PERMANENCIA_HORAS.TIPO_2, 4);
  } finally { limpiar(); }
});

test('el formulario del mapa avisa antes de enviar lo que el servidor rechazaría', () => {
  assert.equal(errorDeMapa(80, 60, { ancho: 67, alto: 48 }), '');
  assert.match(errorDeMapa(NaN, 60), /entre 1 y 255/);
  assert.match(errorDeMapa(0, 60), /entre 1 y 255/);
  assert.match(errorDeMapa(300, 60), /entre 1 y 255/);
  assert.match(errorDeMapa(50, 60, { ancho: 67, alto: 48 }), /67 × 48/);
});

test('el formulario de averías valida permanencia, días de taller y hora', () => {
  const base = { permanenciaMinutos: 120, regresaAlCentral: false, diasTaller: null, horaReingreso: null };
  assert.equal(errorDeAveria(base, false), '');
  assert.match(errorDeAveria({ ...base, permanenciaMinutos: 0 }, false), /permanencia/);
  assert.match(errorDeAveria({ ...base, permanenciaMinutos: 10081 }, false), /permanencia/);
  assert.match(errorDeAveria({ ...base, permanenciaMinutos: NaN }, false), /permanencia/);
  assert.equal(errorDeAveria({ ...base, diasTaller: 2, horaReingreso: 15 }, true), '');
  assert.match(errorDeAveria({ ...base, diasTaller: 0, horaReingreso: 15 }, true), /días/);
  assert.match(errorDeAveria({ ...base, diasTaller: 2, horaReingreso: 24 }, true), /hora/);
  assert.match(errorDeAveria({ ...base, diasTaller: null, horaReingreso: 15 }, true), /días/);
});

test('aplicar lo que informa el servidor cambia el mapa de inmediato, sin reiniciar', () => {
  try {
    publicarDimensiones({ ancho: 70, alto: 50 });
    const avisos = [];
    const cancelar = suscribirDimensiones(d => avisos.push(d));
    const cambio = { ...RESPUESTA, mapa: { ...RESPUESTA.mapa, enUsoAnchoKm: 100, enUsoAltoKm: 80 } };
    assert.equal(aplicarParametros(cambio), true);
    assert.deepEqual(dimensionesActuales(), { ancho: 100, alto: 80 });
    assert.deepEqual(avisos, [{ ancho: 100, alto: 80 }]);
    // lo mismo otra vez no avisa ni repinta
    assert.equal(aplicarParametros(cambio), false);
    assert.equal(avisos.length, 1);
    cancelar();
  } finally {
    publicarDimensiones({ ancho: 70, alto: 50 });
    limpiar();
  }
});

test('mapa.js sigue las dimensiones: ANCHO, ALTO, el encuadre y los caminos usan el tamaño nuevo', () => {
  try {
    assert.equal(mapa.ANCHO, 70);
    publicarDimensiones({ ancho: 100, alto: 60 });
    assert.equal(mapa.ANCHO, 100);
    assert.equal(mapa.ALTO, 60);
    assert.equal(mapa.xEnMapa(100), 1000);
    assert.equal(mapa.yEnMapa(0), 600);
    // un nodo que no existía a 70 × 50 ahora tiene camino
    const camino = mapa.caminoEnGrilla({ x: 10, y: 10 }, { x: 100, y: 60 });
    assert.equal(camino.length, 90 + 50 + 1);
    // y al volver a 70 × 50 deja de tenerlo
    publicarDimensiones({ ancho: 70, alto: 50 });
    assert.deepEqual(mapa.caminoEnGrilla({ x: 10, y: 10 }, { x: 100, y: 60 }), []);
    assert.equal(mapa.caminoEnGrilla({ x: 10, y: 10 }, { x: 70, y: 10 }).length, 61);
  } finally {
    publicarDimensiones({ ancho: 70, alto: 50 });
  }
});

test('las respuestas sin mapa válido no tocan las dimensiones', () => {
  publicarDimensiones({ ancho: 90, alto: 55 });
  try {
    assert.equal(aplicarParametros({ editable: false }), false);
    assert.equal(aplicarParametros({ mapa: { enUsoAnchoKm: 'x', enUsoAltoKm: null } }), false);
    assert.deepEqual(dimensionesActuales(), { ancho: 90, alto: 55 });
  } finally {
    publicarDimensiones({ ancho: 70, alto: 50 });
    limpiar();
  }
});

test('la sincronización periódica trae un cambio hecho desde otra ventana y se puede detener', async () => {
  let respuesta = { ...RESPUESTA, mapa: { ...RESPUESTA.mapa, enUsoAnchoKm: 70, enUsoAltoKm: 50 } };
  const recibidas = [];
  const parar = sincronizarParametros(p => { recibidas.push(p); aplicarParametros(p); }, async () => respuesta, 5);
  try {
    await new Promise(r => setTimeout(r, 30));
    assert.ok(recibidas.length >= 1);
    respuesta = { ...RESPUESTA, mapa: { ...RESPUESTA.mapa, enUsoAnchoKm: 85, enUsoAltoKm: 65 } };
    await new Promise(r => setTimeout(r, 30));
    assert.deepEqual(dimensionesActuales(), { ancho: 85, alto: 65 });
    parar();
    const antes = recibidas.length;
    await new Promise(r => setTimeout(r, 30));
    assert.equal(recibidas.length, antes, 'detenida, no vuelve a consultar');
  } finally {
    parar();
    publicarDimensiones({ ancho: 70, alto: 50 });
    limpiar();
  }
});

test('un fallo de red en la sincronización se ignora', async () => {
  let llamadas = 0;
  const parar = sincronizarParametros(() => {}, async () => { llamadas++; throw new Error('sin red'); }, 5);
  await new Promise(r => setTimeout(r, 30));
  parar();
  assert.ok(llamadas >= 2, 'sigue reintentando');
});
