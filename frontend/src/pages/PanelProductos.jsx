import React, { useMemo, useState } from 'react';
import { numero, fecha } from '../formato.js';
import { enviosEn, agruparOriginales } from '../envios.js';
import IconoUI from '../components/IconoUI.jsx';

const ESTADOS = { PLANIFICADO: 'Planificado', EN_RUTA: 'En ruta', ENTREGADO: 'Entregado', NO_ASIGNADO: 'Sin asignar' };

/** Lista del instante visible, sin adelantarse al historial ni generar datos de demostración. */
export default function PanelProductos({ indicadores = [], pedidos = [], planes = [], instante = null, alSeleccionarEnvio, alAbrirPedidos }) {
  const [busqueda, setBusqueda] = useState('');
  const [estado, setEstado] = useState('');
  const [limite, setLimite] = useState(30);
  const corte = instante?.slice(0, 16);
  const asignaciones = useMemo(() => new Map(enviosEn(planes, corte).map(f => [f.id, f])), [planes, corte]);
  const grupos = useMemo(() => agruparOriginales(pedidos.map(p => {
    const f = asignaciones.get(p.id);
    const vigente = p.situacion !== 'NO_ASIGNADO' ? f : null;
    return { ...p, original: f?.original || p.idOriginal || p.id,
      unidad: vigente?.unidad || p.vehiculo, ruta: vigente?.ruta || p.ruta,
      almacen: vigente?.almacen, salida: vigente?.salida, llegada: vigente?.llegada,
      entregaReal: vigente?.entregaReal, productos: p.cantidad };
  }).filter(p => (!estado || p.situacion === estado)
    && `${p.id} ${p.original} ${p.unidad || ''}`.toLowerCase().includes(busqueda.trim().toLowerCase()))),
  [pedidos, asignaciones, busqueda, estado]);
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
    {!grupos.length ? <p className="vacio">No hay productos en pedidos para esta consulta.</p>
      : <div className="productos-envios">{grupos.slice(0, limite).map(g => <details key={g.id} className="producto-envio">
        <summary><b>{g.id}</b><span>{numero(g.productos)} producto(s) P · {g.fracciones.length} fracción(es)</span></summary>
        <button type="button" className="enlace-fila producto-todas-rutas"
          onClick={() => alSeleccionarEnvio({ tipo: 'original', id: g.id })}>Ver todas las rutas del envío</button>
        {g.fracciones.map(p => <article className="producto-fraccion" key={p.id}>
          <b>{p.id} · {numero(p.cantidad)} producto(s) P</b>
          <span>{ESTADOS[p.situacion] || 'Sin estado publicado'}</span>
          <dl>
            <div><dt>Unidad / ruta</dt><dd>{p.unidad || '—'} / {p.ruta || '—'}</dd></div>
            <div><dt>Origen → destino</dt><dd>{p.almacen || '—'} → {p.destino ? `(${p.destino.x}, ${p.destino.y})` : '—'}</dd></div>
            <div><dt>Salida publicada</dt><dd>{fecha(p.salida)}</dd></div>
            <div><dt>Llegada publicada</dt><dd>{fecha(p.llegada)}</dd></div>
          </dl>
          {p.llegada && <small>{p.entregaReal ? 'Entrega observada' : 'Horario previsto; puede cambiar al replanificar'}</small>}
          {p.situacion !== 'NO_ASIGNADO' && <button type="button" className="enlace-fila"
            onClick={() => alSeleccionarEnvio({ tipo: 'fraccion', id: p.id })}>Ver ruta de esta fracción</button>}
        </article>)}
      </details>)}</div>}
    {grupos.length > limite && <button type="button" className="btn btn-secondary btn-block"
      onClick={() => setLimite(n => n + 30)}>Mostrar 30 envíos más</button>}
    <button type="button" className="btn btn-secondary btn-block" onClick={alAbrirPedidos}>
      Abrir pedidos y fracciones</button>
  </div>;
}
