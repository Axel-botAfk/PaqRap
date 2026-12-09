import React, { useEffect, useMemo, useRef, useState } from 'react';
import { agruparRefrigerios, pausaDeUnidad } from '../refrigerio.js';
import { aMs, aIso } from '../reloj.js';
import { numero, decimal, tipoVehiculo, estadoVehiculo, hora } from '../formato.js';
import { filasDeUnidades, ordenarUnidades, filtrarUnidades, ORDENES, RANGOS_KM } from '../unidades.js';
import { etiquetasDeCarga } from '../carga.js';
import { UMBRALES_POR_OMISION } from '../umbrales.js';
import { ETIQUETAS_AVERIA } from '../averias.js';
import IconoUI from '../components/IconoUI.jsx';
import DibujoVehiculo from '../components/DibujoVehiculo.jsx';

/**
 * Lista de unidades de transporte del riel (E02 a E05 y E13), enlazada con el mapa en los dos
 * sentidos (F01): al elegir una fila el mapa la resalta, y al elegirla en el mapa esta lista la
 * marca y la trae a la vista.
 *
 * La carga es la del último corte publicado, el mismo que informa la ficha del mapa. Entre un
 * corte y el siguiente el mapa interpola la posición para animar el recorrido; la lista no
 * inventa esa interpolación y declara de cuándo es el dato.
 */
