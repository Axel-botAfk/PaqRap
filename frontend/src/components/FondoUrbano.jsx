import React from 'react';
import { marcoExterior } from '../vistaMapa.js';
import { useDimensionesMapa } from '../useDimensionesMapa.js';

const PASO = 10;

function FondoUrbano() {
  const { ancho: ANCHO, alto: ALTO } = useDimensionesMapa();
  const LIENZO_ANCHO = ANCHO * PASO;
  const LIENZO_ALTO = ALTO * PASO;
  const MARCO_EXTERIOR = marcoExterior();
  return <g aria-hidden="true" pointerEvents="none">
    <rect x={MARCO_EXTERIOR.x} y={MARCO_EXTERIOR.y} width={MARCO_EXTERIOR.ancho} height={MARCO_EXTERIOR.alto} fill="#FCFDFF" />
    {Array.from({ length: ANCHO + 1 }, (_, n) => n).map(i => <line key={`v${i}`}
      x1={i * PASO} x2={i * PASO} y1={0} y2={LIENZO_ALTO}
      className={`grid-line ${i % 10 === 0 ? 'grid-major' : ''}`} />)}
    {Array.from({ length: ALTO + 1 }, (_, n) => n).map(i => <line key={`h${i}`}
      x1={0} x2={LIENZO_ANCHO} y1={i * PASO} y2={i * PASO}
      className={`grid-line ${i % 10 === 0 ? 'grid-major' : ''}`} />)}
    <rect className="ciudad-limite" x={MARCO_EXTERIOR.x} y={MARCO_EXTERIOR.y}
      width={MARCO_EXTERIOR.ancho} height={MARCO_EXTERIOR.alto}
      fill="none" stroke="#64748b" strokeWidth="1.5" vectorEffect="non-scaling-stroke" />
    <g className="ciudad-coordenadas" fill="#475569" fontSize="8">
      <text x="0" y={MARCO_EXTERIOR.y - 5}>(0, {ALTO})</text>
      <text x={LIENZO_ANCHO} y={MARCO_EXTERIOR.y - 5} textAnchor="end">({ANCHO}, {ALTO})</text>
      <text x="0" y={MARCO_EXTERIOR.y + MARCO_EXTERIOR.alto + 10}>(0, 0)</text>
      <text x={LIENZO_ANCHO} y={MARCO_EXTERIOR.y + MARCO_EXTERIOR.alto + 10} textAnchor="end">({ANCHO}, 0)</text>
    </g>
  </g>;
}

export default React.memo(FondoUrbano);
