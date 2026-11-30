import React, { useMemo, useState } from 'react';
import { fecha, numero } from '../formato.js';
import PedidoNuevo from './PedidoNuevo.jsx';
import PedidoCargaMasiva from './PedidoCargaMasiva.jsx';
import BloqueosCargaMasiva from './BloqueosCargaMasiva.jsx';
import PedidoSeguimiento from './PedidoSeguimiento.jsx';
import IconoUI from '../components/IconoUI.jsx';
import EnviosOriginales from './EnviosOriginales.jsx';
import PedidosManualesLista from './PedidosManualesLista.jsx';

const ETIQUETA = {
  PLANIFICADO: ['Planificado', 'n'], EN_RUTA: ['En ruta', 'a'],
  ENTREGADO: ['Entregado', 'v'], NO_ASIGNADO: ['Sin asignar', 'r']
};

const PESTANAS = [
  ['registrados', 'Pedidos registrados'],
  ['nuevo', 'Registrar pedido'],
  ['masiva', 'Carga masiva']
];

const LIMITE = 100;

/**
 * Hoja de pedidos: cubre el mapa en lugar de reemplazar la pantalla entera. Reúne las cuatro
 * pantallas de pedidos del prototipo —gestión, alta, carga masiva y seguimiento— en pestañas,
 * para no añadir entradas al menú lateral, que sigue teniendo las cuatro vistas del caso.
 *
 * Las altas manuales se consultan al servidor; el historial operativo muestra solo lo que
 * realmente publica la corrida. La carga mensual (ventas o calles bloqueadas) afecta a las
 * siguientes corridas.
 */
export default function HojaPedidos({ ejecucion, estadosPedido, planes, periodo, mapaDatos, fuente,
  pedidosDelInstante = null, instante = null, alVerEnMapa = null, alActualizarDatos = () => {} }) {
  const [pestana, setPestana] = useState('registrados');
  const [filtro, setFiltro] = useState('');
  const [seguido, setSeguido] = useState(null);
  const [archivoMasivo, setArchivoMasivo] = useState('ventas');
  const [version, setVersion] = useState(0);
  const actualizarDatos = () => { setVersion(v => v + 1); alActualizarDatos(); };

  const filas = useMemo(() => pedidosDelInstante ?? [
    ...(ejecucion?.rutas || []).flatMap(ruta => ruta.paradas.map(pedido => ({
      ...pedido, ruta: ruta.id, vehiculo: ruta.vehiculoId,
      situacion: estadosPedido?.get(pedido.id) || 'PLANIFICADO'
    }))),
    ...(ejecucion?.noAsignados || []).map(pedido => ({
      ...pedido, ruta: '—', vehiculo: '—', situacion: 'NO_ASIGNADO'
    }))
  ], [ejecucion, estadosPedido, pedidosDelInstante]);

  const visibles = filtro ? filas.filter(f => f.situacion === filtro) : filas;
  const cuenta = situacion => filas.filter(f => f.situacion === situacion).length;
  const enSeguimiento = seguido && filas.find(f => f.id === seguido);

  return <section className="sheet-contenido">
    <div className="hoja-tabs" role="tablist" aria-label="Pantallas de pedidos">
      {PESTANAS.map(([clave, titulo]) => <button key={clave} type="button" role="tab"
        aria-selected={pestana === clave} className={pestana === clave ? 'activo' : ''}
        onClick={() => { setPestana(clave); setSeguido(null); }}>{titulo}</button>)}
    </div>

    {pestana === 'nuevo' && <PedidoNuevo almacenes={mapaDatos?.almacenes || []}
      ejecucion={ejecucion} alActualizarDatos={actualizarDatos} />}
    {pestana === 'masiva' && <>
      <div className="filtro-opciones carga-tipo" role="group" aria-label="Archivo mensual a cargar">
        {[['ventas', 'Ventas'], ['bloqueos', 'Calles bloqueadas']].map(([clave, titulo]) =>
          <button key={clave} type="button" aria-pressed={archivoMasivo === clave}
            className={archivoMasivo === clave ? 'activo' : ''}
            onClick={() => setArchivoMasivo(clave)}>{titulo}</button>)}
      </div>
      {archivoMasivo === 'ventas'
        ? <PedidoCargaMasiva periodo={periodo} alActualizarDatos={actualizarDatos} />
        : <BloqueosCargaMasiva periodo={periodo} alActualizarDatos={actualizarDatos} />}
    </>}

    {pestana === 'registrados' && (enSeguimiento
      ? <PedidoSeguimiento pedido={enSeguimiento} planes={planes}
        situacion={enSeguimiento.situacion} alVolver={() => setSeguido(null)} />
      : <>
        <PedidosManualesLista periodo={periodo} version={version} />
        <EnviosOriginales planes={planes} instante={instante || ejecucion?.reloj}
          alVerEnMapa={ejecucion ? alVerEnMapa : null} />
        <div className="kpis">
          <div className="kpi" style={{ '--k': 'var(--navy)' }}><span>CONOCIDOS HASTA ESTE INSTANTE</span><b>{numero(filas.length)}</b><IconoUI nombre="caja" className="kpi-icono" size={32} /></div>
          <div className="kpi" style={{ '--k': 'var(--success)' }}><span>ENTREGADOS HASTA ESTE INSTANTE</span><b>{numero(cuenta('ENTREGADO'))}</b><IconoUI nombre="camion" className="kpi-icono" size={32} /></div>
          <div className="kpi" style={{ '--k': 'var(--warning)' }}><span>EN RUTA</span><b>{numero(cuenta('EN_RUTA'))}</b><IconoUI nombre="enviar" className="kpi-icono" size={32} /></div>
          <div className="kpi" style={{ '--k': 'var(--brand-red)' }}><span>SIN ASIGNAR</span><b>{numero(cuenta('NO_ASIGNADO'))}</b><IconoUI nombre="persona" className="kpi-icono" size={32} /></div>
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
