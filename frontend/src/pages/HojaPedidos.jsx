import React, { useEffect, useMemo, useState } from 'react';
import { api } from '../services/api.js';
import PedidoCargaOperacion from './PedidoCargaOperacion.jsx';
import { fecha, numero } from '../formato.js';
import PedidoNuevo from './PedidoNuevo.jsx';
import CargaMasiva from './CargaMasiva.jsx';
import PedidoSeguimiento from './PedidoSeguimiento.jsx';
import IconoUI from '../components/IconoUI.jsx';
import EnviosOriginales from './EnviosOriginales.jsx';
import PedidosManualesLista from './PedidosManualesLista.jsx';
import HojaBloqueos from './HojaBloqueos.jsx';

const ETIQUETA = {
  PLANIFICADO: ['Planificado', 'n'], EN_RUTA: ['En ruta', 'a'],
  ENTREGADO: ['Entregado', 'v'], NO_ASIGNADO: ['Sin asignar', 'r'], VENCIDO: ['Vencido', 'r']
};

const PESTANAS = [
  ['registrados', 'Pedidos registrados'],
  ['nuevo', 'Registrar pedido'],
  ['masiva', 'Carga masiva'],
  ['bloqueos', 'Bloqueos']
];

const LIMITE = 100;
const ACTIVA = corrida => ['EN_CURSO', 'PAUSADA', 'PENDIENTE'].includes(corrida?.estado);

/**
 * Hoja de pedidos: cubre el mapa en lugar de reemplazar la pantalla entera. Reúne las cuatro
 * pantallas de pedidos del prototipo —gestión, alta, carga masiva y seguimiento— en pestañas,
 * para no añadir entradas al menú lateral, que sigue teniendo las cuatro vistas del caso.
 *
 * Las altas manuales se consultan al servidor; el historial operativo muestra solo lo que
 * realmente publica la corrida. La carga mensual afecta a las siguientes corridas.
 */
