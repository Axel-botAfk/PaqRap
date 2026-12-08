import React, { useRef, useState } from 'react';
import { fecha, numero } from '../formato.js';
import { parsearVentas, periodoDelNombre, MAX_ARCHIVO_BYTES, PLAZOS } from '../pedidos.js';
import { api } from '../services/api.js';
import IconoUI from '../components/IconoUI.jsx';

const MUESTRA = 50;

/**
 * Carga por archivo a la operación día a día. Usa el formato del curso, pero a diferencia de la
 * carga mensual de simulación no reemplaza nada: cada línea es un alta más, igual que el
 * formulario. Una recepción ya pasada se registra con la hora actual; una futura queda en cola
 * hasta esa hora. Volver a subir el mismo archivo no duplica pedidos.
 */
export default function PedidoCargaOperacion({ operacion, alActualizarDatos = () => {} }) {
  const [archivo, setArchivo] = useState('');
  const [texto, setTexto] = useState('');
  const [vista, setVista] = useState(null);
  const [enviando, setEnviando] = useState(false);
  const [respuesta, setRespuesta] = useState(null);
  const [error, setError] = useState('');
  const entrada = useRef(null);
  const relojOperacion = operacion?.reloj || null;
  const mesOperacion = relojOperacion ? relojOperacion.slice(0, 4) + relojOperacion.slice(5, 7) : '';

  async function tomar(evento) {
    const elegido = evento.target.files?.[0];
    setRespuesta(null);
    setError('');
    if (!elegido) return;
    try {
      if (elegido.size > MAX_ARCHIVO_BYTES) throw new Error('El archivo supera los 4 MiB permitidos.');
      const contenido = await elegido.text();
      const periodo = periodoDelNombre(elegido.name) || mesOperacion;
      const leido = parsearVentas(contenido, periodo);
      // En la operación solo valen los plazos del caso: el servidor rechaza los demás.
      const fueraDePlazo = leido.pedidos.filter(p => !PLAZOS.includes(p.horas));
      setArchivo(elegido.name);
      setTexto(contenido);
      setVista({ ...leido, periodo,
        pedidos: leido.pedidos.filter(p => PLAZOS.includes(p.horas)),
        errores: [...leido.errores, ...fueraDePlazo.map(p => ({ numero: null, linea: p.id,
          motivo: `Plazo de ${p.horas} h: en la operación solo se admiten ${PLAZOS.join(', ')} h.` }))] });
    } catch (e) {
      setArchivo('');
      setError(e.message || 'No se pudo leer el archivo.');
    }
  }

  async function registrar() {
    if (!operacion || !vista?.pedidos.length || enviando) return;
    setEnviando(true);
    setError('');
    try {
      setRespuesta(await api.cargarPedidosEnCorrida(operacion.id, archivo, texto));
      alActualizarDatos();
    } catch (e) { setError(e.message); }
    finally { setEnviando(false); }
  }

  function limpiar() {
    setVista(null); setTexto(''); setArchivo(''); setRespuesta(null); setError('');
    if (entrada.current) entrada.current.value = '';
  }

  const pasados = vista && relojOperacion
    ? vista.pedidos.filter(p => `${p.recepcion}:00` < relojOperacion.slice(0, 19)).length : 0;

  return <>
    <div className="card">
      <header><h2>ARCHIVO DE PEDIDOS PARA LA OPERACIÓN</h2>
        {vista && <button type="button" className="btn btn-secondary" disabled={enviando} onClick={limpiar}>Elegir otro</button>}
      </header>
      <div className="card-cuerpo">
        <div className="field"><label htmlFor="co-archivo">Archivo</label>
          <input id="co-archivo" ref={entrada} className="input" type="file" accept=".txt,text/plain"
            onChange={tomar} disabled={enviando || !operacion} /></div>
        <p className="nota nota-carga"><IconoUI nombre="info" size={24} /><span>Formato del curso, una línea por
          pedido: <code>##d##h##m:posX,posY,cIdCliente,qq,hl</code>. El mes sale del nombre
          (<code>ventas.202612.txt</code>) o, si no lo trae, del mes en curso
          {mesOperacion ? ` (${mesOperacion.slice(0, 4)}-${mesOperacion.slice(4)})` : ''}. Las líneas con
          hora ya pasada se registran con la hora actual; las futuras esperan a su hora.</span></p>
        {!operacion && <p className="flota-mensaje flota-error" role="alert">No hay una operación activa en el servidor.</p>}
      </div>
    </div>

    {error && <div role="alert" className="flota-mensaje flota-error">{error}</div>}

    {vista && <div className="card carga-incorporar">
      <header><h2>REGISTRAR EN LA OPERACIÓN</h2></header>
      <div className="card-cuerpo">
        {respuesta ? <div role="status" className="flota-mensaje">
          Se registraron {numero(respuesta.registrados)} pedido(s) en la operación
          {respuesta.ajustados ? `; ${numero(respuesta.ajustados)} tenían hora pasada y se registraron con la hora actual` : ''}
          {respuesta.repetidos ? `; ${numero(respuesta.repetidos)} ya se habían cargado y no se duplicaron` : ''}
          {respuesta.descartados ? `; ${numero(respuesta.descartados)} línea(s) descartadas` : ''}.
          {respuesta.ultimaRecepcion && ` Recepciones entre ${fecha(respuesta.primeraRecepcion)} y ${fecha(respuesta.ultimaRecepcion)}.`}
          {' '}Entran al plan en el corte que alcance su hora de recepción.
          {!respuesta.persistente && ' Atención: el servidor no los guarda en disco.'}
          {respuesta.errores?.length > 0 && <ul>{respuesta.errores.slice(0, 5).map((e, i) =>
            <li key={i}>Línea {e.numero || '—'}: {e.motivo}</li>)}</ul>}
        </div> : <>
          <p className="nota">Se registrarán {numero(vista.pedidos.length)} pedido(s) válidos
            {pasados ? ` (${numero(pasados)} con hora ya pasada: se registran ahora)` : ''}
            {vista.errores.length ? `; ${numero(vista.errores.length)} línea(s) con error se descartan` : ''}.</p>
          <button type="button" className="btn btn-primary"
            disabled={enviando || !operacion || vista.archivoInvalido || !vista.pedidos.length}
            onClick={registrar}>
            {enviando ? 'Registrando…' : `Registrar ${numero(vista.pedidos.length)} pedidos`}</button>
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
        <header><h2>PEDIDOS LEÍDOS</h2></header>
        {vista.pedidos.length === 0 ? <p className="vacio" style={{ margin: 16 }}>Ninguna línea del archivo resultó válida.</p>
          : <div className="tabla-wrap"><table>
            <thead><tr><th>Línea</th><th>Cliente</th><th>Destino</th><th>Cantidad</th><th>Plazo</th><th>Recepción</th></tr></thead>
            <tbody>{vista.pedidos.slice(0, MUESTRA).map(p => <tr key={p.id}>
              <td><b>{p.id}</b></td><td>{p.cliente}</td><td>{p.destino.x}, {p.destino.y}</td>
              <td>{numero(p.cantidad)}</td><td>{p.horas} h</td><td>{fecha(p.recepcion)}</td>
            </tr>)}</tbody>
          </table></div>}
        {vista.pedidos.length > MUESTRA && <div className="card-pie">Se muestran los primeros {MUESTRA} de {numero(vista.pedidos.length)} pedidos.</div>}
      </div>
    </>}
  </>;
}
