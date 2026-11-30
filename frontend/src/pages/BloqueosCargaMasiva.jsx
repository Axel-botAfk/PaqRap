import React, { useEffect, useRef, useState } from 'react';
import { fecha, numero } from '../formato.js';
import { parsearBloqueos, periodoDeBloqueos } from '../bloqueos.js';
import { api } from '../services/api.js';
import IconoUI from '../components/IconoUI.jsx';

const MUESTRA = 50;
const DESTINO = {
  MYSQL: 'Guardado en la base de datos',
  ARCHIVOS: 'Guardado en la carpeta de cargas del servidor',
  MEMORIA: 'Solo en memoria'
};

const mes = aaaamm => aaaamm ? `${aaaamm.slice(0, 4)}-${aaaamm.slice(4)}` : '—';
const poligonal = vertices => vertices.map(v => `${v.x},${v.y}`).join(' → ');

/**
 * Carga masiva del archivo mensual de calles bloqueadas. Como la de ventas, se valida primero en
 * el navegador, línea por línea; «Incorporar» lo envía al servidor, que repite la validación con
 * las mismas reglas y reemplaza los bloqueos de ese mes (con MySQL, en la base de datos). Las
 * líneas con error se descartan. Rige para las corridas que se inicien después.
 */
export default function BloqueosCargaMasiva({ periodo = '', alActualizarDatos = () => {} }) {
  const [aaaamm, setAaaamm] = useState(periodo);
  const [archivo, setArchivo] = useState('');
  const [resultado, setResultado] = useState(null);
  const [leyendo, setLeyendo] = useState(false);
  const [texto, setTexto] = useState('');
  const [enviando, setEnviando] = useState(false);
  const [incorporada, setIncorporada] = useState(null);
  const [error, setError] = useState('');
  const [cargas, setCargas] = useState(null);
  const entrada = useRef(null);

  const refrescarCargas = () => api.cargasBloqueos().then(setCargas).catch(() => setCargas(null));
  useEffect(() => { refrescarCargas(); }, []);

  async function tomar(evento) {
    const elegido = evento.target.files?.[0];
    if (!elegido) return;
    setLeyendo(true);
    try {
      const contenido = await elegido.text();
      const delNombre = periodoDeBloqueos(elegido.name);
      const usado = delNombre || aaaamm;
      setArchivo(elegido.name);
      setAaaamm(usado);
      setTexto(contenido);
      setIncorporada(null);
      setError('');
      setResultado({ ...parsearBloqueos(contenido, usado), periodo: usado, delNombre: !!delNombre });
    } catch {
      setError('No se pudo leer el archivo elegido.');
    } finally {
      setLeyendo(false);
    }
  }

  function cambiarPeriodo(valor) {
    setAaaamm(valor);
    if (texto && resultado && !resultado.delNombre) {
      setResultado({ ...parsearBloqueos(texto, valor), periodo: valor, delNombre: false });
    }
  }

  async function incorporar() {
    setEnviando(true);
    setError('');
    try {
      const respuesta = await api.cargarBloqueos(resultado.periodo, archivo, texto);
      setIncorporada(respuesta);
      refrescarCargas();
      alActualizarDatos();
    } catch (e) { setError(e.message); }
    finally { setEnviando(false); }
  }

  async function quitar(periodoCarga) {
    setError('');
    try {
      await api.quitarBloqueos(periodoCarga);
      if (incorporada?.periodo === periodoCarga) setIncorporada(null);
      refrescarCargas();
      alActualizarDatos();
    } catch (e) { setError(e.message); }
  }

  function limpiar() {
    setResultado(null);
    setTexto('');
    setIncorporada(null);
    setError('');
    setArchivo('');
    if (entrada.current) entrada.current.value = '';
  }

  const periodoValido = /^\d{6}$/.test(resultado?.periodo || '');

  return <>
    <div className="card">
      <header><h2>ARCHIVO MENSUAL DE CALLES BLOQUEADAS</h2>
        {resultado && <button type="button" className="btn btn-secondary" onClick={limpiar}>Elegir otro</button>}
      </header>
      <div className="card-cuerpo">
        <div className="row">
          <div className="field"><label htmlFor="cb-archivo">Archivo</label>
            <input id="cb-archivo" ref={entrada} className="input" type="file"
              accept=".txt,.bloqueadas,text/plain" onChange={tomar} /></div>
          <div className="field"><label htmlFor="cb-periodo">Periodo (aaaamm)</label>
            <input id="cb-periodo" className="input" value={aaaamm} placeholder="202609"
              onChange={e => cambiarPeriodo(e.target.value.trim())}
              disabled={resultado?.delNombre} /></div>
        </div>
        <p className="nota nota-carga"><IconoUI nombre="info" size={24} /><span>Un bloqueo por línea, con el formato
          <code> ##d##h##m-##d##h##m:x1,y1,x2,y2,…</code> (inicio, fin y la poligonal cerrada). El
          periodo sale del nombre del archivo cuando lo trae (<code>bloqueo.2609.txt</code> o
          <code> 202609.bloqueadas</code>); si no, se indica a mano.</span></p>
        {leyendo && <p className="nota" role="status">Leyendo el archivo…</p>}
      </div>
    </div>

    {error && <div role="alert" className="flota-mensaje flota-error">{error}</div>}

    {resultado && <div className="card carga-incorporar">
      <header><h2>INCORPORAR AL SISTEMA</h2></header>
      <div className="card-cuerpo">
        {incorporada ? <div role="status" className="flota-mensaje">
          Se incorporaron {numero(incorporada.registros)} bloqueos de {mes(incorporada.periodo)}
          {incorporada.descartados ? ` y se descartaron ${numero(incorporada.descartados)} línea(s) con error` : ''}.
          {incorporada.reemplazo ? ' Reemplazan los bloqueos que el sistema tenía para ese mes.' : ''}
          {' '}{DESTINO[incorporada.destino] || ''}. Rige para las corridas que se inicien a partir de ahora.
          {!incorporada.persistente && ' Atención: el servidor no pudo guardarlo y se perderá al reiniciarse.'}
        </div> : <>
          <p className="nota">{periodoValido
            ? <>Se enviarán {numero(resultado.bloqueos.length)} bloqueos válidos de {mes(resultado.periodo)}
              {resultado.errores.length ? `; las ${numero(resultado.errores.length)} línea(s) con error se descartan` : ''}.
              Reemplazan los bloqueos de ese mes; los pedidos y el mantenimiento no cambian.</>
            : 'Indica el periodo (aaaamm) del archivo para fechar los bloqueos.'}</p>
          <button type="button" className="btn btn-primary"
            disabled={enviando || !resultado.bloqueos.length || !periodoValido}
            onClick={incorporar}>
            {enviando ? 'Incorporando…' : `Incorporar ${numero(resultado.bloqueos.length)} bloqueos`}</button>
        </>}
      </div>
    </div>}

    {cargas?.length > 0 && <div className="card">
      <header><h2>BLOQUEOS CARGADOS DESDE ESTA PANTALLA</h2></header>
      <div className="tabla-wrap"><table>
        <thead><tr><th>Periodo</th><th>Archivo</th><th>Bloqueos</th><th>Primer inicio / último fin</th><th>Guardado</th><th /></tr></thead>
        <tbody>{cargas.map(c => <tr key={c.periodo}>
          <td><b>{mes(c.periodo)}</b></td>
          <td>{c.nombre}</td>
          <td>{numero(c.registros)}</td>
          <td>{fecha(c.primerInicio)} · {fecha(c.ultimoFin)}</td>
          <td>{c.persistente ? DESTINO[c.destino] : <span className="pill a flota-nueva">{DESTINO.MEMORIA}</span>}</td>
          <td><button type="button" className="enlace-fila" onClick={() => quitar(c.periodo)}>Quitar carga</button></td>
        </tr>)}</tbody>
      </table></div>
      <div className="card-pie"><span>Quitar una carga devuelve ese mes a los bloqueos originales del sistema.</span></div>
    </div>}

    {resultado && <>
      <div className="kpis">
        <div className="kpi" style={{ '--k': 'var(--ink)' }}><span>LÍNEAS LEÍDAS</span><b>{numero(resultado.leidas)}</b></div>
        <div className="kpi" style={{ '--k': 'var(--verde)' }}><span>BLOQUEOS VÁLIDOS</span><b>{numero(resultado.bloqueos.length)}</b></div>
        <div className="kpi" style={{ '--k': 'var(--red)' }}><span>LÍNEAS CON ERROR</span><b>{numero(resultado.errores.length)}</b></div>
      </div>

      {resultado.errores.length > 0 && <div className="card">
        <header><h2>LÍNEAS RECHAZADAS</h2></header>
        <div className="tabla-wrap"><table>
          <thead><tr><th>Línea</th><th>Contenido</th><th>Motivo</th></tr></thead>
          <tbody>{resultado.errores.slice(0, MUESTRA).map(e => <tr key={e.numero}>
            <td><b>{numero(e.numero)}</b></td>
            <td><code>{e.linea}</code></td>
            <td>{e.motivo}</td>
          </tr>)}</tbody>
        </table></div>
        <div className="card-pie">
          {resultado.errores.length > MUESTRA && <span>Se muestran los primeros {MUESTRA} de {numero(resultado.errores.length)} errores.</span>}
        </div>
      </div>}

      {periodoValido && <div className="card">
        <header><h2>BLOQUEOS LEÍDOS</h2></header>
        {resultado.bloqueos.length === 0
          ? <p className="vacio" style={{ margin: 16 }}>Ninguna línea del archivo resultó válida.</p>
          : <div className="tabla-wrap"><table>
            <thead><tr><th>Línea</th><th>Inicio</th><th>Fin</th><th>Poligonal</th><th>Nodos cerrados</th></tr></thead>
            <tbody>{resultado.bloqueos.slice(0, MUESTRA).map(b => <tr key={b.numero}>
              <td><b>{numero(b.numero)}</b></td>
              <td>{fecha(b.inicio)}</td>
              <td>{fecha(b.fin)}</td>
              <td><code>{poligonal(b.vertices)}</code></td>
              <td>{numero(b.nodos.length)}</td>
            </tr>)}</tbody>
          </table></div>}
        <div className="card-pie">
          {resultado.bloqueos.length > MUESTRA && <span>Se muestran los primeros {MUESTRA} de {numero(resultado.bloqueos.length)} bloqueos.</span>}
          <span>Vista previa de la validación. Usa «Incorporar» para enviar los bloqueos al
            servidor, que vuelve a validarlos con las mismas reglas.</span>
        </div>
      </div>}
    </>}
  </>;
}
