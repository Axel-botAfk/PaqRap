// Lectura y validación en el navegador del archivo mensual de bloqueos, con las mismas reglas que
// `LectorBloqueos.java` y que la validación del servidor (`ValidacionDeBloqueos.java`): lo que
// aquí se acepta es lo que el servidor guardará, y lo que aquí se rechaza, también lo rechaza él.
import { ANCHO, ALTO } from './mapa.js';
import { diasDelMes, enLaReticula, MAX_ARCHIVO_BYTES, MAX_LINEAS } from './pedidos.js';

const REGISTRO = /^(\d{1,2})d(\d{1,2})h(\d{1,2})m-(\d{1,2})d(\d{1,2})h(\d{1,2})m:(.+)$/;
/** `pedido.registro_original` y `bloqueo.registro_original` son VARCHAR(255). */
export const MAX_LINEA = 255;
const MAX_VERTICES = 1000;

/**
 * Año y mes del nombre, con las dos formas que acepta el backend: `aaaamm` (202612.bloqueadas)
 * y `aamm` (bloqueo.2612.txt, como vienen los archivos del curso). Devuelve aaaamm o ''.
 */
export function periodoDelNombreBloqueo(nombre) {
  const texto = String(nombre || '');
  const largo = /(\d{4})(\d{2})/.exec(texto);
  if (largo) return largo[1] + largo[2];
  const corto = /(\d{2})(\d{2})/.exec(texto);
  return corto ? `20${corto[1]}${corto[2]}` : '';
}

/** Instante relativo al mes como `aaaa-mm-ddThh:mm`; 24h00m es la medianoche del día siguiente. */
export function instanteDelMes(aaaamm, dia, hora, minuto) {
  const anio = Number(aaaamm.slice(0, 4));
  const mes = Number(aaaamm.slice(4, 6));
  const momento = new Date(Date.UTC(anio, mes - 1, dia, hora, minuto));
  const dos = valor => String(valor).padStart(2, '0');
  return `${momento.getUTCFullYear()}-${dos(momento.getUTCMonth() + 1)}-${dos(momento.getUTCDate())}`
    + `T${dos(momento.getUTCHours())}:${dos(momento.getUTCMinutes())}`;
}

/** Cantidad de nodos distintos que cierra la poligonal (cada tramo incluye sus extremos). */
export function nodosDeLaPoligonal(vertices) {
  const nodos = new Set([`${vertices[0].x},${vertices[0].y}`]);
  for (let i = 1; i < vertices.length; i += 1) {
    const desde = vertices[i - 1];
    const hasta = vertices[i];
    const pasoX = Math.sign(hasta.x - desde.x);
    const pasoY = Math.sign(hasta.y - desde.y);
    let { x, y } = desde;
    nodos.add(`${x},${y}`);
    while (x !== hasta.x || y !== hasta.y) {
      x += pasoX;
      y += pasoY;
      nodos.add(`${x},${y}`);
    }
  }
  return nodos.size;
}

function leerVertices(texto) {
  const valores = texto.split(',');
  if (valores.length < 2 || valores.length % 2 !== 0) return { motivo: 'Las coordenadas deben venir en pares x,y.' };
  if (valores.length / 2 > MAX_VERTICES) return { motivo: 'La poligonal tiene demasiados vértices.' };
  const vertices = [];
  for (let i = 0; i < valores.length; i += 2) {
    const crudo = [valores[i].trim(), valores[i + 1].trim()];
    if (!crudo.every(valor => /^-?\d+$/.test(valor))) return { motivo: 'Hay una coordenada que no es un entero.' };
    const x = Number(crudo[0]);
    const y = Number(crudo[1]);
    if (!enLaReticula(x, y)) {
      return { motivo: `El vértice (${x}, ${y}) cae fuera de la retícula de ${ANCHO} × ${ALTO}.` };
    }
    vertices.push({ x, y });
  }
  return { vertices };
}

/**
 * Recorre todas las líneas y reúne los fallos, igual que el servidor. Devuelve los bloqueos
 * válidos con su vigencia, sus vértices originales y cuántos nodos cierran.
 */
export function parsearBloqueos(texto, aaaamm) {
  const dias = diasDelMes(aaaamm);
  const bloqueos = [];
  const errores = [];
  let leidas = 0;

  const normalizado = String(texto || '').replaceAll('﻿', '').replace(/\r\n?/g, '\n');
  const lineas = normalizado.split('\n');
  if (!dias || new TextEncoder().encode(normalizado).length > MAX_ARCHIVO_BYTES || lineas.length > MAX_LINEAS) {
    return { bloqueos, errores: [{ numero: 0, linea: '', motivo: !dias
      ? 'Indique un periodo válido (aaaamm).'
      : 'El archivo supera el límite de 4 MiB o 100000 líneas.' }], leidas, archivoInvalido: true };
  }

  lineas.forEach((cruda, indice) => {
    const linea = cruda.trim();
    if (!linea || linea.startsWith('#')) return;
    leidas += 1;
    const numero = indice + 1;
    const falla = motivo => errores.push({ numero, linea, motivo });

    if (linea.length > MAX_LINEA) return falla(`La línea supera los ${MAX_LINEA} caracteres.`);
    const hallado = REGISTRO.exec(linea);
    if (!hallado) return falla('No tiene el formato ##d##h##m-##d##h##m:x1,y1,x2,y2,...');

    const tiempos = [hallado.slice(1, 4).map(Number), hallado.slice(4, 7).map(Number)];
    for (const [dia, hora, minuto] of tiempos) {
      if (dia < 1 || dia > dias) return falla(`El día ${dia} no existe en el periodo ${aaaamm}.`);
      const medianoche = hora === 24 && minuto === 0;
      if (!medianoche && (hora > 23 || minuto > 59)) return falla(`La hora ${hora}:${minuto} no es válida.`);
    }
    const leido = leerVertices(hallado[7]);
    if (leido.motivo) return falla(leido.motivo);

    const { vertices } = leido;
    for (let i = 1; i < vertices.length; i += 1) {
      if (vertices[i - 1].x !== vertices[i].x && vertices[i - 1].y !== vertices[i].y) {
        return falla(`Un tramo bloqueado debe ser horizontal o vertical: (${vertices[i - 1].x}, ${vertices[i - 1].y})`
          + ` a (${vertices[i].x}, ${vertices[i].y}).`);
      }
    }
    const inicio = instanteDelMes(aaaamm, ...tiempos[0]);
    const fin = instanteDelMes(aaaamm, ...tiempos[1]);
    if (fin <= inicio) return falla('El fin del bloqueo debe ser posterior a su inicio.');

    bloqueos.push({ numero, inicio, fin, vertices, nodos: nodosDeLaPoligonal(vertices) });
  });

  return { bloqueos, errores, leidas };
}
