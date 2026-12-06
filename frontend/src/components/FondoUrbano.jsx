import React from 'react';
import { ANCHO, ALTO } from '../mapa.js';

const PASO = 10;
const LIENZO_ANCHO = ANCHO * PASO;
const LIENZO_ALTO = ALTO * PASO;

function FondoUrbano() {
  return <g aria-hidden="true" pointerEvents="none">
    <rect width={LIENZO_ANCHO} height={LIENZO_ALTO} fill="#FCFDFF" />
    {Array.from({ length: ANCHO + 1 }, (_, n) => n).map(i => <line key={`v${i}`}
      x1={i * PASO} x2={i * PASO} y1={0} y2={LIENZO_ALTO}
      className={`grid-line ${i % 10 === 0 ? 'grid-major' : ''}`} />)}
    {Array.from({ length: ALTO + 1 }, (_, n) => n).map(i => <line key={`h${i}`}
      x1={0} x2={LIENZO_ANCHO} y1={i * PASO} y2={i * PASO}
      className={`grid-line ${i % 10 === 0 ? 'grid-major' : ''}`} />)}
    <rect className="ciudad-limite" width={LIENZO_ANCHO} height={LIENZO_ALTO}
      fill="none" stroke="#64748b" strokeWidth="1.5" vectorEffect="non-scaling-stroke" />
    <g className="ciudad-coordenadas" fill="#475569" fontSize="8">
      <text x="0" y="-6">(0, 50)</text>
      <text x={LIENZO_ANCHO} y="-6" textAnchor="end">(70, 50)</text>
      <text x="0" y={LIENZO_ALTO + 12}>(0, 0)</text>
      <text x={LIENZO_ANCHO} y={LIENZO_ALTO + 12} textAnchor="end">(70, 0)</text>
    </g>
  </g>;
}

export default React.memo(FondoUrbano);
