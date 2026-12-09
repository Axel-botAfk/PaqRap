import React from 'react';
import { ETIQUETAS } from '../formato.js';

/**
 * Cabecera común. En las vistas de mapa lleva los controles del mapa (los pone el propio mapa en
 * `alRanuraControles`) y el resumen de estado. Los relojes se consultan junto al mapa.
 */
export default function BarraSuperior({ titulo, menuAbierto, alAlternarMenu, ejecucion,
  enMapa = false, estadoOperacion = null, alRanuraControles = null, alAyuda = null }) {
  return <div className="top">
    <div className="marca-simbolo">PQR</div>
    <div className="wordmark">PaqRap</div>
    <button type="button" className="burger" onClick={alAlternarMenu}
      aria-expanded={menuAbierto} aria-label="Mostrar u ocultar el menú"><i /></button>
    <h1>{titulo}</h1>
    {enMapa && <div className="top-controles" ref={alRanuraControles} />}
    {enMapa && estadoOperacion}
    {enMapa && alAyuda && <button type="button" className="ayuda-boton" onClick={alAyuda}
      aria-label="Cómo funciona" title="Cómo funciona">?</button>}
    <span className={`estado-ejecucion ${ejecucion?.estado || ''}`}>
      {ejecucion ? ETIQUETAS[ejecucion.estado] : 'Sin corrida'}
    </span>
  </div>;
}
