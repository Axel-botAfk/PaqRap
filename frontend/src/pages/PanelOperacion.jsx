import React, { useState } from 'react';
import Acordeon from '../components/Acordeon.jsx';
import { fecha, numero } from '../formato.js';

/**
 * Operación día a día en el riel. No es una simulación: no tiene fecha inicial, ritmo ni botón
 * de inicio. El servidor la abre al arrancar, con el reloj real, y replanifica cada Sa = 20 s
 * con los pedidos registrados en la pantalla de Pedidos y los bloqueos cargados aquí.
 */
export default function PanelOperacion({ ejecucion, ocupado, aviso, bloqueos = [],
  alCargarBloqueos, alReiniciar }) {
  const [archivo, setArchivo] = useState(null);
  const [cargando, setCargando] = useState(false);
  const [resultado, setResultado] = useState(null);
  const [error, setError] = useState('');
  const activa = ejecucion && ['EN_CURSO', 'PAUSADA', 'PENDIENTE'].includes(ejecucion.estado);

  async function elegir(evento) {
    const elegido = evento.target.files?.[0];
    setResultado(null);
    setError('');
    if (!elegido) { setArchivo(null); return; }
    setArchivo({ nombre: elegido.name, texto: await elegido.text() });
  }

  async function cargar() {
    if (!archivo || cargando) return;
    setCargando(true);
    setError('');
    try {
      setResultado(await alCargarBloqueos(archivo.nombre, archivo.texto));
      setArchivo(null);
    } catch (e) { setError(e.message); }
    finally { setCargando(false); }
  }

  return <>
    <Acordeon titulo="Operación día a día">
      {!ejecucion ? <p className="vacio" role="status">Conectando con la operación del servidor…</p>
        : <>
          <p className="nota"><b>{activa ? 'En curso' : 'Detenida'}</b> desde {fecha(ejecucion.inicio)}.
            Corre a tiempo real y replanifica cada {numero((ejecucion.ritmo?.saMs || 20000) / 1000)} s
            con los pedidos registrados.</p>
          <p className="nota">Los pedidos se registran en la pantalla <b>Pedidos</b> (manual o por
            archivo), desde cualquier equipo; entran al plan en el siguiente corte.</p>
        </>}
      {aviso && <p className="nota nota-aviso" role="status">{aviso}</p>}
    </Acordeon>

    <Acordeon titulo="Bloqueos de la operación" nota={bloqueos.length ? numero(bloqueos.length) : null}>
      <div className="field"><label htmlFor="op-bloqueo">Archivo de bloqueos (formato del curso)</label>
        <input id="op-bloqueo" className="input" type="file" accept=".txt,text/plain"
          disabled={!activa || cargando} onChange={elegir} />
        <p className="nota">Cada línea: <code>##d##h##m-##d##h##m:x1,y1,x2,y2,…</code>. El mes sale del
          nombre del archivo (<code>bloqueo.2612.txt</code>) o, si no lo trae, del mes en curso.
          Rige desde el siguiente corte.</p></div>
      <button type="button" className="btn btn-primary btn-block" disabled={!archivo || cargando || !activa}
        onClick={cargar}>{cargando ? 'Cargando…' : 'Cargar bloqueo'}</button>
      {error && <p role="alert" className="flota-mensaje flota-error">{error}</p>}
      {resultado && <p role="status" className="flota-mensaje">
        {numero(resultado.aceptados.length)} bloqueo(s) aplicados desde el siguiente corte.
        {resultado.rechazados.length > 0 && ` ${numero(resultado.rechazados.length)} línea(s) descartadas: `
          + resultado.rechazados.slice(0, 3).map(r => `línea ${r.numero} (${r.motivo})`).join('; ')}
      </p>}
      {bloqueos.length === 0 ? <p className="vacio">Sin bloqueos registrados.</p>
        : <ul className="lista-simple">{bloqueos.map((b, i) => <li key={`${b.inicio}-${i}`}>
          {fecha(b.inicio)} → {fecha(b.fin)} · {numero(b.nodos.length)} nodo(s)
        </li>)}</ul>}
    </Acordeon>

    <Acordeon titulo="Reiniciar operación">
      <p className="nota">Descarta los pedidos en curso y los bloqueos, y abre una operación vacía con
        la hora actual. Úselo para dejar la tabla limpia antes de una prueba.</p>
      <button type="button" className="btn btn-block" disabled={!activa || ocupado}
        onClick={alReiniciar}>Reiniciar operación</button>
    </Acordeon>
  </>;
}
