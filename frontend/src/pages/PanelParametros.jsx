import React, { useCallback, useEffect, useState } from 'react';
import { api } from '../services/api.js';
import { duracionTexto } from '../averias.js';
import { umbralesDeServidor, umbralesParaServidor, errorDeMapa, errorDeAveria } from '../parametros.js';
import PanelUmbrales from './PanelUmbrales.jsx';
import IconoUI from '../components/IconoUI.jsx';

/**
 * Parámetros del sistema: lo que antes solo se podía cambiar en el código (B01, B06 a B09).
 * Es una hoja aparte del mapa —no se superpone a nada—: dimensiones del mapa, rangos del semáforo
 * y atributos de las averías, cada uno con su valor por defecto a un clic.
 *
 * Con el servidor en modo archivos (sin base de datos) los valores del caso se muestran pero no se
 * pueden guardar; solo los cortes del semáforo siguen recordándose en este navegador.
 */
const TIPOS = [
  ['TIPO_1', 'Tipo 1', 'Reparación en sitio: la unidad sigue su ruta donde estaba.'],
  ['TIPO_2', 'Tipo 2', 'La unidad vuelve al almacén central; reingresa al final del turno siguiente.'],
  ['TIPO_3', 'Tipo 3', 'Mantenimiento prolongado: días de taller y reingreso a una hora fija.']
];

const texto = valor => (valor === null || valor === undefined ? '' : String(valor));
const numeroODesconocido = valor => (valor === '' ? NaN : Number(valor));

function borradorDeAverias(averias) {
  return Object.fromEntries((averias || []).map(a => [a.codigo, {
    permanencia: texto(a.permanenciaMinutos), regresa: Boolean(a.regresaAlCentral),
    dias: texto(a.diasTaller), hora: texto(a.horaReingreso)
  }]));
}

