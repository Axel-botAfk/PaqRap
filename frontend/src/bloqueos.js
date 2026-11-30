import { aMs } from './reloj.js';
import { ANCHO, ALTO } from './mapa.js';

/** Vigencia semiabierta, igual al motor: inicio incluido, fin excluido. */
export function bloqueosEn(bloqueos, instante) {
  const t = aMs(instante);
  if (!Number.isFinite(t)) return [];
  return (bloqueos || []).filter(b => aMs(b.inicio) <= t && t < aMs(b.fin));
}

// Formato del archivo mensual de calles bloqueadas, el mismo que compila `LectorBloqueos.java`.
const REGISTRO_BLOQUEO = /^(\d{1,2})d(\d{1,2})h(\d{1,2})m-(\d{1,2})d(\d{1,2})h(\d{1,2})m:(.+)$/;
/** Ancho de `bloqueo.registro_original` en la base. */
export const MAX_LARGO_REGISTRO = 255;

const dos = n => String(n).padStart(2, '0');

/**
 * Periodo `aaaamm` del nombre del archivo. Acepta `aaaamm` (`202609.bloqueadas`) y `aamm`
 * (`bloqueo.2609.txt`, como vienen los archivos del curso), igual que `LectorBloqueos`.
 */
export function periodoDeBloqueos(nombre) {
  const largo = /(\d{4})(\d{2})/.exec(nombre || '');
  if (largo) return Number(largo[2]) >= 1 && Number(largo[2]) <= 12 ? largo[1] + largo[2] : '';
  const corto = /(\d{2})(\d{2})/.exec(nombre || '');
  if (corto && Number(corto[2]) >= 1 && Number(corto[2]) <= 12) return `20${corto[1]}${corto[2]}`;
  return '';
}

function diasDe(aaaamm) {
  if (!/^\d{6}$/.test(aaaamm || '')) return 0;
  const mes = Number(aaaamm.slice(4));
  return mes >= 1 && mes <= 12 ? new Date(Number(aaaamm.slice(0, 4)), mes, 0).getDate() : 0;
}

/** Instante local `aaaa-mm-ddThh:mm`; 24h00m es la medianoche del día siguiente. */
function instante(aaaamm, dia, hora, minuto) {
  const f = new Date(Number(aaaamm.slice(0, 4)), Number(aaaamm.slice(4)) - 1, dia, hora, minuto);
  return `${f.getFullYear()}-${dos(f.getMonth() + 1)}-${dos(f.getDate())}T${dos(f.getHours())}:${dos(f.getMinutes())}`;
}

/** Nodos de la poligonal, expandiendo cada tramo como `Bloqueo.dePoligonal`. */
export function nodosDePoligonal(vertices) {
  const nodos = new Map();
  const agregar = (x, y) => nodos.set(`${x},${y}`, { x, y });
  vertices.forEach((v, i) => {
    if (i === 0) return agregar(v.x, v.y);
    const previo = vertices[i - 1];
    const pasoX = Math.sign(v.x - previo.x);
    const pasoY = Math.sign(v.y - previo.y);
    for (let x = previo.x, y = previo.y; ; x += pasoX, y += pasoY) {
      agregar(x, y);
      if (x === v.x && y === v.y) break;
    }
  });
  return [...nodos.values()];
}

/**
 * Valida el archivo mensual de bloqueos línea por línea, con las reglas del servidor
 * (`CargasDeBloqueos.java`): no se detiene en el primer error y descarta las líneas que fallan.
 */
export function parsearBloqueos(texto, aaaamm) {
  const dias = diasDe(aaaamm);
  const bloqueos = [];
  const errores = [];
  let leidas = 0;

  String(texto || '').split(/\r?\n/).forEach((cruda, indice) => {
    const linea = cruda.trim();
    if (!linea || linea.startsWith('#')) return;
    leidas += 1;
    const numero = indice + 1;
    const falla = motivo => { errores.push({ numero, linea, motivo }); };

    if (linea.length > MAX_LARGO_REGISTRO) return falla(`El registro supera los ${MAX_LARGO_REGISTRO} caracteres.`);
    const hallado = REGISTRO_BLOQUEO.exec(linea);
    if (!hallado) return falla('No tiene el formato ##d##h##m-##d##h##m:x1,y1,x2,y2,…');
    const [d1, h1, m1, d2, h2, m2] = hallado.slice(1, 7).map(Number);
    for (const [dia, hora, minuto] of [[d1, h1, m1], [d2, h2, m2]]) {
      if (dias && (dia < 1 || dia > dias)) return falla(`El día ${dia} no existe en el periodo ${aaaamm}.`);
      if ((hora > 23 && !(hora === 24 && minuto === 0)) || minuto > 59) {
        return falla(`La hora ${hora}:${minuto} no es válida.`);
      }
    }
    if (d2 * 1440 + h2 * 60 + m2 <= d1 * 1440 + h1 * 60 + m1) {
      return falla('El fin del bloqueo debe ser posterior a su inicio.');
    }
    const valores = hallado[7].split(',').map(v => v.trim());
    if (valores.length % 2 !== 0) return falla('Las coordenadas deben venir en pares x,y.');
    if (valores.some(v => !/^-?\d+$/.test(v))) return falla('Las coordenadas deben ser números enteros.');
    const vertices = [];
    for (let i = 0; i < valores.length; i += 2) {
      const x = Number(valores[i]);
      const y = Number(valores[i + 1]);
      if (x < 0 || x > ANCHO || y < 0 || y > ALTO) {
        return falla(`El nodo (${x}, ${y}) cae fuera de la retícula de ${ANCHO} × ${ALTO}.`);
      }
      const previo = vertices[vertices.length - 1];
      if (previo && previo.x !== x && previo.y !== y) {
        return falla(`El tramo (${previo.x}, ${previo.y}) → (${x}, ${y}) no es horizontal ni vertical.`);
      }
      vertices.push({ x, y });
    }
    if (!dias) return;   // sin periodo no se puede fechar; la vista previa espera a que se indique
    bloqueos.push({
      numero, vertices, nodos: nodosDePoligonal(vertices),
      inicio: instante(aaaamm, d1, h1, m1), fin: instante(aaaamm, d2, h2, m2)
    });
  });

  return { bloqueos, errores, leidas };
}
