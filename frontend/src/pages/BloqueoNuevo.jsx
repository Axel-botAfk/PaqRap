import React, { useMemo, useState } from 'react';
import { fecha, numero } from '../formato.js';
import { api } from '../services/api.js';
import { useDimensionesMapa } from '../useDimensionesMapa.js';
import { BORRADOR_VACIO, lineaDelBorrador, nombreDelPeriodo, periodoDelReloj, validarLineas } from '../bloqueoManual.js';

const MODOS = [['formulario', 'Formulario'], ['linea', 'Línea del curso']];
const FILA3 = { display: 'grid', gridTemplateColumns: 'repeat(3, minmax(0, 1fr))', gap: 12, alignItems: 'end' };
const EJEMPLO = '01d01h10m-31d23h40m:23,17,28,17';

/**
 * Alta manual de bloqueos en la operación día a día. Se puede llenar un formulario (inicio, fin y
 * los vértices de la poligonal) o pegar la línea tal como la entrega el curso. En los dos casos se
 * valida en el navegador con las mismas reglas del servidor y se envía como un archivo de una sola
 * línea: el bloqueo entra al mapa en el siguiente corte y desde ahí el plan lo respeta.
 */
export default function BloqueoNuevo({ operacion, alRegistrar = () => {} }) {
  const { ancho, alto } = useDimensionesMapa();
  const [modo, setModo] = useState('formulario');
  const [borrador, setBorrador] = useState(BORRADOR_VACIO);
  const [texto, setTexto] = useState('');
  const [mes, setMes] = useState('');
  const [enviando, setEnviando] = useState(false);
  const [error, setError] = useState('');
  const [aceptado, setAceptado] = useState(null);
  const [sesion, setSesion] = useState([]);

  const periodoOperacion = periodoDelReloj(operacion?.reloj);
  const periodo = mes ? mes.replace('-', '') : periodoOperacion;
  const linea = modo === 'formulario' ? lineaDelBorrador(borrador) : texto;
  const revision = useMemo(() => (linea && linea.trim() ? validarLineas(linea, periodo, operacion?.reloj) : null),
    [linea, periodo, operacion?.reloj]);
  const listo = !!operacion && !!revision && revision.bloqueos.length > 0 && !revision.archivoInvalido;

  const tiempo = (cual, campo, valor) => {
    setAceptado(null);
    setBorrador(b => ({ ...b, [cual]: { ...b[cual], [campo]: valor } }));
  };
  const vertice = (i, campo, valor) => {
    setAceptado(null);
    setBorrador(b => ({ ...b, vertices: b.vertices.map((v, j) => (j === i ? { ...v, [campo]: valor } : v)) }));
  };
  const agregarVertice = () => setBorrador(b => ({ ...b, vertices: [...b.vertices, { x: '', y: '' }] }));
  const quitarVertice = i => setBorrador(b => ({ ...b, vertices: b.vertices.filter((_, j) => j !== i) }));
  const desdeAhora = () => {
    const m = /^\d{4}-\d{2}-(\d{2})T(\d{2}):(\d{2})/.exec(operacion?.reloj || '');
    if (!m) return;
    setAceptado(null);
    setBorrador(b => ({ ...b, inicio: { dia: String(Number(m[1])), hora: String(Number(m[2])), minuto: String(Number(m[3])) } }));
  };

  async function registrar(evento) {
    evento.preventDefault();
    if (!listo || enviando) return;
    setEnviando(true);
    setError('');
    setAceptado(null);
    try {
      const respuesta = await api.registrarBloqueos(operacion.id, nombreDelPeriodo(periodo), linea);
      setAceptado(respuesta);
      setSesion(previos => [...respuesta.aceptados.map(b => ({ ...b, linea: linea.trim() })), ...previos]);
      if (modo === 'formulario') setBorrador(BORRADOR_VACIO); else setTexto('');
      alRegistrar();
    } catch (e) { setError(e.message); }
    finally { setEnviando(false); }
  }

  return <div className="pedido-alta">
    <form className="card" onSubmit={registrar} aria-busy={enviando}>
      <header><h2>DATOS DEL BLOQUEO</h2></header>
      <fieldset className="card-cuerpo" disabled={enviando} style={{ border: 0, margin: 0, minWidth: 0 }}>
        {!operacion && <p role="alert" className="flota-mensaje flota-error">No hay una operación activa en el servidor.</p>}
        {error && <p role="alert" className="flota-mensaje flota-error">{error}</p>}
        {aceptado && <p role="status" className="flota-mensaje">
          Bloqueo confirmado por el servidor ({numero(aceptado.aceptados.length)} registrado{aceptado.aceptados.length === 1 ? '' : 's'}).
          Rige desde el siguiente corte y el plan lo respeta desde entonces (cada 20 s).
          {aceptado.rechazados?.length > 0 && ` Descartadas: ${aceptado.rechazados.map(r => `línea ${r.numero} (${r.motivo})`).join('; ')}`}
        </p>}

        <div className="filtro-opciones carga-modos" role="tablist" aria-label="Cómo escribir el bloqueo">
          {MODOS.map(([clave, titulo]) => <button key={clave} type="button" role="tab"
            aria-selected={modo === clave} className={modo === clave ? 'activo' : ''}
            onClick={() => { setModo(clave); setAceptado(null); }}>{titulo}</button>)}
        </div>

        <div className="field"><label htmlFor="b-mes">Mes del bloqueo</label>
          <input id="b-mes" className="input" type="month" value={mes || (periodoOperacion
            ? `${periodoOperacion.slice(0, 4)}-${periodoOperacion.slice(4)}` : '')}
          onChange={e => { setMes(e.target.value); setAceptado(null); }} />
          <p className="nota">Los días y horas del bloqueo son de este mes. Por defecto, el mes en curso de la operación.</p></div>

        {modo === 'formulario' ? <>
          {[['inicio', 'Inicio'], ['fin', 'Fin']].map(([cual, titulo]) => <div key={cual} className="row" style={FILA3}>
            <div className="field"><label htmlFor={`b-${cual}-dia`}>{titulo}: día</label>
              <input id={`b-${cual}-dia`} className="input" type="number" min="1" max="31" value={borrador[cual].dia}
                onChange={e => tiempo(cual, 'dia', e.target.value)} /></div>
            <div className="field"><label htmlFor={`b-${cual}-hora`}>Hora</label>
              <input id={`b-${cual}-hora`} className="input" type="number" min="0" max="24" value={borrador[cual].hora}
                onChange={e => tiempo(cual, 'hora', e.target.value)} /></div>
            <div className="field"><label htmlFor={`b-${cual}-min`}>Minuto</label>
              <input id={`b-${cual}-min`} className="input" type="number" min="0" max="59" value={borrador[cual].minuto}
                onChange={e => tiempo(cual, 'minuto', e.target.value)} /></div>
          </div>)}
          {operacion?.reloj && <p className="nota">Hora actual de la operación: {fecha(operacion.reloj)}.
            {' '}<button type="button" className="enlace-fila" onClick={desdeAhora}>Empezar ahora</button></p>}

          <p className="nota"><b>Vértices de la poligonal</b> (nodos 0 a {ancho} en X y 0 a {alto} en Y). Cada tramo debe
            ser horizontal o vertical; con dos vértices se cierra una sola calle.</p>
          {borrador.vertices.map((v, i) => <div key={i} className="row" style={FILA3}>
            <div className="field"><label htmlFor={`b-v${i}x`}>Vértice {i + 1}: X</label>
              <input id={`b-v${i}x`} className="input" type="number" min="0" max={ancho} value={v.x}
                onChange={e => vertice(i, 'x', e.target.value)} /></div>
            <div className="field"><label htmlFor={`b-v${i}y`}>Y</label>
              <input id={`b-v${i}y`} className="input" type="number" min="0" max={alto} value={v.y}
                onChange={e => vertice(i, 'y', e.target.value)} /></div>
            {borrador.vertices.length > 2 && <div className="field">
              <button type="button" className="btn btn-secondary" onClick={() => quitarVertice(i)}
                aria-label={`Quitar el vértice ${i + 1}`}>Quitar</button></div>}
          </div>)}
          <button type="button" className="btn btn-secondary" style={{ margin: "12px 0" }} onClick={agregarVertice}>Agregar vértice</button>
        </> : <div className="field"><label htmlFor="b-linea">Línea (formato del curso)</label>
          <textarea id="b-linea" className="input" rows="4" spellCheck="false" value={texto} placeholder={EJEMPLO}
            onChange={e => { setTexto(e.target.value); setAceptado(null); }} />
          <p className="nota">Una línea por bloqueo: <code>##d##h##m-##d##h##m:x1,y1,x2,y2,…</code>. Ejemplo de la
            prueba: <code>{EJEMPLO}</code>.
            {' '}<button type="button" className="enlace-fila" onClick={() => setTexto(EJEMPLO)}>Usar el ejemplo</button></p></div>}

        <button className="btn btn-primary btn-block" type="submit" disabled={!listo || enviando}>
          {enviando ? 'Registrando…' : 'Registrar bloqueo'}</button>
      </fieldset>
    </form>

    <div className="card">
      <header><h2>COMPROBACIONES</h2></header>
      <div className="card-cuerpo">
        {!revision ? <p className="nota">Complete el formulario para ver las comprobaciones.</p>
          : <ul className="chk">
            {revision.errores.length === 0 && revision.bloqueos.length > 0 && <li>
              <span className="pill v">CORRECTO</span>
              <span>{numero(revision.bloqueos.length)} bloqueo(s) válidos, de {fecha(revision.bloqueos[0].inicio)} a {fecha(revision.bloqueos[0].fin)}
                {revision.bloqueos.length === 1 ? `, ${numero(revision.bloqueos[0].nodos)} nodo(s) cerrados` : ''}.</span></li>}
            {revision.errores.map((e, i) => <li key={i}><span className="pill r">ERROR</span>
              <span>{e.numero ? `Línea ${e.numero}: ` : ''}{e.motivo}</span></li>)}
          </ul>}
      </div>

      {sesion.length > 0 && <>
        <header><h2>EN ESTA SESIÓN · {numero(sesion.length)}</h2></header>
        <div className="tabla-wrap"><table>
          <thead><tr><th>Inicio</th><th>Fin</th><th>Nodos</th><th>Línea</th></tr></thead>
          <tbody>{sesion.map((b, i) => <tr key={`${b.inicio}-${i}`}>
            <td>{fecha(b.inicio)}</td><td>{fecha(b.fin)}</td><td>{numero(b.nodos.length)}</td><td><code>{b.linea}</code></td>
          </tr>)}</tbody>
        </table></div>
      </>}
    </div>
  </div>;
}
