import React from 'react';
import Acordeon from '../components/Acordeon.jsx';

/**
 * Operación día a día en el riel. No es una simulación: no tiene fecha inicial, ritmo ni botón
 * de inicio. El servidor la abre al arrancar, con el reloj real, y replanifica cada Sa = 20 s con
 * los pedidos y bloqueos registrados en la pantalla de Pedidos.
 */
export default function PanelOperacion({ ejecucion, ocupado, alReiniciar }) {
  const activa = ejecucion && ['EN_CURSO', 'PAUSADA', 'PENDIENTE'].includes(ejecucion.estado);
  return <Acordeon titulo="Reiniciar operación">
    <p className="nota">Descarta los pedidos en curso y los bloqueos, y abre una operación vacía con
      la hora actual. Úselo para dejar la tabla limpia antes de una prueba.</p>
    <button type="button" className="btn btn-block" disabled={!activa || ocupado}
      onClick={alReiniciar}>Reiniciar operación</button>
  </Acordeon>;
}