export default function PanelUnidades({ vehiculos, rutas, averias, seleccionada, alSeleccionar,
  reloj, trayectos = null, umbrales = UMBRALES_POR_OMISION, agendaRefrigerios }) {
  const horarios = useMemo(() => agruparRefrigerios(agendaRefrigerios), [agendaRefrigerios]);
  const ETIQUETAS_CARGA = etiquetasDeCarga(umbrales.carga);
  const [orden, setOrden] = useState('ocupacion-desc');
  const [abierta, setAbierta] = useState(null);
  const [alDestino, setAlDestino] = useState('');
  const [desdeSalida, setDesdeSalida] = useState('');
  const [alOrigen, setAlOrigen] = useState('');
  const [kmDestino, setKmDestino] = useState('');
  const [kmOrigen, setKmOrigen] = useState('');
  // Filtro permanente por rango de distancia (E11): sigue aplicado al buscar y al ordenar.
  const [rangoKm, setRangoKm] = useState('');
  const [buscando, setBuscando] = useState(false);
  const filaRef = useRef(new Map());

  const todas = filasDeUnidades(vehiculos, rutas, trayectos, reloj, umbrales.carga);
  const limite = valor => (valor === '' ? null : Number(valor));
  const filas = ordenarUnidades(filtrarUnidades(todas, {
    minutosAlDestino: limite(alDestino), minutosDesdeSalida: limite(desdeSalida),
    minutosAlOrigen: limite(alOrigen), kmAlDestino: limite(kmDestino), kmAlOrigen: limite(kmOrigen),
    rangoKm: rangoKm || null
  }), orden);
  const hayBusqueda = alDestino !== '' || desdeSalida !== '' || alOrigen !== ''
    || kmDestino !== '' || kmOrigen !== '';

  // Al llegar la selección desde el mapa, traer la fila a la vista sin mover el resto del riel.
  useEffect(() => {
    if (!seleccionada) return;
    filaRef.current.get(seleccionada)?.scrollIntoView({ block: 'nearest' });
  }, [seleccionada]);

  if (!todas.length) {
    return <p className="vacio">No hay unidades publicadas para este instante.</p>;
  }

  // Una línea por unidad: el ícono dice el tipo y, con su color, el semáforo de carga; el borde
  // izquierdo, el estado. El detalle (horarios, distancias, retorno, envíos) se abre al elegirla.
  const busquedas = (hayBusqueda ? 1 : 0) + (rangoKm ? 1 : 0);
  return <>
    <div className="unidades-orden">
      <label htmlFor="u-orden">Ordenar por</label>
      <select id="u-orden" className="input" value={orden} onChange={e => setOrden(e.target.value)}>
        {ORDENES.map(([valor, texto]) => <option key={valor} value={valor}>{texto}</option>)}
      </select>
      <button type="button" className={`unidades-filtrar ${busquedas ? 'activo' : ''}`}
        aria-expanded={buscando} aria-controls="u-busqueda" onClick={() => setBuscando(!buscando)}
        title="Buscar por minutos o distancia" aria-label={busquedas ? 'Buscar (hay filtros activos)' : 'Buscar'}>
        <svg width="15" height="15" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="2"
          strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false"><path d="M3 5h18l-7 8v5l-4 2v-7L3 5Z" /></svg>
        {busquedas > 0 && <i>{busquedas}</i>}
      </button>
    </div>

    {buscando && <div id="u-busqueda">
    {/* Búsqueda por minutos (E06 y E07): el caso pide distinguir la llegada de la salida. */}
    <div className="unidades-busqueda">
      <div className="field"><label htmlFor="u-destino">Al destino ≤ (min)</label>
        <span className="unidades-campo-tiempo"><IconoUI nombre="reloj" size={14} />
          <input id="u-destino" className="input" type="number" min="0" step="5" value={alDestino}
            placeholder="—" onChange={e => setAlDestino(e.target.value)} /></span></div>
      <div className="field"><label htmlFor="u-origen">Desde la salida ≤ (min)</label>
        <span className="unidades-campo-tiempo"><IconoUI nombre="reloj" size={14} />
          <input id="u-origen" className="input" type="number" min="0" step="5" value={desdeSalida}
            placeholder="—" onChange={e => setDesdeSalida(e.target.value)} /></span></div>
      <div className="field"><label htmlFor="u-retorno">Al almacén de origen ≤ (min estimados)</label>
        <span className="unidades-campo-tiempo"><IconoUI nombre="reloj" size={14} />
          <input id="u-retorno" className="input" type="number" min="0" value={alOrigen}
            placeholder="—" onChange={e => setAlOrigen(e.target.value)} /></span></div>
      <div className="field"><label htmlFor="u-km-destino">Al destino ≤ (km)</label>
        <span className="unidades-campo-tiempo"><IconoUI nombre="distancia" size={14} />
          <input id="u-km-destino" className="input" type="number" min="0" step="1" value={kmDestino}
            placeholder="—" onChange={e => setKmDestino(e.target.value)} /></span></div>
      <div className="field"><label htmlFor="u-km-origen">Al almacén de origen ≤ (km)</label>
        <span className="unidades-campo-tiempo"><IconoUI nombre="distancia" size={14} />
          <input id="u-km-origen" className="input" type="number" min="0" step="1" value={kmOrigen}
            placeholder="—" onChange={e => setKmOrigen(e.target.value)} /></span></div>
      {hayBusqueda && <button type="button" className="unidades-limpiar"
        onClick={() => { setAlDestino(''); setDesdeSalida(''); setAlOrigen('');
          setKmDestino(''); setKmOrigen(''); }}>Limpiar búsqueda</button>}
    </div>

    <div className="unidades-rango" role="group" aria-label="Filtrar por distancia al destino">
      <span>Distancia al destino</span>
      <div className="filtro-opciones">
        <button type="button" className={rangoKm === '' ? 'activo' : ''} aria-pressed={rangoKm === ''}
          onClick={() => setRangoKm('')}>Todas</button>
        {RANGOS_KM.map(([clave, texto]) => <button key={clave} type="button" aria-pressed={rangoKm === clave}
          className={rangoKm === clave ? 'activo' : ''} onClick={() => setRangoKm(clave)}>{texto}</button>)}
      </div>
    </div>
    </div>}

    {!filas.length && <p className="vacio">Ninguna unidad cumple la búsqueda{rangoKm ? ' y el filtro' : ''} en este instante.</p>}

    <div className="lista-unidades">{filas.map(fila => {
      const averia = fila.estado === 'AVERIADO' ? averias?.get(fila.id) : null;
      const comida = pausaDeUnidad(fila, aMs(reloj), horarios);
      const activa = seleccionada === fila.id;
      const regresando = fila.retornando && !['AVERIADO', 'EN_MANTENIMIENTO'].includes(fila.estado);
      const destino = comida ? 'En refrigerio'
        : regresando ? `↩ ${fila.retornoId || fila.origenId || 'almacén'}`
        : fila.destino ? `→ (${fila.destino.x}, ${fila.destino.y})` : estadoVehiculo(fila.estado);
      const minutos = regresando && fila.minutosAlOrigen !== null ? Math.ceil(fila.minutosAlOrigen)
        : fila.minutosAlDestino;
      return <div key={fila.id} className={`ut ${activa ? 'ut-activa' : ''}`}
        data-estado={comida ? 'refrigerio' : fila.estado?.toLowerCase()}
        ref={nodo => { nodo ? filaRef.current.set(fila.id, nodo) : filaRef.current.delete(fila.id); }}>
        <button type="button" className="ut-cabecera" aria-pressed={activa}
          title={`${tipoVehiculo(fila.tipo)} · ${comida ? 'En refrigerio hasta ' + hora(aIso(comida.hasta)) : estadoVehiculo(fila.estado)} · ${ETIQUETAS_CARGA[fila.nivel]}`}
          onClick={() => alSeleccionar(activa ? null : fila.id)}>
          <span className="ut-linea">
            <svg className={`ut-icono mapa-carga-${fila.nivel}`} viewBox="0 0 32 32" role="img"
              aria-label={`${tipoVehiculo(fila.tipo)}, ${ETIQUETAS_CARGA[fila.nivel]}`} focusable="false">
              <DibujoVehiculo tipo={fila.tipo} semaforo /></svg>
            <b>{fila.id}</b>
            <span className="ut-pct">{fila.porcentaje === null ? '—' : `${fila.porcentaje} %`}</span>
            {comida && <span className="ut-comida" aria-hidden="true"
              title={`En refrigerio hasta ${hora(aIso(comida.hasta))}`}>🍔</span>}
            <span className="ut-destino">{destino}</span>
            {averia && <span className={`ut-averia mapa-averia-${averia.tipo.toLowerCase()}`}
              title={ETIQUETAS_AVERIA[averia.tipo]}>T{averia.tipo.slice(-1)}</span>}
            <span className="ut-eta">{!comida && Number.isFinite(minutos) ? `${numero(minutos)} min` : ''}</span>
          </span>
        </button>
        {activa && <div className="ut-detalle">
          {comida && <span className="ut-refrigerio-detalle">🍔 En refrigerio hasta {hora(aIso(comida.hasta))}</span>}
          {(fila.salida || fila.llegada) && <span>Salida {hora(fila.salida)} · llegada {hora(fila.llegada)}</span>}
          {(fila.kmAlDestino !== null || fila.kmRecorridos !== null) && <span>
            {fila.kmAlDestino !== null ? `${decimal(fila.kmAlDestino, ' km')} al destino` : 'Sin destino inmediato'}
            {fila.kmRecorridos !== null ? ` · ${decimal(fila.kmRecorridos, ' km')} recorridos` : ''}</span>}
          {fila.origenId && <span>Retorno a {fila.retornoId || fila.origenId}: {fila.minutosAlOrigen === null
            ? 'sin estimación' : `${numero(Math.ceil(fila.minutosAlOrigen))} min`}
            {fila.kmAlOrigen !== null ? ` · ${decimal(fila.kmAlOrigen, ' km')}` : ''}</span>}
          {fila.pedidos.length > 0 && <>
            <button type="button" className="ut-envios" aria-expanded={abierta === fila.id}
              onClick={() => setAbierta(abierta === fila.id ? null : fila.id)}>
              {abierta === fila.id ? 'Ocultar envíos' : 'Ver envíos'} · {numero(fila.pedidos.length)} · {numero(fila.productos)} u.
            </button>
            {abierta === fila.id && <ul className="ut-lista-envios">
              {fila.pedidos.map(pedido => <li key={pedido.id}>
                <span>{pedido.id} · {pedido.ruta}</span><b>{numero(pedido.cantidad)} u.</b>
              </li>)}
            </ul>}
          </>}
        </div>}
      </div>;
    })}</div>
  </>;
}
