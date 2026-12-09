import React, { useEffect, useId, useRef } from 'react';

const CLAVE = 'paqrap.ayuda.vista';

/** La primera visita abre la ayuda sola; después solo con el botón «?» de la cabecera. */
export function ayudaPendiente() {
  try { return !localStorage.getItem(CLAVE); } catch { return false; }
}

const PASOS = [
  'El color de cada vehículo indica su carga: verde alta, ámbar media, rojo baja y gris vacía.',
  'Arriba del mapa están los indicadores. Relojes, filtros y leyenda flotan sobre el mapa.',
  'En el panel derecho están los envíos, rutas, unidades y almacenes. Elige una unidad para seguirla: verás solo su próximo destino.',
  'Los pedidos y bloqueos se registran en la sección Pedidos.'
];

export default function AyudaInicial({ alCerrar }) {
  const dialogo = useRef(null);
  const tituloId = useId();
  useEffect(() => {
    const elemento = dialogo.current;
    elemento.showModal();
    return () => elemento.close();
  }, []);
  function cerrar() {
    try { localStorage.setItem(CLAVE, '1'); } catch { /* sin almacenamiento */ }
    alCerrar();
  }
  return <dialog ref={dialogo} className="ayuda-inicial" aria-labelledby={tituloId}
    onCancel={e => { e.preventDefault(); cerrar(); }}>
    <h2 id={tituloId}>Así funciona</h2>
    <ol>{PASOS.map((paso, n) => <li key={n}><span aria-hidden="true">{n + 1}</span>{paso}</li>)}</ol>
    <button type="button" className="btn btn-primary" autoFocus onClick={cerrar}>Entendido</button>
  </dialog>;
}
