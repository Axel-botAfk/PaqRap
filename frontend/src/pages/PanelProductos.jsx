import React, { useMemo, useState } from 'react';
import { numero, hora } from '../formato.js';
import { enviosEn, agruparOriginales, identificadoresDeProductos, etiquetaPedido } from '../envios.js';

const ESTADOS = { EN_RUTA: 'En ruta', PLANIFICADO: 'Planificado', NO_ASIGNADO: 'Por planificar', ENTREGADO: 'Entregado',
  VENCIDO: 'Vencido' };
const ORDEN_ESTADO = { VENCIDO: 0, EN_RUTA: 1, PLANIFICADO: 2, NO_ASIGNADO: 3, ENTREGADO: 4 };

/**
 * Envíos y productos del instante visible, dentro del riel (no tapa el mapa). Cada envío muestra
 * destino, cantidad, horario y unidades; al abrirlo, una línea por unidad de transporte con su
 * ruta, salida y llegada, cantidad e identificadores de producto. «Ver en el mapa» resalta todas
 * las rutas del envío.
 */
export default function PanelProductos({ pedidos = [], planes = [], instante = null,
  seleccionEnvio = null, alSeleccionarEnvio = () => {} }) {
  const [busqueda, setBusqueda] = useState('');
  const [estado, setEstado] = useState('');
  const [abierto, setAbierto] = useState(null);
  const [limite, setLimite] = useState(30);
  const corte = instante?.slice(0, 16);
  const asignaciones = useMemo(() => new Map(enviosEn(planes, corte).map(f => [f.id, f])), [planes, corte]);
  const grupos = useMemo(() => agruparOriginales(pedidos.map(p => {
    const f = asignaciones.get(p.id);
    const vigente = p.situacion !== 'NO_ASIGNADO' ? f : null;
    return { ...p, original: f?.original || p.idOriginal || p.id,
      unidad: vigente?.unidad || p.vehiculo, ruta: vigente?.ruta || p.ruta,
      salida: vigente?.salida, llegada: vigente?.llegada, productos: p.cantidad };
  })).map(g => {
    // Situación del envío: la de su fracción más atrasada (lo que aún falta resolver).
    const situacion = g.fracciones.map(f => f.situacion)
      .sort((a, b) => (ORDEN_ESTADO[a] ?? 9) - (ORDEN_ESTADO[b] ?? 9))[0];
    const salidas = g.fracciones.map(f => f.salida).filter(Boolean).sort();
    const llegadas = g.fracciones.map(f => f.llegada).filter(Boolean).sort();
    return { ...g, situacion, destino: g.fracciones[0]?.destino,
      salida: salidas[0] || null, llegada: llegadas.at(-1) || null,
      unidades: [...new Set(g.fracciones.map(f => f.unidad).filter(Boolean))],
      ids: identificadoresDeProductos(g.id, g.fracciones) };
  }).sort((a, b) => (ORDEN_ESTADO[a.situacion] ?? 9) - (ORDEN_ESTADO[b.situacion] ?? 9)
    || String(a.id).localeCompare(String(b.id), 'es', { numeric: true })),
  [pedidos, asignaciones]);
  const texto = busqueda.trim().toLowerCase();
  const visibles = grupos.filter(g => (!estado || g.situacion === estado)
    && (!texto || `${g.id} ${g.unidades.join(' ')} ${g.fracciones.map(f => f.id).join(' ')}`
      .toLowerCase().includes(texto)));

  if (!instante) return <p className="vacio">Inicia una corrida para ver sus envíos.</p>;
  return <div className="envios-panel">
    <div className="envios-busqueda">
      <input className="input" type="search" placeholder="Pedido o UT" aria-label="Buscar pedido o unidad"
        value={busqueda} onChange={e => { setBusqueda(e.target.value); setLimite(30); }} />
      <select className="input" aria-label="Situación" value={estado}
        onChange={e => { setEstado(e.target.value); setLimite(30); }}>
        <option value="">Todos</option>
        {Object.entries(ESTADOS).map(([valor, nombre]) => <option key={valor} value={valor}>{nombre}</option>)}
      </select>
    </div>
    {!visibles.length ? <p className="vacio">Sin envíos para esta consulta.</p>
      : <ul className="envios-lista">{visibles.slice(0, limite).map(g => {
        const expandido = abierto === g.id;
        const marcado = seleccionEnvio?.tipo === 'original' && seleccionEnvio.id === g.id;
        const unidades = g.unidades.length > 1 ? `${g.unidades.length} UT` : g.unidades[0] || 'sin UT';
        return <li key={g.id} className={`envio ${expandido ? 'envio-abierto' : ''} ${marcado ? 'envio-marcado' : ''}`}>
          <button type="button" className="envio-cabecera" aria-expanded={expandido}
            onClick={() => setAbierto(expandido ? null : g.id)}>
            <span className="l1"><b title={g.id}>{etiquetaPedido(g.id)}</b>
              <span className={`envio-estado envio-${(g.situacion || '').toLowerCase()}`}>{ESTADOS[g.situacion] || '—'}</span>
              <span className="num">{numero(g.productos)} u.</span></span>
            <span className="l2">{g.destino ? `→ (${g.destino.x}, ${g.destino.y})` : '—'}
              {g.salida ? ` · ${hora(g.salida)}–${hora(g.llegada)}` : ''} · {unidades}</span>
          </button>
          {expandido && <div className="envio-detalle">
            {g.fracciones.map(f => <div key={f.id} className="envio-tramo">
              <span className="l1"><b>{f.unidad || 'Sin UT'}</b><span>{f.ruta || 'sin ruta'}</span>
                <span className="num">{f.salida ? `${hora(f.salida)} → ${hora(f.llegada)}` : '—'}</span></span>
              <span className="l2">{numero(f.cantidad)} u. · {g.ids.get(f.id) || '—'}</span>
            </div>)}
            {g.unidades.length > 0 && <button type="button" className="enlace-fila" aria-pressed={marcado}
              onClick={() => alSeleccionarEnvio(marcado ? null : { tipo: 'original', id: g.id })}>
              {marcado ? 'Quitar del mapa' : 'Ver en el mapa'}</button>}
          </div>}
        </li>;
      })}</ul>}
    {visibles.length > limite && <button type="button" className="btn btn-secondary btn-block"
      onClick={() => setLimite(n => n + 30)}>Mostrar 30 más</button>}
  </div>;
}
