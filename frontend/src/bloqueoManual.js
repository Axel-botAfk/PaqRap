// Registro manual de un bloqueo (operación día a día). El servidor ya sabe recibir bloqueos como
// texto con el formato del curso (##d##h##m-##d##h##m:x1,y1,x2,y2,...), así que el formulario no
// inventa otro camino: arma esa misma línea, la valida con las reglas de siempre (`parsearBloqueos`)
// y la envía igual que un archivo de una sola línea. Lo que aquí se acepta lo acepta el servidor.
import { parsearBloqueos } from './bloqueosCarga.js';

const dos = valor => String(valor).padStart(2, '0');
const entero = texto => (/^\d{1,2}$/.test(String(texto).trim()) ? Number(String(texto).trim()) : null);

/** aaaamm del reloj de la operación (`2026-12-09T03:11:00`); '' si no hay reloj. */
export function periodoDelReloj(reloj) {
  const hallado = /^(\d{4})-(\d{2})/.exec(String(reloj || ''));
  return hallado ? hallado[1] + hallado[2] : '';
}

/** Nombre que lleva el mes al servidor: `bloqueo.2612.txt`, como los archivos del curso. */
export function nombreDelPeriodo(aaaamm) {
  return /^\d{6}$/.test(String(aaaamm)) ? `bloqueo.${String(aaaamm).slice(2)}.txt` : 'bloqueo.txt';
}

/** Borrador vacío del formulario; el inicio es «hoy» y el fin se completa a mano. */
export const BORRADOR_VACIO = Object.freeze({
  inicio: { dia: '', hora: '', minuto: '' },
  fin: { dia: '', hora: '', minuto: '' },
  vertices: [{ x: '', y: '' }, { x: '', y: '' }]
});

/**
 * Línea del curso a partir del formulario, o `null` mientras falte algún campo numérico.
 * No valida rangos: de eso se encarga `validarLinea`, con los mensajes del servidor.
 */
export function lineaDelBorrador(borrador) {
  const tiempos = [borrador.inicio, borrador.fin].map(t => [entero(t.dia), entero(t.hora), entero(t.minuto)]);
  if (tiempos.some(t => t.some(valor => valor === null))) return null;
  const puntos = borrador.vertices.map(v => (/^\d{1,3}$/.test(String(v.x).trim()) && /^\d{1,3}$/.test(String(v.y).trim())
    ? [Number(v.x), Number(v.y)] : null));
  if (puntos.length < 2 || puntos.some(p => p === null)) return null;
  const [[d1, h1, m1], [d2, h2, m2]] = tiempos;
  return `${dos(d1)}d${dos(h1)}h${dos(m1)}m-${dos(d2)}d${dos(h2)}h${dos(m2)}m:`
    + puntos.map(([x, y]) => `${x},${y}`).join(',');
}

/**
 * Valida una o varias líneas con las reglas del servidor y avisa de lo que el servidor descartaría
 * por la hora: un bloqueo cuyo fin ya pasó respecto del reloj de la operación no tiene efecto.
 * `reloj` es la hora de la operación (`2026-12-09T03:11:00`) y puede faltar.
 */
export function validarLineas(texto, aaaamm, reloj = null) {
  const leido = parsearBloqueos(texto, aaaamm);
  const ahora = reloj ? String(reloj).slice(0, 16) : null;
  const vencidos = ahora ? leido.bloqueos.filter(b => b.fin <= ahora) : [];
  const errores = [...leido.errores, ...vencidos.map(b => ({ numero: b.numero, linea: b.vertices.map(v => `(${v.x}, ${v.y})`).join(' → '),
    motivo: `El bloqueo ya terminó (${b.fin.replace('T', ' ')}): no tendría efecto.` }))];
  const validos = leido.bloqueos.filter(b => !vencidos.includes(b));
  return { ...leido, bloqueos: validos, errores, vencidos: vencidos.length };
}

/** Relación del bloqueo con la hora de la operación: próximo, vigente o terminado. */
export function situacionDelBloqueo(bloqueo, reloj) {
  if (!reloj) return 'PROXIMO';
  const ahora = String(reloj).slice(0, 16);
  const inicio = String(bloqueo.inicio).slice(0, 16);
  const fin = String(bloqueo.fin).slice(0, 16);
  return fin <= ahora ? 'TERMINADO' : inicio <= ahora ? 'VIGENTE' : 'PROXIMO';
}
