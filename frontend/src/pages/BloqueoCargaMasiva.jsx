import React, { useEffect, useRef, useState } from 'react';
import { fecha, numero } from '../formato.js';
import { MAX_ARCHIVO_BYTES } from '../pedidos.js';
import { parsearBloqueos, periodoDelNombreBloqueo } from '../bloqueosCarga.js';
import { api } from '../services/api.js';
import IconoUI from '../components/IconoUI.jsx';

const MUESTRA = 50;

/**
 * Carga masiva del archivo mensual de bloqueos en la base de datos. Igual que con las ventas,
 * se valida primero en el navegador, línea por línea, y luego «Guardar en la base» lo envía al
 * servidor, que repite la validación con las mismas reglas y reemplaza los bloqueos de ese mes.
 * Los bloqueos guardados se leen al iniciar cada corrida y se dibujan en el mapa.
 */
export default function BloqueoCargaMasiva({ periodo = '', alActualizarDatos = () => {} }) {
  const [aaaamm, setAaaamm] = useState(periodo);
  const [archivo, setArchivo] = useState('');
  const [resultado, setResultado] = useState(null);
  const [texto, setTexto] = useState('');
  const [leyendo, setLeyendo] = useState(false);
  const [enviando, setEnviando] = useState(false);
  const [quitando, setQuitando] = useState(false);
  const [guardada, setGuardada] = useState(null);
  const [error, setError] = useState('');
  const [guardados, setGuardados] = useState(null);
  const [errorGuardados, setErrorGuardados] = useState('');
  const entrada = useRef(null);

  const refrescar = () => api.baseEstado().then(estado => {
    setGuardados(estado.archivos.filter(a => a.tipo === 'BLOQUEOS')); setErrorGuardados('');
  }).catch(e => { setGuardados(null); setErrorGuardados(`No se pudo consultar los bloqueos guardados: ${e.message}`); });
  useEffect(() => { refrescar(); }, []);

  async function tomar(evento) {
    const elegido = evento.target.files?.[0];
    if (!elegido) return;
    setLeyendo(true);
    setResultado(null);
    setTexto('');
    setGuardada(null);
    setError('');
    try {
      if (elegido.size > MAX_ARCHIVO_BYTES) throw new Error('El archivo supera los 4 MiB permitidos.');
      const contenido = await elegido.text();
      const delNombre = periodoDelNombreBloqueo(elegido.name);
      const usado = delNombre || aaaamm;
      setArchivo(elegido.name);
      setAaaamm(usado);
      setTexto(contenido);
      setResultado({ ...parsearBloqueos(contenido, usado), periodo: usado, delNombre: !!delNombre });
    } catch (e) {
      setArchivo('');
      setError(e.message || 'No se pudo leer el archivo. Vuelva a seleccionarlo.');
    } finally {
      setLeyendo(false);
    }
  }

  function cambiarPeriodo(valor) {
    setAaaamm(valor);
    setError('');
    setGuardada(null);
    if (texto && resultado && !resultado.delNombre) {
      setResultado({ ...parsearBloqueos(texto, valor), periodo: valor, delNombre: false });
    }
  }

  async function guardar() {
    if (enviando || leyendo || resultado?.archivoInvalido || !resultado?.bloqueos.length) return;
    setEnviando(true);
    setError('');
    try {
      setGuardada(await api.baseCargarBloqueos(resultado.periodo, archivo, texto));
      refrescar();
      alActualizarDatos();
    } catch (e) { setError(e.message); }
    finally { setEnviando(false); }
  }

  async function eliminar(id) {
    if (enviando || quitando) return;
    setQuitando(true);
    setError('');
    try {
      await api.baseEliminarArchivo(id);
      setGuardada(null);
      refrescar();
      alActualizarDatos();
    } catch (e) { setError(e.message); }
    finally { setQuitando(false); }
  }

  function limpiar() {
    setResultado(null);
    setTexto('');
    setGuardada(null);
    setError('');
    setArchivo('');
    if (entrada.current) entrada.current.value = '';
  }

  const ocupado = leyendo || enviando || quitando;

  return <>
    <div className="card">
      <header><h2>CARGAR BLOQUEOS EN LA BASE DE DATOS</h2>
        {resultado && <button type="button" className="btn btn-secondary" disabled={ocupado} onClick={limpiar}>Elegir otro</button>}
      </header>
      <div className="card-cuerpo">
        <div className="row">
          <div className="field"><label htmlFor="cb-archivo">Archivo</label>
            <input id="cb-archivo" ref={entrada} className="input" type="file" accept=".txt,.bloqueadas,text/plain"
              onChange={tomar} disabled={ocupado} /></div>
          <div className="field"><label htmlFor="cb-periodo">Periodo (aaaamm)</label>
            <input id="cb-periodo" className="input" value={aaaamm} placeholder="202612"
              onChange={e => cambiarPeriodo(e.target.value.trim())}
              disabled={resultado?.delNombre || ocupado} /></div>
        </div>
        <p className="nota nota-carga"><IconoUI nombre="info" size={24} /><span>Un bloqueo por línea, con el formato
          <code> ##d##h##m-##d##h##m:x1,y1,x2,y2,...</code>: inicio y fin relativos al mes, y los vértices de la
          poligonal, con tramos horizontales o verticales. El periodo sale del nombre del archivo
          (<code>bloqueo.2612.txt</code>) y, si no lo trae, se indica a mano.</span></p>
        {leyendo && <p className="nota" role="status">Leyendo el archivo…</p>}
      </div>
    </div>

    {error && <div role="alert" className="flota-mensaje flota-error">{error}</div>}
    {errorGuardados && <div role="alert" className="flota-mensaje flota-error">{errorGuardados}</div>}

    {resultado && <div className="card carga-incorporar">
      <header><h2>GUARDAR EN LA BASE DE DATOS</h2></header>
      <div className="card-cuerpo">
        {guardada ? <div role="status" className="flota-mensaje">
          Se guardaron {numero(guardada.registros)} bloqueos de {guardada.periodo.slice(0, 4)}-{guardada.periodo.slice(4)} en la base de datos
          {guardada.descartados ? ` y se descartaron ${numero(guardada.descartados)} línea(s) con error` : ''}.
          {guardada.reemplazo ? ' Reemplazan los que la base tenía para ese mes.' : ''}
          {' '}Rige para las corridas que se inicien a partir de ahora; las corridas activas conservan sus datos.
          {' '}Las ventas y el mantenimiento no cambian.
        </div> : <>
          <p className="nota">Se enviarán {numero(resultado.bloqueos.length)} bloqueos válidos de
            {' '}{/^\d{6}$/.test(resultado.periodo || '') ? `${resultado.periodo.slice(0, 4)}-${resultado.periodo.slice(4)}` : '—'}
            {resultado.errores.length ? `; las ${numero(resultado.errores.length)} línea(s) con error se descartan` : ''}.
            Se guardan en la base de datos y reemplazan los bloqueos que ese mes ya tuviera; las ventas
            y el mantenimiento no cambian. Las corridas activas conservan sus datos.</p>
          <button type="button" className="btn btn-primary"
            disabled={ocupado || resultado.archivoInvalido || !resultado.bloqueos.length || !/^\d{6}$/.test(resultado.periodo || '')}
            onClick={guardar}>
            {enviando ? 'Guardando…' : `Guardar en la base ${numero(resultado.bloqueos.length)} bloqueos`}</button>
        </>}
      </div>
    </div>}

    {guardados?.length > 0 && <div className="card">
      <header><h2>BLOQUEOS GUARDADOS EN LA BASE DE DATOS</h2></header>
      <div className="tabla-wrap"><table>
        <thead><tr><th>Periodo</th><th>Archivo</th><th>Bloqueos</th><th>Primer inicio · último fin</th><th /></tr></thead>
        <tbody>{guardados.map(g => <tr key={g.id}>
          <td><b>{g.periodoInicio.slice(0, 7)}</b></td>
          <td>{g.nombre}</td>
          <td>{numero(g.registros)}</td>
          <td>{fecha(g.primero)} · {fecha(g.ultimo)}</td>
          <td><button type="button" className="enlace-fila" disabled={ocupado} onClick={() => eliminar(g.id)}>Eliminar carga</button></td>
        </tr>)}</tbody>
      </table></div>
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
          <tbody>{resultado.errores.slice(0, MUESTRA).map(e => <tr key={`${e.numero}-${e.motivo}`}>
            <td><b>{numero(e.numero)}</b></td>
            <td><code>{e.linea}</code></td>
            <td>{e.motivo}</td>
          </tr>)}</tbody>
        </table></div>
        <div className="card-pie">
          {resultado.errores.length > MUESTRA && <span>Se muestran los primeros {MUESTRA} de {numero(resultado.errores.length)} errores.</span>}
        </div>
      </div>}

      <div className="card">
        <header><h2>BLOQUEOS LEÍDOS</h2></header>
        {resultado.bloqueos.length === 0
          ? <p className="vacio" style={{ margin: 16 }}>Ninguna línea del archivo resultó válida.</p>
          : <div className="tabla-wrap"><table>
            <thead><tr><th>Línea</th><th>Inicio</th><th>Fin</th><th>Vértices</th><th>Nodos cerrados</th></tr></thead>
            <tbody>{resultado.bloqueos.slice(0, MUESTRA).map(b => <tr key={b.numero}>
              <td><b>{numero(b.numero)}</b></td>
              <td>{fecha(b.inicio)}</td>
              <td>{fecha(b.fin)}</td>
              <td>{b.vertices.map(v => `(${v.x}, ${v.y})`).join(' → ')}</td>
              <td>{numero(b.nodos)}</td>
            </tr>)}</tbody>
          </table></div>}
        <div className="card-pie">
          {resultado.bloqueos.length > MUESTRA && <span>Se muestran los primeros {MUESTRA} de {numero(resultado.bloqueos.length)} bloqueos.</span>}
          <span>Vista previa de la validación. Usa «Guardar en la base» para enviar los bloqueos al
            servidor, que vuelve a validarlos con las mismas reglas.</span>
        </div>
      </div>
    </>}
  </>;
}
