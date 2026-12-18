import React, { useEffect, useId, useRef, useState } from 'react';

/**
 * Guía de uso por sección del mapa. Cada guía se abre sola la primera vez que se entra a su
 * sección; después, solo con el botón «?» de la cabecera, que también deja pasar a las otras.
 */
const GUIAS = {
  operacion: {
    pestana: 'Operación diaria',
    resumen: 'Corre sola y en tiempo real desde que se enciende el servidor. Tú registras lo que llega y vigilas el avance.',
    pasos: [
      <>Registra los pedidos en <b>Pedidos › Registrar pedido</b>, o súbelos en <b>Carga masiva</b> con destino
        «Operación día a día». Las calles cerradas van en <b>Pedidos › Bloqueos</b>.</>,
      <>El planificador asigna cada pedido a una unidad en pocos minutos. Arriba del mapa ves cuántos están
        entregados, en ruta, planificados o por planificar.</>,
      <>Para ubicar un pedido abre <b>Envíos y productos</b> en el panel derecho: UT, ruta, horarios e
        identificadores de producto. <b>Ver en el mapa</b> resalta su recorrido.</>,
      <>Haz clic en una unidad, en el mapa o en <b>Unidades de transporte</b>, para seguirla: el mapa muestra
        solo su próxima parada. La <b>×</b> de abajo deja de seguirla.</>,
      <>Si una unidad se avería, regístralo en <b>Registrar avería</b> o con clic derecho sobre el vehículo.
        Sus pedidos se vuelven a planificar.</>
    ]
  },
  simulacion5d: {
    pestana: 'Simulación 5D',
    resumen: 'Simula cinco días de operación con las ventas cargadas, en unos 40 minutos.',
    pasos: [
      <>Si aún no hay ventas del mes, súbelas en <b>Pedidos › Carga masiva</b> con destino «Simulación».</>,
      <>En <b>Configuración de la corrida</b>, en el panel derecho, elige la fecha y la hora inicial y pulsa
        {' '}<b>▶ Iniciar</b>.</>,
      <><b>Control de la corrida</b> muestra el avance. <b>Cancelar</b> la detiene para todos los dispositivos.</>,
      <>Si un pedido vence, la corrida se detiene ahí y el acordeón <b>Colapso logístico</b> indica cuál fue.
        Con <b>Forzar colapso</b> marcado, el pedido P-COLAPSO-FORZADO vence el tercer día a las 12:00.</>,
      <>El botón <b>Reproducción</b>, sobre el mapa, vuelve a cualquier instante, avanza paso a paso o cambia
        la velocidad.</>,
      <>Envíos, seguimiento de unidades y averías funcionan igual que en Operación diaria. Al terminar, revisa
        {' '}<b>Resumen y reporte de la corrida</b>.</>
    ]
  },
  colapso: {
    pestana: 'Colapso logístico',
    resumen: 'Simula con las ventas cargadas hasta que un pedido ya no pueda entregarse a tiempo.',
    pasos: [
      <>Si aún no hay ventas del mes, súbelas en <b>Pedidos › Carga masiva</b> con destino «Simulación».</>,
      <>En <b>Configuración de la corrida</b> elige la fecha, la hora y el <b>horizonte máximo</b> en días, y
        pulsa <b>▶ Iniciar</b>.</>,
      <>La corrida termina sola cuando ocurre el colapso o al llegar al horizonte.</>,
      <>El acordeón <b>Colapso logístico</b> indica qué pedido falló, cuándo, y cómo quedaron los pedidos y
        la flota en ese instante.</>,
      <>Reproducción, seguimiento de unidades, averías y reporte funcionan igual que en Simulación 5D.</>
    ]
  }
};

const ORDEN = Object.keys(GUIAS);
const clave = guia => `paqrap.ayuda.${guia}`;

/** Guía que corresponde a la sección; fuera del mapa se ofrece la de Operación diaria. */
export const guiaDeSeccion = seccion => GUIAS[seccion] ? seccion : 'operacion';

/** Verdadero si la guía de esa sección aún no se ha visto en este navegador. */
export function ayudaPendiente(seccion) {
  if (!GUIAS[seccion]) return false;
  try {
    // La primera versión guardaba una sola marca, que valía para la operación.
    return !localStorage.getItem(clave(seccion))
      && !(seccion === 'operacion' && localStorage.getItem('paqrap.ayuda.vista'));
  } catch { return false; }
}

export default function AyudaInicial({ guia: guiaInicial, alCerrar }) {
  const dialogo = useRef(null);
  const entendido = useRef(null);
  const tituloId = useId();
  const [guia, setGuia] = useState(guiaDeSeccion(guiaInicial));
  useEffect(() => {
    const elemento = dialogo.current;
    elemento.showModal();
    entendido.current?.focus();
    return () => elemento.close();
  }, []);
  useEffect(() => {
    try { localStorage.setItem(clave(guia), '1'); } catch { /* sin almacenamiento */ }
  }, [guia]);
  const actual = GUIAS[guia];
  return <dialog ref={dialogo} className="ayuda-inicial" aria-labelledby={tituloId}
    onCancel={e => { e.preventDefault(); alCerrar(); }}>
    <h2 id={tituloId}>Cómo usar PaqRap</h2>
    <div className="ayuda-guias" role="tablist" aria-label="Guías">
      {ORDEN.map(g => <button key={g} type="button" role="tab" aria-selected={g === guia}
        onClick={() => setGuia(g)}>{GUIAS[g].pestana}</button>)}
    </div>
    <p className="ayuda-resumen">{actual.resumen}</p>
    <ol>{actual.pasos.map((paso, n) => <li key={n}><span aria-hidden="true">{n + 1}</span><p>{paso}</p></li>)}</ol>
    <footer>
      <small>Color del vehículo según su carga:
        <i className="ayuda-luz mapa-carga-alta" /> alta <i className="ayuda-luz mapa-carga-intermedia" /> media
        <i className="ayuda-luz mapa-carga-baja" /> baja <i className="ayuda-luz mapa-carga-vacio" /> vacía</small>
      <button type="button" ref={entendido} className="btn btn-primary" onClick={alCerrar}>Entendido</button>
    </footer>
  </dialog>;
}
