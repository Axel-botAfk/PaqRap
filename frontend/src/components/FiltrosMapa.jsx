import React, { useId, useRef, useState } from 'react';
import PanelFlotante from './PanelFlotante.jsx';

/**
 * Filtros del mapa en un flotante al costado, como la leyenda: empieza plegado para no tapar el
 * mapa y muestra un grupo de filtros a la vez. Plegado, el resumen dice cuántos hay activos.
 */
export default function FiltrosMapa({ grupos, resumen, alLimpiar, hayFiltro }) {
  const [grupo, setGrupo] = useState(0);
  const pestanas = useRef(null);
  const id = useId();
  const actual = grupos[grupo];
  const activos = grupos.filter(g => g.valor).length;
  return <PanelFlotante id="filtros" className="panel-filtros" titulo="Filtros" abiertoInicial={false}
    icono={<svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"
      strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false"><path d="M3 5h18l-7 8v5l-4 2v-7L3 5Z" /></svg>}
    resumen={activos ? `${activos} activo${activos > 1 ? 's' : ''}` : null}>
    <div className="filtros-categorias" role="tablist" aria-label="Categoría de filtro" ref={pestanas}>
      {grupos.map((g, n) => <button type="button" role="tab" id={`${id}-${n}`} key={g.etiqueta}
        aria-selected={grupo === n} aria-controls={`${id}-opciones`} tabIndex={grupo === n ? 0 : -1}
        onClick={() => setGrupo(n)} onKeyDown={e => {
          const salto = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0;
          if (!salto && e.key !== 'Home' && e.key !== 'End') return;
          e.preventDefault();
          const siguiente = e.key === 'Home' ? 0 : e.key === 'End' ? grupos.length - 1
            : (n + salto + grupos.length) % grupos.length;
          setGrupo(siguiente);
          pestanas.current?.querySelectorAll('[role=tab]')[siguiente]?.focus();
        }}>{g.etiqueta}{g.valor && <i aria-label="Filtro activo" />}</button>)}
    </div>
    <div className="filtros-opciones" id={`${id}-opciones`} role="tabpanel" aria-labelledby={`${id}-${grupo}`}>
      {actual.opciones.map(o => <button type="button" key={o.valor} aria-pressed={actual.valor === o.valor}
        onClick={() => actual.alCambiar(o.valor)} title={o.ayuda}>
        {o.clase && <i className={`filtro-luz ${o.clase}`} aria-hidden="true" />}{o.texto}</button>)}
    </div>
    <footer className="filtros-pie"><span>{resumen}</span>
      <button type="button" disabled={!hayFiltro} onClick={alLimpiar}>Limpiar</button></footer>
  </PanelFlotante>;
}
