import React, { useEffect, useState } from 'react';
import { fecha, numero } from '../formato.js';
import { api } from '../services/api.js';
import IconoUI from '../components/IconoUI.jsx';

const PALABRA = 'ELIMINAR';
const TIPOS = { VENTAS: 'Ventas', BLOQUEOS: 'Bloqueos', MANTENIMIENTO: 'Mantenimiento' };

/**
 * Qué hay guardado en la base y cómo quitarlo: archivo por archivo, o todo de una vez. «Eliminar
 * todo» exige escribir la palabra ELIMINAR y conserva la flota, los almacenes y el esquema; el
 * mantenimiento programado solo se quita si se marca. También limpia las cargas en memoria y los
 * pedidos manuales, que no están en la base pero se sumarían a la simulación.
 */
export default function EliminarDatosBase({ alActualizarDatos = () => {} }) {
  const [estado, setEstado] = useState(null);
  const [errorEstado, setErrorEstado] = useState('');
  const [error, setError] = useState('');
  const [aviso, setAviso] = useState('');
  const [trabajando, setTrabajando] = useState(false);
  const [confirmacion, setConfirmacion] = useState('');
  const [conMantenimiento, setConMantenimiento] = useState(false);
  const [pendiente, setPendiente] = useState(null);

  const refrescar = () => api.baseEstado().then(e => { setEstado(e); setErrorEstado(''); })
    .catch(e => { setEstado(null); setErrorEstado(`No se pudo consultar la base de datos: ${e.message}`); });
  useEffect(() => { refrescar(); }, []);

  async function eliminarArchivo(archivo) {
    if (trabajando) return;
    setTrabajando(true);
    setError('');
    setAviso('');
    try {
      await api.baseEliminarArchivo(archivo.id);
      setAviso(`Se eliminó ${archivo.nombre} (${numero(archivo.registros)} registros).`);
      setPendiente(null);
      await refrescar();
      alActualizarDatos();
    } catch (e) { setError(e.message); }
    finally { setTrabajando(false); }
  }

  async function vaciar() {
    if (trabajando || confirmacion !== PALABRA) return;
    setTrabajando(true);
    setError('');
    setAviso('');
    try {
      const v = await api.baseVaciar(confirmacion, conMantenimiento);
      setAviso(`Base vaciada: ${numero(v.pedidos)} pedidos, ${numero(v.bloqueos)} bloqueos`
        + `${conMantenimiento ? `, ${numero(v.mantenimientos)} jornadas de mantenimiento` : ''}`
        + `, ${numero(v.archivos)} archivos`
        + `${v.mesesEnMemoria ? `, ${numero(v.mesesEnMemoria)} mes(es) cargado(s) en memoria` : ''}`
        + `${v.pedidosManuales ? ` y ${numero(v.pedidosManuales)} pedido(s) manual(es)` : ''}.`);
      setConfirmacion('');
      setConMantenimiento(false);
      await refrescar();
      alActualizarDatos();
    } catch (e) { setError(e.message); }
    finally { setTrabajando(false); }
  }

  const vacia = estado && estado.pedidos === 0 && estado.bloqueos === 0 && estado.mantenimientos === 0
    && estado.pedidosManuales === 0 && estado.mesesEnMemoria === 0;

  return <>
    {error && <div role="alert" className="flota-mensaje flota-error">{error}</div>}
    {errorEstado && <div role="alert" className="flota-mensaje flota-error">{errorEstado}</div>}
    {aviso && <div role="status" className="flota-mensaje">{aviso}</div>}

    {estado && <div className="kpis">
      <div className="kpi" style={{ '--k': 'var(--ink)' }}><span>PEDIDOS EN LA BASE</span><b>{numero(estado.pedidos)}</b></div>
      <div className="kpi" style={{ '--k': 'var(--ink)' }}><span>BLOQUEOS EN LA BASE</span><b>{numero(estado.bloqueos)}</b></div>
      <div className="kpi" style={{ '--k': 'var(--ink)' }}><span>MANTENIMIENTOS</span><b>{numero(estado.mantenimientos)}</b></div>
      <div className="kpi" style={{ '--k': 'var(--ambar)' }}><span>FUERA DE LA BASE</span><b>{numero(estado.pedidosManuales + estado.mesesEnMemoria)}</b></div>
    </div>}

    <div className="card">
      <header><h2>ARCHIVOS GUARDADOS EN LA BASE DE DATOS</h2></header>
      {!estado || estado.archivos.length === 0
        ? <p className="vacio" style={{ margin: 16 }}>{estado ? 'La base no tiene ventas, bloqueos ni mantenimiento cargados.' : 'Consultando la base…'}</p>
        : <div className="tabla-wrap"><table>
          <thead><tr><th>Tipo</th><th>Periodo</th><th>Archivo</th><th>Registros</th><th>Desde · hasta</th><th /></tr></thead>
          <tbody>{estado.archivos.map(a => <tr key={a.id}>
            <td>{TIPOS[a.tipo] || a.tipo}</td>
            <td><b>{a.periodoInicio.slice(0, 7)}</b></td>
            <td>{a.nombre}</td>
            <td>{numero(a.registros)}</td>
            <td>{fecha(a.primero)} · {fecha(a.ultimo)}</td>
            <td>{pendiente === a.id
              ? <span className="fila-confirma">¿Eliminar?{' '}
                <button type="button" className="enlace-fila" disabled={trabajando} onClick={() => eliminarArchivo(a)}>Sí, eliminar</button>{' · '}
                <button type="button" className="enlace-fila" disabled={trabajando} onClick={() => setPendiente(null)}>Cancelar</button></span>
              : <button type="button" className="enlace-fila" disabled={trabajando} onClick={() => setPendiente(a.id)}>Eliminar</button>}</td>
          </tr>)}</tbody>
        </table></div>}
      <div className="card-pie"><span>Eliminar un archivo quita solo sus pedidos o bloqueos; lo demás no cambia.</span></div>
    </div>

    <div className="card zona-peligro">
      <header><h2>ELIMINAR TODA LA INFORMACIÓN CARGADA</h2></header>
      <div className="card-cuerpo">
        <p className="nota nota-carga"><IconoUI nombre="info" size={24} /><span>Se eliminan <b>todos los pedidos y bloqueos</b> de
          la base, los resultados de corridas que hubiera guardados, los meses cargados en memoria y
          los pedidos registrados a mano. <b>No se eliminan</b> el esquema, la flota, los almacenes ni
          los tipos de vehículo. Esta acción no se puede deshacer; las corridas que ya están en curso
          conservan sus datos.</span></p>
        <label className="casilla"><input type="checkbox" checked={conMantenimiento} disabled={trabajando}
          onChange={e => setConMantenimiento(e.target.checked)} />
          {' '}También eliminar el mantenimiento programado (no se puede volver a cargar desde esta pantalla)</label>
        <div className="row" style={{ marginTop: 12 }}>
          <div className="field"><label htmlFor="eb-confirma">Escriba {PALABRA} para confirmar</label>
            <input id="eb-confirma" className="input" value={confirmacion} autoComplete="off"
              placeholder={PALABRA} disabled={trabajando || vacia}
              onChange={e => setConfirmacion(e.target.value.trim())} /></div>
        </div>
        <button type="button" className="btn btn-primary btn-peligro" onClick={vaciar}
          disabled={trabajando || confirmacion !== PALABRA || !estado || vacia}>
          {trabajando ? 'Eliminando…' : 'Eliminar todo'}</button>
        {vacia && <p className="nota" role="status">No hay nada que eliminar: la base ya está vacía.</p>}
      </div>
    </div>
  </>;
}
