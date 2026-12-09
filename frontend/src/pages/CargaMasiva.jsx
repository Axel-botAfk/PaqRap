import React, { useState } from 'react';
import PedidoCargaMasiva from './PedidoCargaMasiva.jsx';
import EliminarDatosBase from './EliminarDatosBase.jsx';
import IconoUI from '../components/IconoUI.jsx';

const MODOS = [['ventas', 'Ventas'], ['eliminar', 'Eliminar datos']];

/**
 * Pestaña «Carga masiva» de Pedidos. Cuando el servidor usa la base MySQL ofrece dos partes:
 * cargar ventas y eliminar lo cargado, y todo se guarda o se borra de verdad en la base. Los
 * bloqueos tienen su propia pestaña. Cuando trabaja con archivos no hay base que modificar: queda
 * la carga de ventas de siempre, en memoria, y se avisa por qué la eliminación no está.
 */
export default function CargaMasiva({ fuente, periodo, alActualizarDatos }) {
  const [modo, setModo] = useState('ventas');
  const enBase = fuente === 'MYSQL';

  if (!enBase) {
    return <>
      <p className="nota nota-carga"><IconoUI nombre="info" size={24} /><span>Este servidor trabaja con archivos, no con la
        base de datos MySQL, así que la eliminación de datos no está disponible.
        La carga de ventas de abajo se mantiene en el servidor y reemplaza las ventas de ese mes para las
        corridas siguientes.</span></p>
      <PedidoCargaMasiva periodo={periodo} alActualizarDatos={alActualizarDatos} />
    </>;
  }

  return <>
    <div className="filtro-opciones carga-modos" role="tablist" aria-label="Tipo de carga masiva">
      {MODOS.map(([clave, titulo]) => <button key={clave} type="button" role="tab"
        aria-selected={modo === clave} className={modo === clave ? 'activo' : ''}
        onClick={() => setModo(clave)}>{titulo}</button>)}
    </div>
    {modo === 'ventas' && <PedidoCargaMasiva base periodo={periodo} alActualizarDatos={alActualizarDatos} />}
    {modo === 'eliminar' && <EliminarDatosBase alActualizarDatos={alActualizarDatos} />}
  </>;
}
