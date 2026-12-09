import React, { useEffect, useMemo, useRef, useState } from 'react';
import { agruparRefrigerios, pausaDeUnidad } from '../refrigerio.js';
import { aMs, aIso } from '../reloj.js';
import { numero, decimal, tipoVehiculo, estadoVehiculo, fecha, hora } from '../formato.js';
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

  return <>
    <div className="unidades-orden">
      <label htmlFor="u-orden">Ordenar por</label>
      <select id="u-orden" className="input" value={orden} onChange={e => setOrden(e.target.value)}>
        {ORDENES.map(([valor, texto]) => <option key={valor} value={valor}>{texto}</option>)}
      </select>
    </div>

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

    {!filas.length && <p className="vacio">Ninguna unidad cumple la búsqueda{rangoKm ? ' y el filtro' : ''} en este instante.</p>}

    <div className="lista-unidades">{filas.map(fila => {
      const averia = fila.estado === 'AVERIADO' ? averias?.get(fila.id) : null;
      const comida = pausaDeUnidad(fila, aMs(reloj), horarios);
      const activa = seleccionada === fila.id;
      return <div key={fila.id} className={`ut ${activa ? 'ut-activa' : ''}`}
        ref={nodo => { nodo ? filaRef.current.set(fila.id, nodo) : filaRef.current.delete(fila.id); }}>
        <button type="button" className="ut-cabecera" aria-pressed={activa}
          onClick={() => alSeleccionar(activa ? null : fila.id)}>
          <span className="l1">
            <b>{fila.id}</b>
            <span className="sub ut-tipo"><svg viewBox="0 0 32 32" aria-hidden="true" focusable="false">
              <DibujoVehiculo tipo={fila.tipo} /></svg>{tipoVehiculo(fila.tipo)}</span>
            <span className="num"><i className={`unidad-luz mapa-carga-${fila.nivel}`} title={ETIQUETAS_CARGA[fila.nivel]} />
              {fila.porcentaje === null ? 'Sin dato'
              : `${numero(fila.cargaAbordo)} / ${numero(fila.capacidad)} · ${fila.porcentaje} %`}</span>
          </span>
          <span className="l2">
            <span className="sub ut-estado-ubicacion"><span className={`ut-disponibilidad estado-${comida ? 'refrigerio' : fila.estado?.toLowerCase()}`}>
              {comida ? `🍔 En refrigerio hasta ${hora(aIso(comida.hasta))}`
                : fila.retornando && !['AVERIADO', 'EN_MANTENIMIENTO'].includes(fila.estado)
                ? 'Retornando al almacén' : estadoVehiculo(fila.estado)}</span>{fila.ubicacion && <span className="ut-ubicacion">
              <IconoUI nombre="ubicacion" size={13} />({fila.ubicacion.x}, {fila.ubicacion.y})</span>}</span>
            <span className="sub ut-pedidos-resumen"><IconoUI nombre="pedidos" size={13} />{fila.pedidos.length
              ? `${numero(fila.pedidos.length)} pedido(s) · ${numero(fila.productos)} producto(s)`
              : 'Sin pedidos asignados'}</span>
          </span>
          {(fila.salida || fila.llegada) && <span className="l2 ut-horarios">
            <span className="sub">Salida {hora(fila.salida)}{Number.isFinite(fila.minutosDesdeSalida)
              ? ` · hace ${numero(fila.minutosDesdeSalida)} min` : ''}</span>
            <span className="sub">Llegada {hora(fila.llegada)}{Number.isFinite(fila.minutosAlDestino)
              ? ` · en ${numero(fila.minutosAlDestino)} min` : ''}</span>
          </span>}
          {fila.origenId && <span className="sub ut-retorno">{fila.retornando ? 'Retornando a' : 'Retorno estimado a'} {fila.retornoId || fila.origenId}: {fila.minutosAlOrigen === null
            ? 'sin estimación factible' : `${numero(Math.ceil(fila.minutosAlOrigen))} min restantes`}</span>}
          {(fila.kmAlDestino !== null || fila.kmRecorridos !== null) && <span className="sub ut-km">
            <IconoUI nombre="distancia" size={13} />
            {fila.kmAlDestino !== null ? `${decimal(fila.kmAlDestino, ' km')} al destino` : 'Sin destino inmediato'}
            {fila.kmAlOrigen !== null ? ` · ${decimal(fila.kmAlOrigen, ' km')} al origen` : ''}
            {fila.kmRecorridos !== null ? ` · ${decimal(fila.kmRecorridos, ' km')} recorridos` : ''}</span>}
          {averia && <span className={`ut-averia mapa-averia-${averia.tipo.toLowerCase()}`}>
            {ETIQUETAS_AVERIA[averia.tipo]}
          </span>}
        </button>
        {fila.pedidos.length > 0 && <>
          <button type="button" className="ut-envios" aria-expanded={abierta === fila.id}
            onClick={() => setAbierta(abierta === fila.id ? null : fila.id)}>
            {abierta === fila.id ? 'Ocultar envíos' : 'Ver envíos'} · {fila.ruta}
          </button>
          {abierta === fila.id && <ul className="ut-lista-envios">
            {fila.pedidos.map(pedido => <li key={pedido.id}>
              <span>{pedido.id} · {pedido.ruta}</span><b>{numero(pedido.cantidad)} × producto P</b>
            </li>)}
          </ul>}
        </>}
      </div>;
    })}</div>
  </>;
}
