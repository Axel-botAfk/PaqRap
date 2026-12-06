import React, { useId, useLayoutEffect, useRef, useState } from 'react';
import { createPortal } from 'react-dom';

/** Desplegable compacto anclado al botón, con un grupo de filtros visible a la vez. */
export default function FiltrosMapa({ botonRef, grupos, resumen, alLimpiar, hayFiltro, alCerrar }) {
  const [grupo, setGrupo] = useState(0);
  const [lugar, setLugar] = useState(null);
  const panel = useRef(null);
  const cerrar = useRef(alCerrar);
  cerrar.current = alCerrar;
  const id = useId();
  useLayoutEffect(() => {
    function colocar() {
      const ancla = botonRef.current?.getBoundingClientRect();
      if (!ancla) return;
      const ancho = Math.min(320, window.innerWidth - 16);
      const left = Math.max(8, Math.min(ancla.left, window.innerWidth - ancho - 8));
      const alto = panel.current?.offsetHeight || 220;
      const debajo = ancla.bottom + 8;
      const top = debajo + alto <= window.innerHeight - 8 ? debajo
        : Math.max(8, ancla.top - alto - 8);
      setLugar({ left, top, width: ancho, maxHeight: window.innerHeight - top - 8 });
    }
    function fuera(e) {
      if (!panel.current?.contains(e.target) && !botonRef.current?.contains(e.target)) cerrar.current();
    }
    function teclado(e) {
      if (e.key !== 'Escape') return;
      e.preventDefault(); cerrar.current(); botonRef.current?.focus({ preventScroll: true });
    }
    colocar();
    const observador = new ResizeObserver(colocar);
    if (panel.current) observador.observe(panel.current);
    window.addEventListener('resize', colocar);
    window.addEventListener('scroll', colocar, true);
    document.addEventListener('pointerdown', fuera);
    document.addEventListener('keydown', teclado);
    return () => {
      observador.disconnect();
      window.removeEventListener('resize', colocar);
      window.removeEventListener('scroll', colocar, true);
      document.removeEventListener('pointerdown', fuera);
      document.removeEventListener('keydown', teclado);
    };
  }, [botonRef]);
  const actual = grupos[grupo];
  return createPortal(<section ref={panel} className="filtros-mapa-popover" aria-label="Filtros del mapa"
    style={{ ...lugar, visibility: lugar ? 'visible' : 'hidden' }}>
    <header><b>Filtros del mapa</b><button type="button" aria-label="Cerrar filtros"
      onClick={() => { alCerrar(); botonRef.current?.focus({ preventScroll: true }); }}>×</button></header>
    <div className="filtros-categorias" role="tablist" aria-label="Categoría de filtro">
      {grupos.map((g, n) => <button type="button" role="tab" id={`${id}-${n}`} key={g.etiqueta}
        aria-selected={grupo === n} aria-controls={`${id}-opciones`} tabIndex={grupo === n ? 0 : -1}
        onClick={() => setGrupo(n)} onKeyDown={e => {
          const salto = e.key === 'ArrowRight' ? 1 : e.key === 'ArrowLeft' ? -1 : 0;
          if (!salto && e.key !== 'Home' && e.key !== 'End') return;
          e.preventDefault();
          const siguiente = e.key === 'Home' ? 0 : e.key === 'End' ? grupos.length - 1
            : (n + salto + grupos.length) % grupos.length;
          setGrupo(siguiente);
          panel.current?.querySelectorAll('[role=tab]')[siguiente]?.focus();
        }}>{g.etiqueta}{g.valor && <i aria-label="Filtro activo" />}</button>)}
    </div>
    <div className="filtros-opciones" id={`${id}-opciones`} role="tabpanel" aria-labelledby={`${id}-${grupo}`}>
      {actual.opciones.map(o => <button type="button" key={o.valor} aria-pressed={actual.valor === o.valor}
        onClick={() => actual.alCambiar(o.valor)} title={o.ayuda}>
        {o.clase && <i className={`filtro-luz ${o.clase}`} aria-hidden="true" />}{o.texto}</button>)}
    </div>
    <footer><span>{resumen}</span><button type="button" disabled={!hayFiltro} onClick={alLimpiar}>Limpiar</button></footer>
  </section>, botonRef.current?.closest('.app') || document.body);
}
