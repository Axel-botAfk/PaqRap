import React, { useMemo } from 'react';
import { ocupacionDeFlota, ocupacionDeAlmacenes } from '../indicadores.js';
import { etiquetasDeCarga } from '../carga.js';
import { ETIQUETAS_STOCK } from '../stock.js';
import { numero } from '../formato.js';

/** Resumen del mismo corte visible que usan el mapa y los paneles. */
export default function ResumenEstado({ vehiculos, inventario, mapaDatos, umbrales, habilitado }) {
  const iniciales = useMemo(() => new Map((mapaDatos?.almacenes || [])
    .map(a => [a.id, a.stockInicial])), [mapaDatos]);
  const flota = ocupacionDeFlota(habilitado ? vehiculos : [], umbrales.carga);
  const almacenes = ocupacionDeAlmacenes(habilitado ? inventario?.almacenes : [], iniciales, umbrales.stock);
  const etiquetas = etiquetasDeCarga(umbrales.carga);
  return <div className="top-estado" role="group" aria-label="Estado de flota y almacenes">
    <div className="estado-resumen" title={flota.porcentaje === null ? 'Sin datos del instante'
      : `${numero(flota.carga)} / ${numero(flota.capacidad)} productos · ${numero(flota.unidades)} unidades · ${etiquetas[flota.estado]}`}>
      <span className={`mapa-indicador-luz mapa-carga-${flota.estado}`} aria-hidden="true" />
      <span>Flota</span><b>{flota.porcentaje === null ? '—' : `${flota.porcentaje} %`}</b>
    </div>
    <div className="estado-resumen" title={almacenes.porcentaje === null ? 'Sin corte de inventario'
      : `${numero(almacenes.carga)} / ${numero(almacenes.capacidad)} productos · ${ETIQUETAS_STOCK[almacenes.estado]}${almacenes.ilimitados ? ' · central ilimitado' : ''}`}>
      <span className={`mapa-indicador-luz mapa-stock-${almacenes.estado}`} aria-hidden="true" />
      <span>Almacenes</span><b>{almacenes.porcentaje === null ? '—' : `${almacenes.porcentaje} %`}</b>
    </div>
  </div>;
}