export default function HojaPedidos({ ejecucion, estadosPedido, planes, periodo, mapaDatos, fuente,
  pedidosDelInstante = null, instante = null, alVerEnMapa = null, alActualizarDatos = () => {} }) {
  // A dónde van las altas: la operación día a día o los datos de simulación. Por defecto la
  // operación, salvo que se llegue desde una corrida de simulación.
  const [destino, setDestino] = useState(() => ejecucion?.escenario
    && ejecucion.escenario !== 'OPERACION_DIARIA' ? 'simulacion' : 'operacion');
  const enOperacion = destino === 'operacion';
  // La operación se busca en el servidor: esta pantalla funciona en otro equipo sin abrir el mapa.
  const [operacion, setOperacion] = useState(null);
  useEffect(() => {
    let activo = true;
    const buscar = () => api.activas('OPERACION_DIARIA')
      .then(lista => { if (activo) setOperacion(lista.find(ACTIVA) || null); })
      .catch(() => { if (activo) setOperacion(null); });
    buscar();
    const intervalo = setInterval(buscar, 5000);
    return () => { activo = false; clearInterval(intervalo); };
  }, []);
  const mesOperacion = operacion?.reloj ? operacion.reloj.slice(0, 4) + operacion.reloj.slice(5, 7) : '';
  // La tabla del instante solo describe la operación si el mapa la está siguiendo.
  const ejecucionDelDestino = enOperacion
    ? (ejecucion?.escenario === 'OPERACION_DIARIA' ? ejecucion : null)
    : (ejecucion?.escenario !== 'OPERACION_DIARIA' ? ejecucion : null);
  const [pestana, setPestana] = useState('registrados');
  const [filtro, setFiltro] = useState('');
  const [seguido, setSeguido] = useState(null);
  const [version, setVersion] = useState(0);
  const actualizarDatos = () => { setVersion(v => v + 1); alActualizarDatos(); };

  const filas = useMemo(() => !ejecucionDelDestino ? [] : pedidosDelInstante ?? [
    ...(ejecucionDelDestino.rutas || []).flatMap(ruta => ruta.paradas.map(pedido => ({
      ...pedido, ruta: ruta.id, vehiculo: ruta.vehiculoId,
      situacion: estadosPedido?.get(pedido.id) || 'PLANIFICADO'
    }))),
    ...(ejecucionDelDestino.noAsignados || []).map(pedido => ({
      ...pedido, ruta: '—', vehiculo: '—', situacion: 'NO_ASIGNADO'
    }))
  ], [ejecucionDelDestino, estadosPedido, pedidosDelInstante]);

  const visibles = filtro ? filas.filter(f => f.situacion === filtro) : filas;
  const cuenta = situacion => filas.filter(f => f.situacion === situacion).length;
  const enSeguimiento = seguido && filas.find(f => f.id === seguido);

  return <section className="sheet-contenido">
    <div className="destino-pedidos" role="radiogroup" aria-label="Destino de los pedidos">
      <span>Destino:</span>
      {[['operacion', 'Operación día a día'], ['simulacion', 'Simulación']].map(([valor, texto]) =>
        <label key={valor}><input type="radio" name="destino-pedidos" value={valor}
          checked={destino === valor} onChange={() => { setDestino(valor); setSeguido(null); }} /> {texto}</label>)}
      <span className="nota">{enOperacion
        ? (operacion ? `Operación en curso desde ${fecha(operacion.inicio)}.` : 'No hay una operación activa en el servidor.')
        : 'Altas y cargas mensuales para las corridas de simulación.'}</span>
    </div>
    <div className="hoja-tabs" role="tablist" aria-label="Pantallas de pedidos">
      {PESTANAS.map(([clave, titulo]) => <button key={clave} type="button" role="tab"
        aria-selected={pestana === clave} className={pestana === clave ? 'activo' : ''}
        onClick={() => { setPestana(clave); setSeguido(null); }}>{titulo}</button>)}
    </div>

    {pestana === 'nuevo' && <PedidoNuevo key={destino} almacenes={mapaDatos?.almacenes || []}
      ejecucion={ejecucionDelDestino} operacion={operacion} modoOperacion={enOperacion}
      alActualizarDatos={actualizarDatos} />}
    {pestana === 'masiva' && (enOperacion
      ? <PedidoCargaOperacion operacion={operacion} alActualizarDatos={actualizarDatos} />
      : <CargaMasiva fuente={fuente} periodo={periodo} alActualizarDatos={actualizarDatos} />)}

    {pestana === 'bloqueos' && <HojaBloqueos enOperacion={enOperacion} operacion={operacion}
      fuente={fuente} periodo={periodo} alActualizarDatos={actualizarDatos} />}

    {pestana === 'registrados' && (enSeguimiento
      ? <PedidoSeguimiento pedido={enSeguimiento} planes={planes}
        situacion={enSeguimiento.situacion} alVolver={() => setSeguido(null)} />
      : <>
        <PedidosManualesLista periodo={enOperacion ? mesOperacion : periodo} version={version}
          operacion={enOperacion} />
        {ejecucionDelDestino ? <EnviosOriginales planes={planes} instante={instante || ejecucionDelDestino.reloj}
          alVerEnMapa={alVerEnMapa} />
          : enOperacion && <p className="nota">Abre el mapa de <b>Operación</b> para ver la situación de
            cada pedido (planificado, en ruta, entregado).</p>}
        <div className="kpis">
          <div className="kpi" style={{ '--k': 'var(--navy)' }}><span>CONOCIDOS HASTA ESTE INSTANTE</span><b>{numero(filas.length)}</b><IconoUI nombre="caja" className="kpi-icono" size={32} /></div>
          <div className="kpi" style={{ '--k': 'var(--success)' }}><span>ENTREGADOS HASTA ESTE INSTANTE</span><b>{numero(cuenta('ENTREGADO'))}</b><IconoUI nombre="auto" className="kpi-icono" size={32} /></div>
          <div className="kpi" style={{ '--k': 'var(--warning)' }}><span>EN RUTA</span><b>{numero(cuenta('EN_RUTA'))}</b><IconoUI nombre="enviar" className="kpi-icono" size={32} /></div>
          <div className="kpi" style={{ '--k': 'var(--brand-red)' }}><span>SIN ASIGNAR</span><b>{numero(cuenta('NO_ASIGNADO'))}</b><IconoUI nombre="persona" className="kpi-icono" size={32} /></div>
          <div className="kpi" style={{ '--k': 'var(--brand-red)' }}><span>VENCIDOS</span><b>{numero(cuenta('VENCIDO'))}</b><IconoUI nombre="campana" className="kpi-icono" size={32} /></div>
        </div>

        <div className="card">
          <header>
            <h2>PEDIDOS DEL INSTANTE</h2>
            <div className="filtro-opciones">
              <button type="button" className={filtro === '' ? 'activo' : ''} onClick={() => setFiltro('')}>Todos</button>
              {Object.entries(ETIQUETA).map(([valor, [texto]]) => <button key={valor} type="button"
                className={filtro === valor ? 'activo' : ''} onClick={() => setFiltro(valor)}>{texto}</button>)}
            </div>
          </header>
          {visibles.length === 0
            ? <p className="vacio" style={{ margin: 16 }}>No hay pedidos que mostrar.</p>
            : <div className="tabla-wrap"><table>
              <thead><tr><th>Pedido</th><th>Destino</th><th>Cantidad</th><th>Unidad</th><th>Ruta</th><th>Situación</th><th>Plazo</th><th /></tr></thead>
              <tbody>{visibles.slice(0, LIMITE).map((pedido, indice) => <tr key={`${pedido.id}-${indice}`}>
                <td><b>{pedido.id}</b></td>
                <td>{pedido.destino?.x}, {pedido.destino?.y}</td>
                <td>{numero(pedido.cantidad)}</td>
                <td>{pedido.vehiculo}</td>
                <td>{pedido.ruta}</td>
                <td><span className={`pill ${ETIQUETA[pedido.situacion][1]}`}>{ETIQUETA[pedido.situacion][0]}</span></td>
                <td>{fecha(pedido.fechaLimite)}</td>
                <td><button type="button" className="enlace-fila"
                  onClick={() => setSeguido(pedido.id)}>Seguir</button></td>
              </tr>)}</tbody>
            </table></div>}
        </div>
      </>)}
  </section>;
}
