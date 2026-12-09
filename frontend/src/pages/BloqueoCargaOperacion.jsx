import React, { useRef, useState } from 'react';
import { fecha, numero } from '../formato.js';
import { api } from '../services/api.js';
import { MAX_ARCHIVO_BYTES } from '../pedidos.js';
import { periodoDelNombreBloqueo } from '../bloqueosCarga.js';
import { periodoDelReloj, validarLineas } from '../bloqueoManual.js';
import IconoUI from '../components/IconoUI.jsx';

const MUESTRA = 50;

/**
 * Carga por archivo de bloqueos a la operación día a día. Es el mismo formato del curso
 * (`bloqueo.2612.txt`); no reemplaza nada: cada línea es un bloqueo más, que el servidor aplica
 * desde el siguiente corte. El mes sale del nombre del archivo o, si no lo trae, del reloj de la operación.
 */
export default function BloqueoCargaOperacion({ operacion, alRegistrar = () => {} }) {
  const [archivo, setArchivo] = useState('');
  const [texto, setTexto] = useState('');
  const [vista, setVista] = useState(null);
  const [enviando, setEnviando] = useState(false);
  const [respuesta, setRespuesta] = useState(null);
  const [error, setError] = useState('');
  const entrada = useRef(null);
  const mesOperacion = periodoDelReloj(operacion?.reloj);

  async function tomar(evento) {
    const elegido = evento.target.files?.[0];
    setRespuesta(null);
    setError('');
    if (!elegido) return;
    try {
      if (elegido.size > MAX_ARCHIVO_BYTES) throw new Error('El archivo supera los 4 MiB permitidos.');
      const contenido = await elegido.text();
      const periodo = periodoDelNombreBloqueo(elegido.name) || mesOperacion;
      setArchivo(elegido.name);
      setTexto(contenido);
      setVista({ ...validarLineas(contenido, periodo, operacion?.reloj), periodo });
    } catch (e) {
      setArchivo('');
      setError(e.message || 'No se pudo leer el archivo.');
    }
  }

  async function registrar() {
    if (!operacion || !vista?.bloqueos.length || enviando) return;
    setEnviando(true);
    setError('');
    try {
      setRespuesta(await api.registrarBloqueos(operacion.id, archivo, texto));
      alRegistrar();
    } catch (e) { setError(e.message); }
    finally { setEnviando(false); }
  }

  function limpiar() {
    setVista(null); setTexto(''); setArchivo(''); setRespuesta(null); setError('');
    if (entrada.current) entrada.current.value = '';
  }

  return <>
    <div className="card">
      <header><h2>ARCHIVO DE BLOQUEOS PARA LA OPERACIÓN</h2>
        {vista && <button type="button" className="btn btn-secondary" disabled={enviando} onClick={limpiar}>Elegir otro</button>}
      </header>
      <div className="card-cuerpo">
        <div className="field"><label htmlFor="bo-archivo">Archivo</label>
          <input id="bo-archivo" ref={entrada} className="input" type="file" accept=".txt,text/plain"
            onChange={tomar} disabled={enviando || !operacion} /></div>
        <p className="nota nota-carga"><IconoUI nombre="info" size={24} /><span>Formato del curso, una línea por
          bloqueo: <code>##d##h##m-##d##h##m:x1,y1,x2,y2,…</code>. El mes sale del nombre
          (<code>bloqueo.2612.txt</code>) o, si no lo trae, del mes en curso
          {mesOperacion ? ` (${mesOperacion.slice(0, 4)}-${mesOperacion.slice(4)})` : ''}. Los bloqueos se suman a
          los que ya hay; rigen desde el siguiente corte.</span></p>
        {!operacion && <p className="flota-mensaje flota-error" role="alert">No hay una operación activa en el servidor.</p>}
      </div>
    </div>

    {error && <div role="alert" className="flota-mensaje flota-error">{error}</div>}

    {vista && <div className="card carga-incorporar">
      <header><h2>REGISTRAR EN LA OPERACIÓN</h2></header>
      <div className="card-cuerpo">
        {respuesta ? <div role="status" className="flota-mensaje">
          Se registraron {numero(respuesta.aceptados.length)} bloqueo(s) en la operación
          {respuesta.rechazados?.length ? `; ${numero(respuesta.rechazados.length)} línea(s) descartadas` : ''}.
          {' '}Rigen desde el siguiente corte y el plan los respeta desde entonces.
          {respuesta.rechazados?.length > 0 && <ul>{respuesta.rechazados.slice(0, 5).map((e, i) =>
            <li key={i}>Línea {e.numero || '—'}: {e.motivo}</li>)}</ul>}
        </div> : <>
          <p className="nota">Se registrarán {numero(vista.bloqueos.length)} bloqueo(s) válidos
            {vista.errores.length ? `; ${numero(vista.errores.length)} línea(s) con error se descartan` : ''}.</p>
          <button type="button" className="btn btn-primary"
            disabled={enviando || !operacion || vista.archivoInvalido || !vista.bloqueos.length}
            onClick={registrar}>
            {enviando ? 'Registrando…' : `Registrar ${numero(vista.bloqueos.length)} ${vista.bloqueos.length === 1 ? 'bloqueo' : 'bloqueos'}`}</button>
        </>}
      </div>
    </div>}

    {vista && <>
      {vista.errores.length > 0 && <div className="card">
        <header><h2>LÍNEAS RECHAZADAS</h2></header>
        <div className="tabla-wrap"><table>
          <thead><tr><th>Línea</th><th>Contenido</th><th>Motivo</th></tr></thead>
          <tbody>{vista.errores.slice(0, MUESTRA).map((e, i) => <tr key={`${e.numero}-${i}`}>
            <td><b>{e.numero ? numero(e.numero) : '—'}</b></td><td><code>{e.linea}</code></td><td>{e.motivo}</td>
          </tr>)}</tbody>
        </table></div>
      </div>}
      <div className="card">
        <header><h2>BLOQUEOS LEÍDOS</h2></header>
        {vista.bloqueos.length === 0 ? <p className="vacio" style={{ margin: 16 }}>Ninguna línea del archivo resultó válida.</p>
          : <div className="tabla-wrap"><table>
            <thead><tr><th>Línea</th><th>Inicio</th><th>Fin</th><th>Vértices</th><th>Nodos</th></tr></thead>
            <tbody>{vista.bloqueos.slice(0, MUESTRA).map(b => <tr key={b.numero}>
              <td><b>{b.numero}</b></td><td>{fecha(b.inicio)}</td><td>{fecha(b.fin)}</td>
              <td>{b.vertices.map(v => `(${v.x}, ${v.y})`).join(' → ')}</td><td>{numero(b.nodos)}</td>
            </tr>)}</tbody>
          </table></div>}
        {vista.bloqueos.length > MUESTRA && <div className="card-pie">Se muestran los primeros {MUESTRA} de {numero(vista.bloqueos.length)} bloqueos.</div>}
      </div>
    </>}
  </>;
}
