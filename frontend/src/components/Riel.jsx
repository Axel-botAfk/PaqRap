import React from 'react';

/**
 * Panel contiguo al mapa; al plegarlo su columna se reduce sin cubrir la ciudad.
 */
export default function Riel({ titulo, abierto, alAlternar, children }) {
  if (!abierto) {
    return <button type="button" className="riel-pestania"
      onClick={alAlternar}
      aria-expanded="false" title={`Mostrar ${titulo.toLowerCase()}`}>
      {titulo} <i aria-hidden="true" />
    </button>;
  }
  return <aside className="riel" aria-label={titulo}>
    <header>
      <h2>{titulo}</h2>
      <button type="button" className="x" onClick={alAlternar}
        aria-expanded="true" aria-label={`Ocultar ${titulo.toLowerCase()}`}>×</button>
    </header>
    <div className="riel-cuerpo">{children}</div>
  </aside>;
}
