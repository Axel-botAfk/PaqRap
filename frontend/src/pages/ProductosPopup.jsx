import React, { useEffect, useId, useRef } from 'react';
import { createPortal } from 'react-dom';
import PanelProductos from './PanelProductos.jsx';
import { fecha } from '../formato.js';

/** El diálogo nativo mantiene el foco dentro del popup y devuelve el foco al botón al cerrar. */
export default function ProductosPopup({ instante, alCerrar, ...datos }) {
  const dialogo = useRef(null);
  const tituloId = useId();
  useEffect(() => {
    const origen = document.activeElement;
    const elemento = dialogo.current;
    elemento.showModal();
    return () => { elemento.close(); origen?.focus({ preventScroll: true }); };
  }, []);
  return createPortal(<dialog ref={dialogo} className="productos-popup" aria-labelledby={tituloId}
    onCancel={e => { e.preventDefault(); alCerrar(); }} onClick={e => {
      if (e.target !== e.currentTarget) return;
      const r = e.currentTarget.getBoundingClientRect();
      if (e.clientX < r.left || e.clientX > r.right || e.clientY < r.top || e.clientY > r.bottom) alCerrar();
    }}>
    <header className="productos-popup-cabecera">
      <div><h2 id={tituloId}>Lista de productos y envíos</h2>
        <p>{instante ? `Instante visible: ${fecha(instante)}` : 'Sin corrida cargada: inicia una para consultar sus productos.'}</p></div>
      <button type="button" className="btn btn-secondary" onClick={alCerrar}>Cerrar</button>
    </header>
    <div className="productos-popup-cuerpo">
      <PanelProductos {...datos} instante={instante}
        alSeleccionarEnvio={seleccion => { datos.alSeleccionarEnvio(seleccion); alCerrar(); }}
        alAbrirPedidos={() => { alCerrar(); datos.alAbrirPedidos(); }} />
    </div>
  </dialog>, document.querySelector('.app') || document.body);
}