export default function PanelParametros({ alCambiar = () => {}, umbralesLocales, alGuardarUmbralesLocales,
  alRestablecerUmbralesLocales }) {
  const [datos, setDatos] = useState(null);
  const [error, setError] = useState('');
  const [ocupado, setOcupado] = useState(false);
  const [mapa, setMapa] = useState({ ancho: '', alto: '' });
  const [averias, setAverias] = useState({});
  const [avisos, setAvisos] = useState({});

  const aplicar = useCallback(respuesta => {
    setDatos(respuesta);
    setMapa({ ancho: texto(respuesta.mapa.anchoKm), alto: texto(respuesta.mapa.altoKm) });
    setAverias(borradorDeAverias(respuesta.averias));
    alCambiar(respuesta);
  }, [alCambiar]);

  useEffect(() => {
    let activo = true;
    api.parametros().then(r => { if (activo) aplicar(r); })
      .catch(e => { if (activo) setError(e.message); });
    return () => { activo = false; };
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, []);

  /** Ejecuta una escritura: bloquea los botones, muestra el error del servidor o el aviso de éxito. */
  async function guardar(zona, accion, exito) {
    setOcupado(true);
    setError('');
    setAvisos(actual => ({ ...actual, [zona]: '' }));
    try {
      aplicar(await accion());
      setAvisos(actual => ({ ...actual, [zona]: exito }));
    } catch (e) {
      setAvisos(actual => ({ ...actual, [zona]: e.message }));
    } finally {
      setOcupado(false);
    }
  }

  if (!datos) {
    return <section className="sheet-contenido"><div className="card"><div className="card-cuerpo">
      {error ? <p className="nota nota-aviso" role="alert">{error}</p>
        : <p className="nota" role="status">Cargando parámetros…</p>}
    </div></div></section>;
  }

  const editable = datos.editable;
  const m = datos.mapa;
  const minimoMapa = { ancho: m.minimoAnchoKm, alto: m.minimoAltoKm };
  const errorMapa = errorDeMapa(numeroODesconocido(mapa.ancho), numeroODesconocido(mapa.alto), minimoMapa, m.maximoLadoKm);
  const mapaIgual = Number(mapa.ancho) === m.anchoKm && Number(mapa.alto) === m.altoKm;
  const mapaPorOmision = m.anchoKm === m.defectoAnchoKm && m.altoKm === m.defectoAltoKm;

  function enviarMapa(evento) {
    evento.preventDefault();
    if (errorMapa) { setAvisos(a => ({ ...a, mapa: errorMapa })); return; }
    guardar('mapa', () => api.guardarMapa(Number(mapa.ancho), Number(mapa.alto)),
      'Dimensiones guardadas. Se aplicarán cuando se reinicie el servidor.');
  }

  function datosDeAveria(codigo, usaTaller) {
    const b = averias[codigo] || {};
    return { permanenciaMinutos: numeroODesconocido(b.permanencia), regresaAlCentral: Boolean(b.regresa),
      diasTaller: usaTaller ? numeroODesconocido(b.dias) : null,
      horaReingreso: usaTaller ? numeroODesconocido(b.hora) : null };
  }

  function enviarAveria(evento, codigo, usaTaller) {
    evento.preventDefault();
    const cuerpo = datosDeAveria(codigo, usaTaller);
    const falla = errorDeAveria(cuerpo, usaTaller);
    if (falla) { setAvisos(a => ({ ...a, [codigo]: falla })); return; }
    guardar(codigo, () => api.guardarAveria(codigo, cuerpo),
      'Guardado. Rige para las averías que se registren desde ahora.');
  }

  const cambiarAveria = (codigo, campo, valor) => setAverias(actual => ({
    ...actual, [codigo]: { ...actual[codigo], [campo]: valor }
  }));

  const umbrales = editable ? umbralesDeServidor(datos.semaforo) : umbralesLocales;
  const guardarSemaforo = valores => guardar('semaforo', async () => {
    let respuesta = datos;
    for (const fila of umbralesParaServidor(valores)) {
      respuesta = await api.guardarSemaforo(fila.tipo, fila.corteBajo, fila.corteAlto);
    }
    return respuesta;
  }, 'Rangos guardados; todos los semáforos de la pantalla ya los usan.');
  const averiasPorOmision = datos.averias.every(a => a.permanenciaMinutos === a.defectoPermanenciaMinutos
    && a.regresaAlCentral === a.defectoRegresaAlCentral && (a.diasTaller ?? null) === (a.defectoDiasTaller ?? null)
    && (a.horaReingreso ?? null) === (a.defectoHoraReingreso ?? null));

  return <section className="sheet-contenido parametros">
    {!editable && <p className="parametros-aviso" role="status">
      <IconoUI nombre="info" size={18} />
      <span>Este servidor trabaja con archivos y no con la base de datos: se muestran los valores del caso
        y no se pueden modificar. Con la base activa (perfil mysql) todos se guardan allí.</span></p>}
    {error && <p className="nota nota-aviso" role="alert">{error}</p>}

    <div className="parametros-rejilla">
      <div className="card">
        <header><h2><IconoUI nombre="ubicacion" size={20} /> DIMENSIONES DEL MAPA</h2>
          <span className="muted">Por defecto {m.defectoAnchoKm} × {m.defectoAltoKm} km</span></header>
        <div className="card-cuerpo">
          <form onSubmit={enviarMapa} noValidate>
            <div className="row">
              <div className="field"><label htmlFor="par-ancho">Ancho (km)</label>
                <input id="par-ancho" className="input" type="number" min="1" max={m.maximoLadoKm} step="1"
                  value={mapa.ancho} disabled={!editable || ocupado}
                  onChange={e => setMapa(a => ({ ...a, ancho: e.target.value }))} /></div>
              <div className="field"><label htmlFor="par-alto">Alto (km)</label>
                <input id="par-alto" className="input" type="number" min="1" max={m.maximoLadoKm} step="1"
                  value={mapa.alto} disabled={!editable || ocupado}
                  onChange={e => setMapa(a => ({ ...a, alto: e.target.value }))} /></div>
            </div>
            <p className="nota">Los nodos van de 0 a {mapa.ancho || m.anchoKm} en X y de 0 a {mapa.alto || m.altoKm} en Y,
              con aristas de 1 km. No puede ser menor que los datos ya cargados ({m.minimoAnchoKm} × {m.minimoAltoKm} km).</p>
            {m.requiereReinicio && <p className="parametros-aviso" role="status"><IconoUI nombre="info" size={18} />
              <span>Guardado: {m.anchoKm} × {m.altoKm} km. El servidor sigue usando {m.enUsoAnchoKm} × {m.enUsoAltoKm} km
                y cambiará al reiniciarse; hasta entonces el mapa y las validaciones no cambian.</span></p>}
            <div className="acciones">
              <button className="btn btn-primary" type="submit"
                disabled={!editable || ocupado || mapaIgual}>Guardar dimensiones</button>
              <button className="btn" type="button" disabled={!editable || ocupado || mapaPorOmision}
                onClick={() => guardar('mapa', () => api.restablecerParametros('mapa'),
                  'Valores por defecto restablecidos. Se aplicarán cuando se reinicie el servidor.')}>Restablecer</button>
            </div>
            {avisos.mapa && <p className="nota nota-aviso" role="status">{avisos.mapa}</p>}
          </form>
        </div>
      </div>

      <div className="card">
        <header><h2><IconoUI nombre="metricas" size={20} /> RANGOS DEL SEMÁFORO</h2>
          <span className="muted">{editable ? 'Se guardan en la base' : 'Solo en este navegador'}</span></header>
        <div className="card-cuerpo">
          <PanelUmbrales umbrales={umbrales}
            alGuardar={editable ? guardarSemaforo : valores => {
              alGuardarUmbralesLocales(valores);
              setAvisos(a => ({ ...a, semaforo: 'Rangos guardados en este navegador; todos los semáforos ya los usan.' }));
            }}
            alRestablecer={editable ? () => guardar('semaforo', () => api.restablecerParametros('semaforo'),
              'Valores por defecto restablecidos.') : () => {
              alRestablecerUmbralesLocales();
              setAvisos(a => ({ ...a, semaforo: 'Valores por defecto restablecidos.' }));
            }} />
          {avisos.semaforo && <p className="nota nota-aviso" role="status">{avisos.semaforo}</p>}
          <p className="nota">Son porcentajes de la capacidad (unidades) o del stock
            inicial (almacenes). El «vacío» es siempre 0 %.</p>
        </div>
      </div>

      <div className="card parametros-averias">
        <header><h2><IconoUI nombre="averias" size={20} /> ATRIBUTOS DE LAS AVERÍAS</h2>
          <button className="btn" type="button" disabled={!editable || ocupado || averiasPorOmision}
            onClick={() => guardar('averias', () => api.restablecerParametros('averias'),
              'Valores por defecto restablecidos.')}>Restablecer los tres tipos</button></header>
        <div className="card-cuerpo">
          <p className="nota">Un cambio rige para las averías que se registren desde ahora; las que ya están en curso
            conservan la regla con la que se registraron.</p>
          <div className="parametros-tipos">
            {TIPOS.map(([codigo, titulo, descripcion]) => {
              const fila = datos.averias.find(a => a.codigo === codigo);
              if (!fila) return null;
              const b = averias[codigo] || {};
              return <form key={codigo} className="parametros-tipo" noValidate
                onSubmit={e => enviarAveria(e, codigo, fila.usaTaller)}>
                <h3>{titulo}</h3>
                <p className="nota">{descripcion}</p>
                <div className="field"><label htmlFor={`av-${codigo}-perm`}>Permanencia en el lugar (minutos)</label>
                  <input id={`av-${codigo}-perm`} className="input" type="number" min="1" max="10080" step="1"
                    value={b.permanencia ?? ''} disabled={!editable || ocupado}
                    onChange={e => cambiarAveria(codigo, 'permanencia', e.target.value)} />
                  <p className="nota">{Number(b.permanencia) >= 1 ? `= ${duracionTexto(b.permanencia)}` : ' '}
                    {' '}· por defecto {duracionTexto(fila.defectoPermanenciaMinutos)}</p></div>
                <label className="parametros-check"><input type="checkbox" checked={Boolean(b.regresa)}
                  disabled={!editable || ocupado} onChange={e => cambiarAveria(codigo, 'regresa', e.target.checked)} />
                  Pasa al almacén central al terminar la permanencia</label>
                {fila.usaTaller && <div className="row">
                  <div className="field"><label htmlFor={`av-${codigo}-dias`}>Días de taller</label>
                    <input id={`av-${codigo}-dias`} className="input" type="number" min="1" max="30" step="1"
                      value={b.dias ?? ''} disabled={!editable || ocupado}
                      onChange={e => cambiarAveria(codigo, 'dias', e.target.value)} /></div>
                  <div className="field"><label htmlFor={`av-${codigo}-hora`}>Hora de reingreso (0 a 23)</label>
                    <input id={`av-${codigo}-hora`} className="input" type="number" min="0" max="23" step="1"
                      value={b.hora ?? ''} disabled={!editable || ocupado}
                      onChange={e => cambiarAveria(codigo, 'hora', e.target.value)} /></div>
                </div>}
                <div className="acciones">
                  <button className="btn btn-primary" type="submit" disabled={!editable || ocupado}>Guardar {titulo.toLowerCase()}</button>
                </div>
                {avisos[codigo] && <p className="nota nota-aviso" role="status">{avisos[codigo]}</p>}
              </form>;
            })}
          </div>
          {avisos.averias && <p className="nota nota-aviso" role="status">{avisos.averias}</p>}
        </div>
      </div>
    </div>
  </section>;
}
