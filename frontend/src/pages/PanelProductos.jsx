import React, { useMemo, useState } from 'react';
import { numero } from '../formato.js';
import IconoUI from '../components/IconoUI.jsx';

const ESTADOS = { PLANIFICADO: 'Planificado', EN_RUTA: 'En ruta', ENTREGADO: 'Entregado', NO_ASIGNADO: 'Sin asignar' };

/** Lista del instante visible, sin adelantarse al historial ni generar datos de demostración. */
export default function PanelProductos({ indicadores = [], pedidos = [], alSeleccionarEnvio, alAbrirPedidos }) {
  const [busqueda, setBusqueda] = useState('');
  const [estado, setEstado] = useState('');
  const [limite, setLimite] = useState(30);
  const visibles = useMemo(() => pedidos.filter(p =>
    (!estado || p.situacion === estado)
    && `${p.id} ${p.idOriginal || ''} ${p.vehiculo || ''}`.toLowerCase().includes(busqueda.trim().toLowerCase())),
  [pedidos, busqueda, estado]);
  return <div className="panel-productos-contenido">
    <div className="productos-rejilla">{indicadores.map(dato => <div className="productos-celda" key={dato.clave}>
      <span className="productos-etiqueta"><IconoUI nombre={dato.icono} size={13} />{dato.etiqueta}</span>
      <b>{numero(dato.productos)}</b><small>{numero(dato.pedidos)} pedido(s)</small>
    </div>)}</div>
    <p className="nota">Producto P · cantidades y envíos conocidos hasta el instante visible.</p>
    <label className="field">Buscar pedido o unidad<input className="input" type="search"
      value={busqueda} onChange={e => { setBusqueda(e.target.value); setLimite(30); }} /></label>
    <label className="field">Situación del pedido<select className="input" value={estado}
      onChange={e => { setEstado(e.target.value); setLimite(30); }}>
      <option value="">Todas las situaciones</option>
      {Object.entries(ESTADOS).map(([valor, texto]) => <option key={valor} value={valor}>{texto}</option>)}
    </select></label>
    {!visibles.length ? <p className="vacio">No hay productos en pedidos para esta consulta.</p>
      : <ul className="productos-lista">{visibles.slice(0, limite).map(p => <li key={p.id}>
        <div><b>{p.id}</b><span>{numero(p.cantidad)} producto(s) P · {ESTADOS[p.situacion] || 'Sin estado publicado'}</span>
          <small>{p.vehiculo && p.vehiculo !== '—' ? `Unidad ${p.vehiculo}` : 'Sin unidad asignada'}
            {p.destino && ` · (${p.destino.x}, ${p.destino.y})`}</small></div>
        {p.situacion !== 'NO_ASIGNADO' && <button type="button" className="enlace-fila"
          onClick={() => alSeleccionarEnvio({ tipo: 'fraccion', id: p.id })}>Ver ruta</button>}
      </li>)}</ul>}
    {visibles.length > limite && <button type="button" className="btn btn-secondary btn-block"
      onClick={() => setLimite(n => n + 30)}>Mostrar 30 más</button>}
    <button type="button" className="btn btn-secondary btn-block" onClick={alAbrirPedidos}>
      Abrir pedidos y fracciones</button>
  </div>;
}
