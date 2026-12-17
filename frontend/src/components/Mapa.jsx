import React, { useEffect, useId, useMemo, useRef, useState } from 'react';
import { createPortal } from 'react-dom';
import { xEnMapa, yEnMapa, fotogramaObservadoEn, nodosBloqueados,
  prepararTrayectos, posicionEnTrayecto, posicionContinuaEnTrayecto, cargaEnTrayecto, trazosConRecorrido,
  segmentosEnInstante, retornosEnInstante, rutaFinalizadaEn, orientacionEnTrayecto, orientacionEnFotogramas,
  giroMasCorto, espejoDePerfil, transformacionDeGiro, actividadDeUnidad, proximaParadaDeUnidad, tramosHastaParada } from '../mapa.js';
import { aMs, aIso } from '../reloj.js';
import { agruparRefrigerios, pausaDeUnidad } from '../refrigerio.js';
import { bloqueosEn } from '../bloqueos.js';
import { ocupacionDeAlmacen, COLORES_OCUPACION, ETIQUETAS_OCUPACION, NIVELES_OCUPACION } from '../ocupacion.js';
import { esFinal } from '../services/api.js';
import { fecha, fechaReloj, hora, numero, duracion, colorDeRuta, textoRitmo, estadoVehiculo } from '../formato.js';
import DibujoVehiculo, { IconoLeyenda } from './DibujoVehiculo.jsx';
import FondoUrbano from './FondoUrbano.jsx';
import FiltrosMapa from './FiltrosMapa.jsx';
import IconoUI from './IconoUI.jsx';
import PanelFlotante from './PanelFlotante.jsx';
import { estadoDeStock, ETIQUETAS_STOCK, NIVELES_STOCK } from '../stock.js';
import { estadoDeCarga as nivelDeCarga, estadoDeGrupo as nivelDeGrupo, etiquetasDeCarga,
  NIVELES_CARGA } from '../carga.js';
import { UMBRALES_POR_OMISION } from '../umbrales.js';
import { averiasEn, averiaDeGrupo, ETIQUETAS_AVERIA } from '../averias.js';
import { encuadreCiudad as encuadre, vistaCiudad } from '../vistaMapa.js';
import { useDimensionesMapa } from '../useDimensionesMapa.js';

const LISTA_VACIA = [];

// La retícula (70 × 50 km en el caso, editable) se dibuja a 10 unidades por km.
const ZOOM_MIN = 1;
const ZOOM_MAX = 8;
const DURACION_ZOOM_MS = 250;

const TIPOS_FLOTA = [['AUTO', 'Auto'], ['MOTO', 'Moto'], ['BICICLETA', 'Bicicleta']];
const TIPOS_CON_GIRO = new Set(['AUTO', 'MOTO', 'BICICLETA']);
const TIPOS_CENITALES = new Set(['AUTO', 'MOTO', 'BICICLETA']);
// Dibujados de perfil: se reflejan en vez de quedar de cabeza al ir hacia la izquierda.
const TIPOS_DE_PERFIL = new Set(['MOTO', 'BICICLETA']);
/**
 * Medidas del ícono de cada unidad, en px de pantalla antes de `escalaIcono`: lado del dibujo, radio
 * del resalte y posición de la luz de carga y del triángulo de avería. Son relativas al centro del
 * ícono, que es donde gira; cambiar el lado no altera ni la posición ni la orientación.
 */
// Tamaño intermedio: la silueta se reconoce en la ciudad completa sin superar dos celdas.
const ICONO_CENITAL = { lado: 16, halo: 10, carga: { x: 5.5, y: -5.5 }, averia: { x: -5.5, y: -5.5 } };
const ICONO_CIRCULAR = { lado: 16, halo: 10, carga: { x: 5.5, y: -5.5 }, averia: { x: -5.5, y: -5.5 } };
/**
 * Bloqueos: nodos en coral intenso con contorno oscuro, visibles sobre la cuadrícula y las rutas.
 * El color coincide con la leyenda; la vigencia sigue dependiendo del reloj mostrado.
 */
const BLOQUEO = { lado: 4.5, color: '#E34B32', contorno: '#9B291B', opacidad: 1 };
/** Medidas del ícono de almacén (centrado en su nodo) y de su resalte; mismas reglas que ICONO_*. */
// A escala inicial, dos celdas equivalen a 20 unidades del SVG.
const ICONO_ALMACEN = { CENTRAL: { ancho: 18, alto: 20 }, INTERMEDIO: { ancho: 18, alto: 18 }, halo: 12 };
/** Posición con la que se dibuja la unidad: deslizante en vivo, el nodo publicado en los demás casos. */
const posicionDibujada = vehiculo => vehiculo.ubicacionVisual || vehiculo.ubicacion;
const medidasDeIcono = tipo => TIPOS_CENITALES.has(tipo) ? ICONO_CENITAL : ICONO_CIRCULAR;
const ESTADOS_PEDIDO = [['PLANIFICADO', 'Planificados'], ['EN_RUTA', 'En ruta'],
  ['ENTREGADO', 'Entregados'], ['NO_ASIGNADO', 'Sin asignar'], ['VENCIDO', 'Vencidos']];

const limitar = (valor, minimo, maximo) => Math.max(minimo, Math.min(maximo, valor));

/** Fecha arriba y hora debajo: el reloj queda angosto y la hora, que es lo que cambia, resalta. */
function FechaYHora({ texto }) {
  const [dia, horaDelDia] = String(texto).split(' ');
  return <b className="reloj-fecha-hora">{dia}{horaDelDia && <strong>{horaDelDia}</strong>}</b>;
}

export default function Mapa({ ejecucion, rutas, calculandoRutas, rutaSeleccionada,
  rutasEnvioSeleccionadas = LISTA_VACIA, mapaDatos, agendaRefrigerios,
  inventario, instante, fotogramas, indiceFotograma, alCambiarFotograma, reproduciendo,
  alReproducir, pasoMs, alCambiarPaso, velocidadHabilitada = false,
  enVivo = false, trayectosEnVivo = null,
  trayectosDelInstante = null,
  alVolverEnVivo = null, noAsignadosDelInstante = null, estadosPedido = null,
  modoOperacion = false, transcurridoMs = null, ahoraReal = null, stockDelInstante = false,
  pedidosDelInstante = [], averias = LISTA_VACIA,
  alRegistrarAveria = null,
  unidadSeleccionada = null, alSeleccionarUnidad = null,
  almacenSeleccionado = null, alSeleccionarAlmacen = null,
  umbrales = UMBRALES_POR_OMISION, mostrarIndicadores = true,
  ranuraControles = null, indicadores = null, alDejarDeSeguir = null }) {
  // Los cortes del semáforo salen de la configuración del sistema (B06).
  const estadoDeCarga = vehiculo => nivelDeCarga(vehiculo, umbrales.carga);
  const estadoDeGrupo = grupo => nivelDeGrupo(grupo, umbrales.carga);
  const estadoDeStockCon = (stock, inicial) => estadoDeStock(stock, inicial, umbrales.stock);
  const ocupacionCon = (stock, inicial) => ocupacionDeAlmacen(stock, inicial, umbrales.stock);
  const ETIQUETAS_CARGA = etiquetasDeCarga(umbrales.carga);
  const [rutaEnFoco, setRutaEnFoco] = useState(null);
  const rutasDelEnvio = new Set(rutasEnvioSeleccionadas);
  // El mapa se puede cambiar en caliente: al hacerlo se vuelve a pintar y se encuadra la ciudad entera.
  const { ancho: anchoMapa, alto: altoMapa } = useDimensionesMapa();
  const LIENZO_ANCHO = anchoMapa * 10;
  const LIENZO_ALTO = altoMapa * 10;
  const VISTA_INICIAL = useMemo(() => vistaCiudad(), [anchoMapa, altoMapa]);
  const [vista, setVista] = useState(VISTA_INICIAL);
  const dimensionesVistas = useRef(`${anchoMapa}x${altoMapa}`);
  useEffect(() => {
    const clave = `${anchoMapa}x${altoMapa}`;
    if (dimensionesVistas.current === clave) return;
    dimensionesVistas.current = clave;
    setVista(VISTA_INICIAL);
  }, [anchoMapa, altoMapa, VISTA_INICIAL]);
  const [tamanoLienzo, setTamanoLienzo] = useState({ ancho: 0, alto: 0 });
  const [arrastrando, setArrastrando] = useState(false);
  const [flota, setFlota] = useState('');
  const [estadoPedido, setEstadoPedido] = useState('');
  const [nivelCarga, setNivelCarga] = useState('');
  const [nivelStock, setNivelStock] = useState('');
  const [reproductorAbierto, setReproductorAbierto] = useState(false);
  const reproductorId = useId();
  const ciudadClip = `ciudad-${useId().replaceAll(':', '')}`;
  const svgRef = useRef(null);
  const lienzoRef = useRef(null);
  const tipRef = useRef(null);
  const [tip, setTip] = useState(null);
  const [menuAveria, setMenuAveria] = useState(null);
  const menuAveriaRef = useRef(null);
  const arrastre = useRef(null);
  const animacionZoom = useRef(null);
  const zoomObjetivo = useRef(null);
  const animacionGiro = useRef(null);
  const iconosVehiculos = useRef(new Map());
  const angulosMostrados = useRef(new Map());
  const espejosMostrados = useRef(new Map());
  // Aplica un giro al ícono y recuerda cómo quedó; a los de perfil les toca reflejo y no media vuelta.
  const aplicarGiro = (id, nodo, angulo, perfil) => {
    const espejo = perfil ? espejoDePerfil(angulo, espejosMostrados.current.get(id)) : 1;
    nodo.setAttribute('transform', transformacionDeGiro(angulo, espejo));
    angulosMostrados.current.set(id, angulo);
    espejosMostrados.current.set(id, espejo);
  };
  const vistaActual = useRef(vista);
  vistaActual.current = vista;

  useEffect(() => { setReproductorAbierto(false); }, [modoOperacion]);

  useEffect(() => {
    if (!menuAveria) return undefined;
    const cerrarFuera = evento => {
      if (!menuAveriaRef.current?.contains(evento.target)) setMenuAveria(null);
    };
    const cerrarEscape = evento => {
      if (evento.key === 'Escape') setMenuAveria(null);
    };
    document.addEventListener('pointerdown', cerrarFuera, true);
    document.addEventListener('keydown', cerrarEscape);
    return () => {
      document.removeEventListener('pointerdown', cerrarFuera, true);
      document.removeEventListener('keydown', cerrarEscape);
    };
  }, [menuAveria]);

  useEffect(() => {
    const lienzo = lienzoRef.current;
    if (!lienzo) return undefined;
    const medir = () => {
      const { width, height } = lienzo.getBoundingClientRect();
      setTamanoLienzo({ ancho: width, alto: height });
    };
    const observador = typeof ResizeObserver === 'undefined' ? null : new ResizeObserver(medir);
    observador?.observe(lienzo);
    window.addEventListener('resize', medir);
    medir();
    return () => { observador?.disconnect(); window.removeEventListener('resize', medir); };
  }, []);

  const marco = encuadre(vista);
  // Conversión de unidades de la retícula a píxeles para los trazos del mapa encuadrado.
  const escalaFondo = tamanoLienzo.ancho && tamanoLienzo.alto
    ? Math.min(tamanoLienzo.ancho / marco.ancho, tamanoLienzo.alto / marco.alto) : 1;

  // Píxeles de pantalla por unidad del lienzo. Con preserveAspectRatio por omisión el
  // contenido se centra y sobra margen en el lado largo, así que manda el lado que ajusta.
  function escalaEnPantalla() {
    const caja = svgRef.current?.getBoundingClientRect();
    if (!caja?.width) return null;
    const actual = encuadre(vistaActual.current);
    return { caja, px: Math.min(caja.width / actual.ancho, caja.height / actual.alto), actual };
  }

  function cancelarZoom(limpiarObjetivo = true) {
    if (animacionZoom.current !== null) cancelAnimationFrame(animacionZoom.current);
    animacionZoom.current = null;
    if (limpiarObjetivo) zoomObjetivo.current = null;
  }

  function aplicarVista(siguiente) {
    vistaActual.current = siguiente;
    setVista(siguiente);
  }

  function animarVista(destino, hacia = null) {
    cancelarZoom(false);
    const actual = vistaActual.current;
    zoomObjetivo.current = destino;
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      aplicarVista(destino);
      zoomObjetivo.current = null;
      return;
    }
    const inicio = performance.now();
    const paso = ahora => {
      const avance = limitar((ahora - inicio) / DURACION_ZOOM_MS, 0, 1);
      const suave = avance * avance * (3 - 2 * avance);
      const z = actual.z + (destino.z - actual.z) * suave;
      const centro = encuadre({
        z,
        cx: hacia ? hacia.x - (hacia.x - actual.cx) * actual.z / z
          : actual.cx + (destino.cx - actual.cx) * suave,
        cy: hacia ? hacia.y - (hacia.y - actual.cy) * actual.z / z
          : actual.cy + (destino.cy - actual.cy) * suave
      });
      aplicarVista({ z, cx: centro.cx, cy: centro.cy });
      if (avance < 1) animacionZoom.current = requestAnimationFrame(paso);
      else { animacionZoom.current = null; zoomObjetivo.current = null; }
    };
    animacionZoom.current = requestAnimationFrame(paso);
  }

  function acercar(factor, hacia = null) {
    const actual = vistaActual.current;
    const z = limitar((zoomObjetivo.current?.z ?? actual.z) * factor, ZOOM_MIN, ZOOM_MAX);
    if (z === actual.z && !animacionZoom.current) return;
    const destino = encuadre(hacia ? {
      z, cx: hacia.x - (hacia.x - actual.cx) * actual.z / z,
      cy: hacia.y - (hacia.y - actual.cy) * actual.z / z
    } : { ...actual, z });
    animarVista({ z, cx: destino.cx, cy: destino.cy }, hacia);
  }

  useEffect(() => () => cancelarZoom(), []);

  useEffect(() => {
    const svg = svgRef.current;
    if (!svg) return undefined;
    // La rueda se escucha a mano: React la registra como pasiva y no dejaría frenar el scroll.
    const rodar = evento => {
      evento.preventDefault();
      const medida = escalaEnPantalla();
      if (!medida) return;
      const { caja, px, actual } = medida;
      const hacia = {
        x: actual.cx + (evento.clientX - (caja.left + caja.width / 2)) / px,
        y: actual.cy + (evento.clientY - (caja.top + caja.height / 2)) / px
      };
      acercar(evento.deltaY < 0 ? 1.2 : 1 / 1.2, hacia);
    };
    svg.addEventListener('wheel', rodar, { passive: false });
    return () => svg.removeEventListener('wheel', rodar);
  }, []);

  function empezarArrastre(evento) {
    cancelarZoom();
    const medida = escalaEnPantalla();
    if (!medida) return;
    arrastre.current = { clientX: evento.clientX, clientY: evento.clientY,
      cx: medida.actual.cx, cy: medida.actual.cy, px: medida.px };
    setArrastrando(true);
    evento.currentTarget.setPointerCapture?.(evento.pointerId);
  }

  function mover(evento) {
    const inicio = arrastre.current;
    if (!inicio) return;
    aplicarVista({ ...vistaActual.current,
      cx: inicio.cx - (evento.clientX - inicio.clientX) / inicio.px,
      cy: inicio.cy - (evento.clientY - inicio.clientY) / inicio.px });
  }

  function soltar(evento) {
    arrastre.current = null;
    setArrastrando(false);
    evento.currentTarget.releasePointerCapture?.(evento.pointerId);
  }

  const fotograma = fotogramas[indiceFotograma];
  const fotoObservada = fotogramaObservadoEn(
    fotogramas, indiceFotograma, ejecucion, enVivo, instante, aMs);
  const posicionesObservadas = fotoObservada?.vehiculos ?? LISTA_VACIA;
  // Los sin asignar del plan vigente en el instante mostrado; sin historial, los más recientes.
  const noAsignados = noAsignadosDelInstante || ejecucion?.noAsignados || LISTA_VACIA;
  const almacenes = mapaDatos?.almacenes || [];
  const stockPorId = new Map((inventario?.almacenes || []).map(a => [a.id, a]));
  const stockDe = almacen => !ejecucion
    ? almacen.tipo === 'CENTRAL' ? { ilimitado: true } : { disponible: almacen.stockInicial }
    : stockDelInstante ? stockPorId.get(almacen.id) : null;
  const bloqueosActivos = bloqueosEn(mapaDatos?.bloqueos, instante);
  const claveBloqueos = bloqueosActivos.map(b => `${b.inicio}/${b.fin}`).join('|');
  const bloqueados = useMemo(() => nodosBloqueados(bloqueosActivos), [mapaDatos, claveBloqueos, anchoMapa, altoMapa]);
  // En vivo cada unidad sigue los hitos que el simulador informó para la ventana; las que no
  // tienen recorrido se quedaron quietas y se muestran donde las deja el corte.
  const horariosPorUnidad = useMemo(() => agruparRefrigerios(agendaRefrigerios), [agendaRefrigerios]);
  const trayectosPreparados = useMemo(() => trayectosEnVivo
    ? prepararTrayectos(trayectosEnVivo, aMs, bloqueados, horariosPorUnidad) : null,
  [trayectosEnVivo, bloqueados, horariosPorUnidad]);
  const trayectosParaGiro = useMemo(() => prepararTrayectos(
    enVivo ? trayectosEnVivo : trayectosDelInstante, aMs, bloqueados, horariosPorUnidad),
  [enVivo, trayectosEnVivo, trayectosDelInstante, bloqueados, horariosPorUnidad]);
  const instanteMs = instante ? aMs(instante) : NaN;
  const pausaDe = v => ejecucion ? pausaDeUnidad(v, instanteMs, horariosPorUnidad) : null;
  const unidadEnRefrigerio = v => !!pausaDe(v);
  const retornos = useMemo(() => retornosEnInstante(trayectosParaGiro, instanteMs), [trayectosParaGiro, instanteMs]);
  const destinoDeRetorno = vehiculoId => {
    const unidad = vehiculosTodos.find(v => v.id === vehiculoId);
    if (unidad?.retornoId) return unidad.retornoId;
    const retorno = retornos.find(r => r.vehiculoId === vehiculoId);
    if (!retorno) return unidad?.retornando ? unidad.origenId : null;
    const corte = fotogramas.find(f => aMs(f.reloj) >= retorno.origenMs
      && aMs(f.reloj) <= retorno.destinoMs)?.vehiculos?.find(v => v.id === vehiculoId);
    if (corte?.retornoId) return corte.retornoId;
    const vigente = ejecucion?.vehiculos?.find(v => v.id === vehiculoId);
    if (enVivo && vigente?.retornoId) return vigente.retornoId;
    if (trayectosParaGiro.get(vehiculoId)?.tramos.some(t => t.destino.hito === 'FIN_RETORNO')) {
      const fin = trayectosParaGiro.get(vehiculoId).tramos.find(t => t.destino.hito === 'FIN_RETORNO');
      return almacenes.find(a => a.ubicacion.x === fin.destino.ubicacion.x
        && a.ubicacion.y === fin.destino.ubicacion.y)?.id || null;
    }
    return unidad?.retornando ? unidad.origenId : null;
  };
  const enCortePublicado = enVivo && (ejecucion?.reloj === instante
    || fotogramas.some(corte => corte.reloj === instante));
  const vehiculosTodos = trayectosPreparados && !enCortePublicado ? posicionesObservadas.map(vehiculo => {
    const preparado = trayectosPreparados.get(vehiculo.id);
    const ubicacion = posicionEnTrayecto(preparado, instanteMs);
    // `ubicacion` es el nodo (textos y filtros); `ubicacionVisual` desliza el ícono entre nodos.
    return { ...vehiculo, ubicacion: ubicacion || vehiculo.ubicacion,
      ubicacionVisual: posicionContinuaEnTrayecto(preparado, instanteMs) || vehiculo.ubicacion,
      retornando: preparado?.pasos.length
        ? retornos.some(retorno => retorno.vehiculoId === vehiculo.id)
        : vehiculo.retornando,
      cargaAbordo: cargaEnTrayecto(preparado, instanteMs, vehiculo.cargaAbordo) };
  }) : posicionesObservadas;

  const trazosTodos = useMemo(() => trazosConRecorrido(rutas, trayectosParaGiro, bloqueados),
    [rutas, bloqueados, trayectosParaGiro]);

  // ── filtros del mapa ───────────────────────────────────────────────────────────────
  const estadoDe = pedido => estadosPedido?.get(pedido.id) || 'PLANIFICADO';
  const enFlota = tipo => !flota || tipo === flota;
  const enEstado = valor => !estadoPedido || valor === estadoPedido;
  // El filtro de semáforo (D06) se aplica a la unidad; una ruta se oculta con su unidad para no
  // dejar trazos huérfanos en el mapa, igual que ya ocurre al filtrar por tipo de flota.
  const enNivelCarga = vehiculo => !nivelCarga || estadoDeCarga(vehiculo) === nivelCarga;
  const enNivelCargaDeRuta = ruta => !nivelCarga
    || enNivelCarga(vehiculosTodos.find(v => v.id === ruta.vehiculoId));
  const enNivelStock = almacen => !nivelStock
    || estadoDeStockCon(stockDe(almacen), almacen.stockInicial) === nivelStock;

  const vehiculos = vehiculosTodos.filter(v => enFlota(v.tipo) && enNivelCarga(v));
  // Seguimiento: con una unidad o ruta elegida solo se dibuja el camino a su próxima parada, y la
  // siguiente aparece cuando llega. Resaltar un envío tiene prioridad.
  const vehiculoSeguido = rutasDelEnvio.size ? null
    : unidadSeleccionada || rutas.find(r => r.id === rutaSeleccionada)?.vehiculoId || null;
  const seguimiento = vehiculoSeguido ? proximaParadaDeUnidad(rutas, vehiculoSeguido, estadoDe) : null;
  const trazos = vehiculoSeguido ? trazosTodos.filter(({ ruta }) => ruta.id === seguimiento?.ruta.id)
    .map(trazo => ({ ...trazo, detalles: tramosHastaParada(trazo.detalles, seguimiento.parada.destino, instanteMs) }))
    : trazosTodos.filter(({ ruta }) => rutasDelEnvio.has(ruta.id)
    || (estadoPedido !== 'NO_ASIGNADO' && enFlota(ruta.tipoVehiculo)
      && enNivelCargaDeRuta(ruta)));
  const segmentosDibujados = trazos.flatMap(({ ruta, detalles }) => {
    const terminada = rutaFinalizadaEn(ruta, trayectosParaGiro.get(ruta.vehiculoId), instanteMs);
    return detalles.flatMap((detalle, indice) => segmentosEnInstante(detalle, instanteMs)
      .map((segmento, parte) => ({ ...segmento, ruta, terminada,
        clave: `${ruta.id}-${indice}-${parte}` })));
  }).sort((a, b) => Number(b.recorrido) - Number(a.recorrido));
  const puntos = vehiculoSeguido ? (seguimiento ? [{ ruta: seguimiento.ruta, parada: seguimiento.parada,
    estado: estadoDe(seguimiento.parada), orden: seguimiento.orden,
    ultima: seguimiento.orden === seguimiento.ruta.paradas.length }] : [])
    : rutas.filter(ruta => enFlota(ruta.tipoVehiculo) && enNivelCargaDeRuta(ruta))
    .flatMap(ruta => ruta.paradas.map((parada, indice) => ({
      ruta, parada, estado: estadoDe(parada), orden: indice + 1,
      ultima: indice === ruta.paradas.length - 1
    })))
    .filter(punto => enEstado(punto.estado));
  const idsDelPlan = new Set(rutas.flatMap(r => r.paradas.map(p => p.id)));
  // Los cortes pueden omitir pedidos todavía activos de planes anteriores. Conservar
  // sus destinos, sin reconstruir ni afirmar que su ruta anterior continúa vigente.
  const adicionales = vehiculoSeguido ? LISTA_VACIA : pedidosDelInstante.filter(p => !idsDelPlan.has(p.id)
    && p.situacion !== 'NO_ASIGNADO' && p.destino
    && enFlota(p.tipoVehiculo) && enEstado(p.situacion)
    && (p.situacion !== 'ENTREGADO' || estadoPedido === 'ENTREGADO')
    && (p.situacion !== 'VENCIDO' || estadoPedido === 'VENCIDO'));
  const coincidentes = new Map();
  for (const pedido of [...puntos.map(p => p.parada), ...adicionales]) {
    const clave = `${pedido.destino.x},${pedido.destino.y}`;
    if (!coincidentes.has(clave)) coincidentes.set(clave, new Map());
    coincidentes.get(clave).set(pedido.id, pedido);
  }
  const sinAsignar = enEstado('NO_ASIGNADO') && !flota
    ? pedidosDelInstante.length ? pedidosDelInstante.filter(p => p.situacion === 'NO_ASIGNADO') : noAsignados
    : LISTA_VACIA;
  const almacenesVisibles = almacenes.filter(enNivelStock);
  const hayFiltro = !!flota || !!estadoPedido || !!nivelCarga || !!nivelStock;

  // Averías del instante mostrado: el tipo lo da el registro y la permanencia, el caso.
  const averiasVigentes = useMemo(() => averiasEn(averias, instante), [averias, instante]);
  const finalizada = ejecucion && esFinal(ejecucion.estado);
  const hayReproduccion = fotogramas.length > 0 || enVivo;
  const contadorOperacion = `Reproducción ${fotogramas.length ? (enVivo ? fotogramas.length : indiceFotograma + 1) : 0}/${fotogramas.length}`;
  const gruposVehiculos = [...vehiculos.reduce((grupos, vehiculo) => {
    if (!vehiculo.ubicacion) return grupos;
    // Se agrupa por lugar dibujado: las unidades detenidas en un nodo se juntan, las que van por
    // la calle (aunque pasen por el mismo nodo) se ven cada una en su sitio.
    const { x, y } = posicionDibujada(vehiculo);
    const clave = `${Math.round(x * 100)},${Math.round(y * 100)}`;
    if (!grupos.has(clave)) grupos.set(clave, []);
    grupos.get(clave).push(vehiculo);
    return grupos;
  }, new Map()).values()];
  const historialOrientacion = fotoObservada && !fotogramas.some(f => f.reloj === fotoObservada.reloj)
    ? [...fotogramas, fotoObservada] : fotogramas;
  const indiceOrientacion = historialOrientacion.findLastIndex(f => f.reloj === fotoObservada?.reloj);
  const objetivosGiro = gruposVehiculos.map(grupo => {
    const id = grupo[0].id;
    const perfil = TIPOS_DE_PERFIL.has(grupo[0].tipo);
    if (!TIPOS_CON_GIRO.has(grupo[0].tipo)) return { id, angulo: 0, perfil };
    const enTrayecto = orientacionEnTrayecto(trayectosParaGiro.get(id), instanteMs);
    const enCortes = orientacionEnFotogramas(historialOrientacion, indiceOrientacion, id);
    const direccion = enTrayecto ?? enCortes;
    // Sin rumbo conocido, los de perfil miran a la derecha, derechos, y no hacia arriba.
    return { id, perfil, angulo: direccion === null
      ? ((enVivo ? angulosMostrados.current.get(id) : null) ?? (perfil ? 90 : 0))
      : direccion + (TIPOS_CENITALES.has(grupo[0].tipo) ? 90 : 0) };
  });
  const firmaGiro = objetivosGiro.map(({ id, angulo }) => `${id}:${angulo.toFixed(2)}`).join('|');

  useEffect(() => {
    if (animacionGiro.current !== null) cancelAnimationFrame(animacionGiro.current);
    animacionGiro.current = null;
    const cambios = [];
    for (const { id, angulo, perfil } of objetivosGiro) {
      const nodo = iconosVehiculos.current.get(id);
      if (!nodo) continue;
      const anterior = angulosMostrados.current.get(id);
      if (!Number.isFinite(anterior)) {
        aplicarGiro(id, nodo, angulo, perfil);
        continue;
      }
      const delta = giroMasCorto(anterior, angulo);
      if (Math.abs(delta) < .01) continue;
      cambios.push({ id, nodo, anterior, delta, perfil });
    }
    if (!cambios.length) return undefined;
    if (window.matchMedia('(prefers-reduced-motion: reduce)').matches) {
      for (const { id, nodo, anterior, delta, perfil } of cambios) {
        aplicarGiro(id, nodo, anterior + delta, perfil);
      }
      return undefined;
    }
    let inicio = null;
    const girar = ahora => {
      if (inicio === null) inicio = ahora;
      const avance = Math.min(1, (ahora - inicio) / 220);
      const suave = avance * avance * (3 - 2 * avance);
      // El reflejo se decide en cada cuadro: al cruzar la vertical a mitad de la vuelta, el de
      // perfil cambia de lado sin pasar por la posición de cabeza.
      for (const { id, nodo, anterior, delta, perfil } of cambios) {
        aplicarGiro(id, nodo, anterior + delta * suave, perfil);
      }
      animacionGiro.current = avance < 1 ? requestAnimationFrame(girar) : null;
    };
    animacionGiro.current = requestAnimationFrame(girar);
    return () => {
      if (animacionGiro.current !== null) cancelAnimationFrame(animacionGiro.current);
      animacionGiro.current = null;
    };
  }, [firmaGiro]);
  // Unidades detenidas sobre un almacén: se dibujan como una pastilla al costado del almacén para
  // no montar el ícono, el semáforo y el contador encima de la casa.
  const nodosAlmacen = new Set(almacenes.map(a => `${a.ubicacion.x},${a.ubicacion.y}`));
  const enAlmacen = lugar => nodosAlmacen.has(`${lugar.x},${lugar.y}`);
  const salidas = [...new Map(rutas.filter(ruta => ruta.origen && enFlota(ruta.tipoVehiculo) && !vehiculoSeguido)
    .map(ruta => [`${ruta.origen.x},${ruta.origen.y}`, ruta.origen])).values()];
  const vacio = rutas.length === 0 && vehiculosTodos.length === 0 && noAsignados.length === 0 && !mapaDatos;

  const x = xEnMapa;
  const y = yEnMapa;
  // Los marcadores logísticos crecen con el zoom sin llegar a tapar el mapa.
  const escala = 1 / vista.z;
  // Con muchas paradas se atenúan sus tamaños; las unidades mantienen una silueta legible.
  const marcadoresVisibles = puntos.length + adicionales.length;
  const densidadParadas = vista.z < 2 && marcadoresVisibles > 40 ? .72 : 1;
  const fijo = (px, py) => `translate(${x(px)},${y(py)}) scale(${escala * densidadParadas})`;
  const escalaIcono = Math.min(1.8, Math.sqrt(vista.z)) / vista.z;
  const icono = (px, py) => `translate(${x(px)},${y(py)}) scale(${escalaIcono})`;
  const iconoUnidad = (px, py) => `translate(${x(px)},${y(py)}) scale(${escalaIcono})`;

  // Ficha al pasar el cursor: el <title> nativo tarda en salir y no admite varias líneas.
  function mostrarTip(evento, titulo, lineas, vehiculoId = null, almacenId = null, esGrupo = false) {
    const caja = lienzoRef.current?.getBoundingClientRect();
    if (!caja) return;
    const xPuntero = evento.clientX - caja.left;
    const yPuntero = evento.clientY - caja.top;
    if (vehiculoId || almacenId) {
      const claseTip = almacenId ? 'mapa-tip-almacen' : 'mapa-tip-vehiculo';
      const tipMedida = tipRef.current?.classList.contains(claseTip) ? tipRef.current : null;
      const anchoInicial = almacenId ? 260 : 240;
      const ancho = Math.min(tipMedida?.offsetWidth || anchoInicial,
        Math.max(0, caja.width - 16));
      const alto = tipMedida?.offsetHeight || (almacenId ? 90 : 105);
      const aLaIzquierda = xPuntero + ancho + 22 > caja.width;
      const x = aLaIzquierda ? xPuntero - ancho - 14 : xPuntero + 14;
      const y = limitar(yPuntero - 18, 8, Math.max(8, caja.height - alto - 8));
      setTip(actual => actual?.fijo ? actual : {
        titulo, lineas, vehiculoId, almacenId,
        x: limitar(x, 8, Math.max(8, caja.width - ancho - 8)), y,
        aLaIzquierda, puntaY: limitar(yPuntero - y - 5, 10, Math.max(10, alto - 20))
      });
      return;
    }
    if (esGrupo) {
      const tipMedida = tipRef.current?.classList.contains('mapa-tip-grupo') ? tipRef.current : null;
      const ancho = Math.min(tipMedida?.offsetWidth || 220, Math.max(0, caja.width - 16));
      const alto = tipMedida?.offsetHeight || 100;
      setTip(actual => actual?.fijo ? actual : { titulo, lineas, esGrupo,
        x: limitar(xPuntero + 14, 8, Math.max(8, caja.width - ancho - 8)),
        y: limitar(yPuntero + 14, 8, Math.max(8, caja.height - alto - 8)) });
      return;
    }
    setTip(actual => actual?.fijo ? actual
      : { titulo, lineas, esGrupo, x: xPuntero, y: yPuntero });
  }
  const ocultarTip = () => setTip(actual => actual?.fijo ? actual : null);

  function abrirMenuAveria(evento, grupo) {
    if (!alRegistrarAveria) return;
    evento.preventDefault();
    evento.stopPropagation();
    const ids = grupo.map(v => v.id);
    setTip(null);
    setMenuAveria({
      x: limitar(evento.clientX, 8, Math.max(8, window.innerWidth - 230)),
      y: limitar(evento.clientY, 8, Math.max(8, window.innerHeight - (ids.length > 1 ? 190 : 155))),
      ids, unidadId: ids.includes(unidadSeleccionada) ? unidadSeleccionada : ids[0]
    });
  }

  function fijarDetalle(evento, grupo) {
    const caja = lienzoRef.current?.getBoundingClientRect();
    if (!caja) return;
    const origen = evento.currentTarget.getBoundingClientRect();
    const clientX = Number.isFinite(evento.clientX) ? evento.clientX : origen.left + origen.width / 2;
    const clientY = Number.isFinite(evento.clientY) ? evento.clientY : origen.top + origen.height / 2;
    setTip({ fijo: true, esGrupo: true, ids: grupo.map(v => v.id),
      x: Math.max(10, Math.min(clientX - caja.left, caja.width - 310)),
      y: Math.max(10, Math.min(clientY - caja.top, caja.height - 350)) });
  }

  function fichaDeAlmacen(almacen) {
    const stock = stockDe(almacen);
    const inicial = stock?.capacidad ?? (almacen.stockInicial > 0 ? almacen.stockInicial : null);
    const ocupacion = ocupacionCon(stock, almacen.stockInicial);
    const nodo = `Nodo (${almacen.ubicacion.x}, ${almacen.ubicacion.y})`;
    const estadoTexto = ocupacion.porcentaje === null ? ETIQUETAS_OCUPACION[ocupacion.nivel]
      : `${ETIQUETAS_OCUPACION[ocupacion.nivel]} · ${ocupacion.porcentaje} %`;
    const lineas = [nodo, estadoTexto];
    if (!stock?.ilimitado && Number.isFinite(stock?.disponible)) {
      lineas.push(`Stock ${numero(stock.disponible)}${inicial ? ` / ${numero(inicial)}` : ''}`);
    }
    return {
      titulo: `${almacen.id} · ${almacen.tipo === 'CENTRAL' ? 'Central' : 'Intermedio'}`,
      lineas, nodo, nivel: ocupacion.nivel,
      estadoTexto,
      stockActual: stock?.ilimitado ? 'Ilimitado'
        : Number.isFinite(stock?.disponible)
          ? `${numero(stock.disponible)}${inicial ? ` / ${numero(inicial)}` : ''}` : '—'
    };
  }

  const DETALLE_MAXIMO = 6;
  const unidadesComiendo = vehiculosTodos.filter(unidadEnRefrigerio);
  const estadoDeUnidad = v => unidadEnRefrigerio(v) ? `En refrigerio hasta ${fecha(aIso(pausaDe(v).hasta))}`
    : v.retornando && !['AVERIADO', 'EN_MANTENIMIENTO'].includes(v.estado)
    ? `Retornando a ${destinoDeRetorno(v.id) || 'un almacén'}` : estadoVehiculo(v.estado);
  function fichaDeUnidades(grupo, detalleIndividual = false) {
    if (detalleIndividual) return {
      titulo: `${grupo.length} unidades seleccionadas`,
      lineas: grupo.length ? grupo.map(v =>
        `${v.id} · ${ETIQUETA_TIPO[v.tipo] || v.tipo} · nodo (${v.ubicacion.x}, ${v.ubicacion.y}) · carga ${numero(v.cargaAbordo)} / ${numero(v.capacidad)} · ${estadoDeUnidad(v)}`)
        .concat(`Carga al instante ${fecha(instante)}`) : ['Sin datos para este instante.']
    };
    if (grupo.length === 1) {
      const v = grupo[0];
      const regresa = retornos.some(r => r.vehiculoId === v.id);
      const actividad = actividadDeUnidad(v, instanteMs, rutas, trayectosParaGiro.get(v.id));
      const textoActividad = unidadEnRefrigerio(v) ? estadoDeUnidad(v)
        : regresa ? `Regresando a ${destinoDeRetorno(v.id) || 'un almacén'}`
        : actividad ? `${actividad.texto}${actividad.hasta ? ' hasta ' + fecha(actividad.hasta) : ''}` : estadoVehiculo(v.estado);
      const averiaDeLaUnidad = averiasVigentes.get(v.id);
      return { titulo: `${v.id} · ${ETIQUETA_TIPO[v.tipo] || v.tipo}`,
        lineas: [`Nodo (${v.ubicacion.x}, ${v.ubicacion.y})`,
          `Carga ${numero(v.cargaAbordo)} / ${numero(v.capacidad)}`,
          ETIQUETAS_CARGA[estadoDeCarga(v)], v.retornando ? estadoDeUnidad(v) : textoActividad,
          ...(averiaDeLaUnidad ? [`${ETIQUETAS_AVERIA[averiaDeLaUnidad.tipo]} · ${averiaDeLaUnidad.fase === 'en-sitio' ? 'en el lugar hasta ' + fecha(new Date(averiaDeLaUnidad.fin)) : 'permanencia cumplida'}`] : []),
          `Última publicación ${fecha(fotoObservada?.reloj)}`],
        nodo: `Nodo (${v.ubicacion.x}, ${v.ubicacion.y})`,
        estado: v.retornando ? estadoDeUnidad(v) : textoActividad,
        estadoClave: (v.retornando || regresa) && !['AVERIADO', 'EN_MANTENIMIENTO'].includes(v.estado)
          ? 'EN_RUTA' : v.estado,
        carga: `${numero(v.cargaAbordo)} / ${numero(v.capacidad)}`,
        estadoCarga: ETIQUETAS_CARGA[estadoDeCarga(v)],
        averiaTexto: averiaDeLaUnidad ? ETIQUETAS_AVERIA[averiaDeLaUnidad.tipo] : null,
        publicacion: fecha(fotoObservada?.reloj) };
    }
    const titulo = `${grupo.length} unidades en (${grupo[0].ubicacion.x}, ${grupo[0].ubicacion.y})`;
    if (grupo.length <= DETALLE_MAXIMO) {
      return { titulo, lineas: grupo.map(v =>
        `${v.id} · carga ${numero(v.cargaAbordo)} / ${numero(v.capacidad)} · ${ETIQUETAS_CARGA[estadoDeCarga(v)]} · ${estadoDeUnidad(v)}`)
        .concat(`Carga publicada hasta ${fecha(instante)}`) };
    }
    // Aparcadas en el almacén pueden ser decenas: se resume por tipo en vez de listarlas.
    const porTipo = new Map();
    for (const v of grupo) {
      const actual = porTipo.get(v.tipo) || { n: 0, carga: 0, capacidad: 0 };
      porTipo.set(v.tipo, { n: actual.n + 1, carga: actual.carga + v.cargaAbordo,
        capacidad: actual.capacidad + v.capacidad });
    }
    const porNivel = new Map();
    for (const v of grupo) {
      const nivel = estadoDeCarga(v);
      porNivel.set(nivel, (porNivel.get(nivel) || 0) + 1);
    }
    return { titulo, lineas: [...porTipo].map(([tipo, t]) =>
      `${t.n} × ${ETIQUETA_TIPO[tipo] || tipo} · carga ${numero(t.carga)} / ${numero(t.capacidad)}`)
      .concat([...porNivel].map(([nivel, cantidad]) =>
        `${cantidad} unidad(es): ${ETIQUETAS_CARGA[nivel]}`))
      .concat('Clic para consultar cada unidad.', `Carga publicada hasta ${fecha(instante)}`) };
  }

  const fichaFija = tip?.fijo ? fichaDeUnidades(tip.ids.map(id =>
    vehiculosTodos.find(v => v.id === id)).filter(Boolean), true) : null;
  const vehiculoTip = tip?.vehiculoId ? vehiculosTodos.find(v => v.id === tip.vehiculoId) : null;
  const fichaVehiculo = vehiculoTip ? fichaDeUnidades([vehiculoTip]) : null;
  const almacenTip = tip?.almacenId ? almacenes.find(a => a.id === tip.almacenId) : null;
  const fichaAlmacen = almacenTip ? fichaDeAlmacen(almacenTip) : null;

  // El historial se puede plegar sin ocultar las duraciones de la corrida.
  const posicionDeslizador = enVivo ? Math.max(0, fotogramas.length - 1) : indiceFotograma;
  const contadorSimulacion = enVivo
    ? `${ejecucion?.estado === 'PAUSADA' ? 'En pausa' : 'En vivo'} · ${ejecucion?.ritmo?.ventana ?? 0}/${ejecucion?.ritmo?.ventanas ?? '—'}`
    : hayReproduccion ? `Reproducción ${indiceFotograma + 1}/${fotogramas.length}` : 'Reproducción 0/0';
  const tituloContador = modoOperacion ? contadorOperacion : enVivo
    ? `${contadorSimulacion} · ${ejecucion?.ritmo ? textoRitmo(ejecucion.ritmo) : ''}`
    : `${contadorSimulacion}${finalizada && reproduciendo ? ' · cálculo terminado' : ''}`;
  // El momento simulado ya está en la cabecera (SIM): aquí solo quedan las duraciones.
  const reproductor = <div id={reproductorId}
    className="mapa-reproductor" hidden={!reproductorAbierto}>
    <div className="reproduccion-controles">
      {enVivo
        ? <button type="button" className="reproduccion-principal" disabled={fotogramas.length < 2}
            onClick={() => alCambiarFotograma(Math.max(0, fotogramas.length - 2))}>Historial</button>
        : <button type="button" className="reproduccion-principal" disabled={!hayReproduccion} onClick={alReproducir}>
            <span className="reproduccion-play" aria-hidden="true">{hayReproduccion && reproduciendo ? 'Ⅱ' : '▶'}</span>
            {!hayReproduccion ? 'Reproducir' : reproduciendo ? 'Pausar' : indiceFotograma >= fotogramas.length - 1 ? 'Repetir' : 'Reproducir'}
          </button>}
      <input type="range" min="0" max={Math.max(0, fotogramas.length - 1)}
        disabled={!hayReproduccion} value={posicionDeslizador}
        style={{ '--progreso': `${Math.round(100 * posicionDeslizador / Math.max(1, fotogramas.length - 1))}%` }}
        onChange={evento => alCambiarFotograma(Number(evento.target.value))}
        aria-label="Seleccionar instante de la reproducción" />
      <span className="reproduccion-contador" title={tituloContador}>
        {modoOperacion ? contadorOperacion : contadorSimulacion}</span>
      <button type="button" className="reproduccion-flecha" aria-label="Retroceder un instante"
        disabled={indiceFotograma <= 0} onClick={() => alCambiarFotograma(indiceFotograma - 1)}>‹</button>
      <button type="button" className="reproduccion-flecha" aria-label="Avanzar un instante"
        disabled={indiceFotograma >= fotogramas.length - 1}
        onClick={() => alCambiarFotograma(indiceFotograma + 1)}>›</button>
      {!enVivo && alVolverEnVivo && <button type="button" className="reproduccion-vivo" onClick={alVolverEnVivo}>En vivo</button>}
    </div>
      <label className="reproduccion-velocidad">Velocidad <select value={pasoMs} disabled={!velocidadHabilitada}
        onChange={evento => alCambiarPaso(Number(evento.target.value))}>
        <option value="800">Lenta</option><option value="300">Normal</option><option value="200">Rápida</option>
      </select></label>
  </div>;

  // Relojes: flotante sobre el mapa, desplegado por omisión.
  const relojes = <PanelFlotante id="relojes" className="panel-relojes" titulo="Relojes"
    icono={<IconoUI nombre="reloj" size={15} />}
    resumen={`SIM ${ejecucion && instante ? fechaReloj(instante) : '—'}`}>
    <div className="mapa-relojes" role="group" aria-label="Relojes de la operación">
      <time className="reloj-compacto" dateTime={ahoraReal ? new Date(ahoraReal).toISOString() : undefined}>
        <span>REAL</span><FechaYHora texto={ahoraReal ? fechaReloj(new Date(ahoraReal)) : '—'} />
      </time>
      <time className="reloj-compacto reloj-simulado" dateTime={ejecucion ? instante || undefined : undefined}>
        <span>SIM</span><FechaYHora texto={ejecucion && instante ? fechaReloj(instante) : '—'} />
      </time>
      {/* Cada tiempo transcurrido va en su casilla, debajo del reloj al que corresponde. */}
      <div className="reloj-compacto reloj-duracion" title="Tiempo real transcurrido">
        <span>Transcurrido</span><b>{ejecucion ? duracion(transcurridoMs) : '—'}</b>
      </div>
      <div className="reloj-compacto reloj-duracion reloj-simulado" title="Tiempo simulado transcurrido">
        <span>Transcurrido</span>
        <b>{ejecucion && instante ? duracion(aMs(instante) - aMs(ejecucion.inicio)) : '—'}</b>
      </div>
    </div>
  </PanelFlotante>;

  // Controles del mapa: viven en la cabecera para que el lienzo quede libre.
  const controles = <div className="barra-mapa" role="toolbar" aria-label="Controles del mapa">
    <div className="barra-mapa-zoom">
      <button type="button" onClick={() => acercar(1 / 1.5)} disabled={vista.z <= ZOOM_MIN} title="Alejar" aria-label="Alejar">−</button>
      <button type="button" onClick={() => acercar(1.5)} disabled={vista.z >= ZOOM_MAX} title="Acercar" aria-label="Acercar">+</button>
    </div>
    <button type="button" className="barra-mapa-boton" onClick={() => animarVista(VISTA_INICIAL)} title="Ver toda la ciudad" aria-label="Ver toda la ciudad">
      <svg viewBox="0 0 24 24" fill="none" stroke="currentColor"
        strokeWidth="2" strokeLinecap="round" strokeLinejoin="round" aria-hidden="true" focusable="false">
        <path d="M4 9V4h5M4 4l5 5M15 4h5v5M20 4l-5 5M4 15v5h5M4 20l5-5M15 20h5v-5M20 20l-5-5" />
      </svg>
      <span>Todo</span>
    </button>
    {mostrarIndicadores && !modoOperacion && <button type="button" className={`barra-mapa-boton ${reproductorAbierto ? 'activo' : ''}`}
      aria-expanded={reproductorAbierto} aria-controls={reproductorId} title="Mostrar u ocultar la reproducción" aria-label="Reproducción"
      onClick={() => setReproductorAbierto(abierto => !abierto)}>
      <IconoUI nombre={reproductorAbierto ? 'pausa' : 'reproducir'} size={14} />
      <span>Reproducción</span>
    </button>}
  </div>;

  return <div className="mapa-lienzo">
    {/* Indicadores del instante en la franja superior; los relojes flotan sobre el mapa. */}
    <div className="mapa-kpis" role="group" aria-label="Indicadores de la operación">
      {indicadores}
      {ejecucion && agendaRefrigerios && <span className={`refrigerio-indicador ${unidadesComiendo.length ? 'refrigerio-activo' : ''}`}
        role="status" title="Cantidad de unidades en refrigerio en el instante mostrado. Es una pausa programada, no una avería.">
        <span aria-hidden="true">🍔</span>
        {`En refrigerio: ${unidadesComiendo.length} ${unidadesComiendo.length === 1 ? 'unidad' : 'unidades'}`}
      </span>}
    </div>
    <div className="mapa-ventana" ref={lienzoRef}>
    <svg ref={svgRef} className={`mapa ${arrastrando ? 'mapa-arrastrando' : ''}`}
      viewBox={`${marco.x} ${marco.y} ${marco.ancho} ${marco.alto}`}
      role="img" aria-label="Mapa de rutas, pedidos y vehículos sobre la retícula de la ciudad"
      onPointerDown={empezarArrastre} onPointerMove={mover}
      onPointerUp={soltar} onPointerCancel={soltar}>
      <defs><clipPath id={ciudadClip}><rect x="-19" y="-19" width={LIENZO_ANCHO + 38} height={LIENZO_ALTO + 38} /></clipPath></defs>
      <FondoUrbano />
      <g clipPath={`url(#${ciudadClip})`}>
      {bloqueosActivos.flatMap((bloqueo, indice) => bloqueo.nodos.map((nodo, n) =>
        <rect key={`b${indice}-${n}`} x={x(nodo.x) - BLOQUEO.lado / 2} y={y(nodo.y) - BLOQUEO.lado / 2}
          width={BLOQUEO.lado} height={BLOQUEO.lado} rx=".8" fill={BLOQUEO.color}
          stroke={BLOQUEO.contorno} strokeWidth=".65" fillOpacity={BLOQUEO.opacidad}><title>{`Bloqueo activo hasta ${fecha(bloqueo.fin)}`}</title></rect>))}
      {segmentosDibujados.map(({ ruta, camino, recorrido, terminada, clave, desfase }) => {
        const coordenadas = camino.map(p => `${x(p.x)},${y(p.y)}`).join(' ');
        const resaltada = ruta.id === rutaSeleccionada || ruta.id === rutaEnFoco || ruta.vehiculoId === vehiculoSeguido;
        const seleccionadaPorEnvio = rutasDelEnvio.has(ruta.id);
        return <g key={clave} style={{ '--ruta-color': colorDeRuta(ruta) }}
          className={`trazo-ruta ${terminada ? 'trazo-final' : ''} ${resaltada ? 'trazo-resaltado' : ''} ${seleccionadaPorEnvio ? 'trazo-envio-resaltado' : rutasDelEnvio.size ? 'trazo-envio-atenuado' : ''}`}>
          <polyline className={`trazo-visible ${recorrido ? 'trazo-recorrido' : 'trazo-pendiente'}`}
            points={coordenadas} fill="none"
            style={desfase ? { strokeDashoffset: desfase * 10 * escalaFondo } : undefined} />
          <polyline className="trazo-interaccion" points={coordenadas} fill="none"
            tabIndex="0" role="button" aria-label={`Resaltar ruta ${ruta.id} del vehículo ${ruta.vehiculoId}`}
            onMouseEnter={() => setRutaEnFoco(ruta.id)} onMouseLeave={() => setRutaEnFoco(null)}
            onFocus={() => setRutaEnFoco(ruta.id)} onBlur={() => setRutaEnFoco(null)}>
            <title>{`${ruta.id} · ${ruta.vehiculoId} · ${ruta.paradas.length} parada(s)`}</title>
          </polyline>
        </g>;
      })}
      {retornos.filter(r => !estadoPedido && vehiculos.some(v => v.id === r.vehiculoId)
        && (!vehiculoSeguido || r.vehiculoId === vehiculoSeguido)).map(retorno =>
        <g key={`retorno-${retorno.vehiculoId}-${retorno.origenMs}`} className="trazo-ruta trazo-retorno"
          style={{ '--ruta-color': colorDeRuta({ vehiculoId: retorno.vehiculoId }) }}>
          {segmentosEnInstante(retorno, instanteMs).map((segmento, n) => <polyline key={n}
            className={`trazo-visible ${segmento.recorrido ? 'trazo-recorrido' : 'trazo-pendiente'}`}
            fill="none" points={segmento.camino.map(p => `${x(p.x)},${y(p.y)}`).join(' ')} />)}
          <polyline className="trazo-interaccion" fill="none" tabIndex="0" role="img"
            aria-label={`${retorno.vehiculoId}: regreso a ${destinoDeRetorno(retorno.vehiculoId) || 'un almacén'} sin entregas programadas`}
            points={retorno.camino.map(p => `${x(p.x)},${y(p.y)}`).join(' ')}>
            <title>{`${retorno.vehiculoId} · Regreso a ${destinoDeRetorno(retorno.vehiculoId) || 'un almacén'}`}</title>
          </polyline>
        </g>)}
      {puntos.map(({ ruta, parada, estado, orden, ultima }, indice) => <g key={`p${ruta.id}-${indice}`}
        className={`mapa-parada-orden parada-${estado.toLowerCase()} ${ultima ? 'mapa-parada-final' : ''}`}
        transform={fijo(parada.destino.x, parada.destino.y)}
        style={{ '--ruta-color': colorDeRuta(ruta) }}
        onMouseEnter={() => setRutaEnFoco(ruta.id)} onMouseLeave={() => setRutaEnFoco(null)}>
        <title>{`${ruta.vehiculoId} · parada ${orden} de ${ruta.paradas.length} · pedido ${parada.id} · ${ETIQUETA_ESTADO[estado]}${ultima ? ' · última parada' : ''}`}</title>
        {ultima && <circle className="aro-final" r="5.8" />}
        {estado === 'ENTREGADO' && <circle className="aro-entregado" r="5.3" />}
        <circle r="4.2" /><text textAnchor="middle" y="2.2" style={{ fontSize: 6 }}>{orden}</text>
      </g>)}
      {sinAsignar.map((pedido, indice) => <circle key={`n${indice}`} className="mapa-sin-asignar"
        cx={x(pedido.destino?.x)} cy={y(pedido.destino?.y)} r={3 * escala} strokeWidth={1.5 * escala}>
        <title>{`${pedido.id} · sin asignar`}</title>
      </circle>)}
      {adicionales.map(pedido => <g key={`activo-${pedido.id}`}
        transform={fijo(pedido.destino.x, pedido.destino.y)} className="mapa-pedido-activo"
        role="img" aria-label={`Pedido ${pedido.id}, ${pedido.situacion}, unidad ${pedido.vehiculo || 'sin asignar'}`}
        onPointerEnter={e => mostrarTip(e, `Pedido ${pedido.id}`,
          [`${pedido.cantidad} productos · ${pedido.situacion}`, `Unidad ${pedido.vehiculo || 'sin asignar'}`])}
        onPointerLeave={ocultarTip}>
        <title>{`${pedido.id} · ${pedido.situacion} · ${pedido.vehiculo || 'sin asignar'}`}</title>
        <circle r="4.2" fill="#ffffff" stroke="#475569" strokeWidth="1" />
        <text y="2.2" textAnchor="middle" fontSize="6" fill="#475569">P</text>
      </g>)}
      {[...coincidentes.entries()].filter(([, grupo]) => grupo.size > 1).map(([clave, grupo]) => {
        const pedidos = [...grupo.values()];
        const destino = pedidos[0].destino;
        return <g key={`coincidentes-${clave}`} transform={fijo(destino.x, destino.y)}
          role="img" aria-label={`${pedidos.length} pedidos en este destino: ${pedidos.map(p => p.id).join(', ')}`}
          onPointerEnter={e => mostrarTip(e, `${pedidos.length} pedidos en el mismo destino`,
            pedidos.map(p => `${p.id} · ${p.cantidad} productos`))}
          onPointerLeave={ocultarTip}>
          <circle cx="7" cy="-7" r="4.5" fill="#073b4c" stroke="white" strokeWidth="1.5" />
          <text x="7" y="-5" textAnchor="middle" fill="white" fontSize="6">{pedidos.length}</text>
        </g>;
      })}
      {almacenesVisibles.map(almacen => {
        const activo = almacen.id === almacenSeleccionado;
        const { nivel } = ocupacionCon(stockDe(almacen), almacen.stockInicial);
        return <g key={almacen.id} className={`mapa-almacen ${activo ? 'almacen-activo' : ''}`}
        transform={icono(almacen.ubicacion.x, almacen.ubicacion.y)}
        role={alSeleccionarAlmacen ? 'button' : 'img'}
        tabIndex={alSeleccionarAlmacen ? 0 : undefined}
        aria-pressed={alSeleccionarAlmacen ? activo : undefined}
        aria-label={`${almacen.id}. ${fichaDeAlmacen(almacen).lineas.join('. ')}`}
        onPointerEnter={e => { const f = fichaDeAlmacen(almacen); mostrarTip(e, f.titulo, f.lineas, null, almacen.id); }}
        onPointerMove={e => { const f = fichaDeAlmacen(almacen); mostrarTip(e, f.titulo, f.lineas, null, almacen.id); }}
        onPointerLeave={ocultarTip}
        onPointerDown={e => { if (alSeleccionarAlmacen) e.stopPropagation(); }}
        onClick={() => alSeleccionarAlmacen?.(activo ? null : almacen.id)}
        onKeyDown={e => {
          if (!alSeleccionarAlmacen || (e.key !== 'Enter' && e.key !== ' ')) return;
          e.preventDefault();
          alSeleccionarAlmacen(activo ? null : almacen.id);
        }}>
        {/* Resalte del almacén elegido, en el mapa o en la lista de inventario (F05). */}
        {activo && <circle className="almacen-halo" r={ICONO_ALMACEN.halo} />}
        {/* El nivel de ocupación pinta todo el ícono: ya no hace falta la luz aparte. */}
        <DibujoAlmacen tipo={almacen.tipo} nivel={nivel} />
      </g>;
      })}
      {salidas.map(punto => <g key={`salida-${punto.x}-${punto.y}`} className="mapa-salida"
        transform={fijo(punto.x, punto.y)}>
        <title>{`Salida de ruta desde el nodo (${punto.x}, ${punto.y})`}</title>
        <path d="M0 -7 V-15" /><circle cx="0" cy="-19" r="5" />
        <text x="0" y="-17" textAnchor="middle" style={{ fontSize: 6 }}>S</text>
      </g>)}
      {gruposVehiculos.map(grupo => {
        const elegible = grupo.length === 1 && !!alSeleccionarUnidad;
        const activa = grupo.some(v => v.id === unidadSeleccionada);
        const medidas = medidasDeIcono(grupo[0].tipo);
        const lugar = posicionDibujada(grupo[0]);
        const aparcadas = enAlmacen(lugar);
        const nivelCargaGrupo = estadoDeGrupo(grupo);
        const ficha = fichaDeUnidades(grupo);
        return <g key={grupo[0].id}
        className={`mapa-unidad ${grupo.length > 1 ? 'grupo-vehiculos' : ''} ${activa ? 'unidad-activa' : ''} ${aparcadas ? 'unidades-aparcadas' : ''}`}
        transform={iconoUnidad(lugar.x, lugar.y)}
        role={grupo.length > DETALLE_MAXIMO || elegible ? 'button' : 'img'}
        tabIndex={grupo.length > DETALLE_MAXIMO || elegible ? 0 : undefined}
        aria-label={`${ficha.titulo}. ${ficha.lineas.join('. ')}`}
        onPointerEnter={e => mostrarTip(e, ficha.titulo, ficha.lineas, grupo.length === 1 ? grupo[0].id : null, null, grupo.length > 1)}
        onPointerMove={e => mostrarTip(e, ficha.titulo, ficha.lineas, grupo.length === 1 ? grupo[0].id : null, null, grupo.length > 1)}
        onPointerLeave={ocultarTip}
        onPointerDown={e => { if (e.button === 2 || grupo.length > DETALLE_MAXIMO || elegible) e.stopPropagation(); }}
        onContextMenu={e => abrirMenuAveria(e, grupo)}
        onClick={e => {
          if (grupo.length > DETALLE_MAXIMO) fijarDetalle(e, grupo);
          else if (elegible) alSeleccionarUnidad(activa ? null : grupo[0].id);
        }}
        onKeyDown={e => {
          if (e.key !== 'Enter' && e.key !== ' ') return;
          if (grupo.length > DETALLE_MAXIMO) { e.preventDefault(); fijarDetalle(e, grupo); }
          else if (elegible) { e.preventDefault(); alSeleccionarUnidad(activa ? null : grupo[0].id); }
        }}>
        {aparcadas ? <PastillaAparcadas grupo={grupo} activa={activa}
          nivel={nivelCargaGrupo} averia={averiaDeGrupo(grupo, averiasVigentes)} /> : <>
        {/* Resalte de la unidad elegida, en el mapa o en la lista del riel (F01). */}
          <circle className="mapa-unidad-alcance" r={medidas.halo + 3} />
          {activa && <circle className="unidad-halo" r={medidas.halo} />}
          {/* Ícono de vehículo con la cantidad en un globito: no debe confundirse con una parada. */}
          <g ref={nodo => {
            if (nodo) {
              iconosVehiculos.current.set(grupo[0].id, nodo);
              nodo.setAttribute('transform', transformacionDeGiro(
                angulosMostrados.current.get(grupo[0].id) ?? 0,
                espejosMostrados.current.get(grupo[0].id) ?? 1));
            } else iconosVehiculos.current.delete(grupo[0].id);
          }}>
            <svg className={`vehiculo-dibujo mapa-carga-${ejecucion ? nivelCargaGrupo : 'sin-datos'}`} x={-medidas.lado / 2} y={-medidas.lado / 2} width={medidas.lado} height={medidas.lado} viewBox="0 0 32 32">
              {!TIPOS_CENITALES.has(grupo[0].tipo) && <circle cx="16" cy="16" r="15" fill="white" stroke="#c8dce0" strokeWidth="1.5" />}
              <DibujoVehiculo tipo={grupo[0].tipo} semaforo />
            </svg>
          </g>
          {/* Avería por tipo (D10-D12): triángulo en el hombro izquierdo, para no confundirse con
              el semáforo de carga —que es un círculo, al otro lado— ni con el color de la ruta. */}
          {(() => {
            const averia = averiaDeGrupo(grupo, averiasVigentes);
            if (!averia) return null;
            return <g className={`mapa-averia mapa-averia-${averia.tipo.toLowerCase()}`}
              transform={`translate(${medidas.averia.x}, ${medidas.averia.y})`}
              pointerEvents="none">
              <title>{ETIQUETAS_AVERIA[averia.tipo]}</title>
              <path d="M0 -6.2 L5.6 4 H-5.6 Z" />
              <text y="3" textAnchor="middle">{averia.tipo.slice(-1)}</text>
            </g>;
          })()}
          {grupo.length > 1 && <>
            <circle className="grupo-contador" cx="6" cy="5" r="4.5" />
            <text x="6" y="7" textAnchor="middle" style={{ fontSize: 6 }}>{grupo.length}</text>
          </>}
        </>}
        {grupo.some(unidadEnRefrigerio) && <g className="mapa-refrigerio" transform="translate(-6,-8)" pointerEvents="none">
          <title>{grupo.filter(unidadEnRefrigerio).map(v => `${v.id}: ${estadoDeUnidad(v)}`).join('; ')}. Pausa programada, sin avería.</title>
          <rect className="refrigerio-marco" x="-6" y="-6" width="12" height="12" rx="3" />
          <path className="refrigerio-pan" d="M-4 -1C-4 -5 4 -5 4 -1Z M-4 2H4V3.5H-4Z" />
          <path className="refrigerio-relleno" d="M-4.3 .5H4.3" />
          {grupo.length > 1 && <text x="6" y="8" textAnchor="middle" className="refrigerio-cantidad">{grupo.filter(unidadEnRefrigerio).length}</text>}
        </g>}
      </g>;
      })}
      </g>
    </svg>

    {ranuraControles ? createPortal(controles, ranuraControles) : controles}

    {relojes}
    {vehiculoSeguido && <div className="seguimiento-mapa" role="status">
      <b>{vehiculoSeguido}</b>
      <span>{seguimiento ? `Parada ${seguimiento.orden}/${seguimiento.ruta.paradas.length} · → (${seguimiento.parada.destino.x}, ${seguimiento.parada.destino.y})${seguimiento.ruta.llegadasPrevistas?.[seguimiento.parada.id] ? ` · llega ${hora(seguimiento.ruta.llegadasPrevistas[seguimiento.parada.id])}` : ''}`
        : 'Sin paradas pendientes'}</span>
      {alDejarDeSeguir && <button type="button" aria-label="Dejar de seguir" onClick={alDejarDeSeguir}>×</button>}
    </div>}
    <FiltrosMapa hayFiltro={hayFiltro} alLimpiar={() => { setFlota(''); setEstadoPedido(''); setNivelCarga(''); setNivelStock(''); }}
      resumen={`${numero(vehiculos.length)} unidades · ${numero(almacenesVisibles.length)} almacenes · ${numero(puntos.length + adicionales.length + sinAsignar.length)} destinos`}
      grupos={[
        { etiqueta: 'Flota', valor: flota, alCambiar: setFlota,
          opciones: [{ valor: '', texto: 'Todas' }, ...TIPOS_FLOTA.map(([valor, texto]) => ({ valor, texto }))] },
        { etiqueta: 'Pedidos', valor: estadoPedido, alCambiar: setEstadoPedido,
          opciones: [{ valor: '', texto: 'Todos' }, ...ESTADOS_PEDIDO.map(([valor, texto]) => ({ valor, texto }))] },
        { etiqueta: 'Carga', valor: nivelCarga, alCambiar: setNivelCarga,
          opciones: [{ valor: '', texto: 'Todas' }, ...NIVELES_CARGA.map(([valor, texto]) =>
            ({ valor, texto, ayuda: ETIQUETAS_CARGA[valor], clase: `mapa-carga-${valor}` }))] },
        { etiqueta: 'Stock', valor: nivelStock, alCambiar: setNivelStock,
          opciones: [{ valor: '', texto: 'Todos' }, ...NIVELES_STOCK.map(([valor, texto]) =>
            ({ valor, texto, ayuda: ETIQUETAS_STOCK[valor], clase: `mapa-stock-${valor}` }))] }
      ]} />

    {mostrarIndicadores && <>
      {/* Plegada por omisión: con 25 o 30 rutas simultáneas la leyenda tapa una franja del mapa. */}
      <PanelFlotante id="leyenda" className="panel-leyenda" titulo="Leyenda" abiertoInicial={false}>
        <div className="leyenda">
          <span><svg className="leyenda-trazo" viewBox="0 0 28 8" aria-hidden="true" focusable="false"><path d="M1 4h26" /></svg> Ruta pendiente (color de su unidad)</span>
          <span><svg className="leyenda-trazo leyenda-trazo-recorrido" viewBox="0 0 28 8" aria-hidden="true" focusable="false"><path d="M1 4h26" /></svg> Tramo ya recorrido</span>
          <span><svg className="leyenda-trazo leyenda-retorno" viewBox="0 0 28 8" aria-hidden="true"><path d="M1 4h26" /></svg> Regreso al almacén sin entregas</span>
          <span>🍔 Refrigerio programado: unidad detenida, sin avería</span>
          <span><i className="punto punto-salida" /> S: salida</span>
          <span><i className="punto punto-llegada" /> Números: orden de entrega (aro: última)</span>
          <span><i className="punto punto-alerta" /> Sin asignar</span>
          <span><i className="punto punto-bloqueo" /> Bloqueo activo ({bloqueosActivos.length})</span>
          {['TIPO_1', 'TIPO_2', 'TIPO_3'].map(tipo => <span key={tipo} title={ETIQUETAS_AVERIA[tipo]}>
            <svg className={`leyenda-averia mapa-averia mapa-averia-${tipo.toLowerCase()}`}
              viewBox="-8 -8 16 16" aria-hidden="true" focusable="false">
              <path d="M0 -6.2 L5.6 4 H-5.6 Z" /><text y="3" textAnchor="middle">{tipo.slice(-1)}</text>
            </svg> Avería tipo {tipo.slice(-1)}</span>)}
          <span className="leyenda-almacen"><DibujoAlmacen tipo="CENTRAL" leyenda /> Central</span>
          <span className="leyenda-almacen"><DibujoAlmacen tipo="INTERMEDIO" leyenda /> Intermedio</span>
          {NIVELES_OCUPACION.map(nivel => <span key={nivel} title="Ocupación del almacén intermedio">
            <i className="punto" style={{ background: COLORES_OCUPACION[nivel].relleno,
              boxShadow: `inset 0 0 0 1.5px ${COLORES_OCUPACION[nivel].contorno}` }} /> Almacén: {ETIQUETAS_OCUPACION[nivel].toLowerCase()}</span>)}
          <IconoLeyenda tipo="AUTO" texto="Auto" />
          <IconoLeyenda tipo="MOTO" texto="Moto" />
          <IconoLeyenda tipo="BICICLETA" texto="Bicicleta" />
          {/* El color del vehículo es su carga: al revés que el almacén, lleno es verde. */}
          {[['alta', 'Carga alta'], ['intermedia', 'Carga media'], ['baja', 'Carga baja'], ['vacio', 'Sin carga']]
            .map(([nivel, texto]) => <IconoLeyenda key={nivel} tipo="AUTO" nivel={nivel} texto={texto}
              titulo={ETIQUETAS_CARGA[nivel]} />)}
          <span><i className="punto punto-vehiculo" /> Ícono con número: varias unidades en el mismo nodo</span>
          <span><span className="leyenda-aparcadas">▪ 12</span> Unidades detenidas en un almacén</span>
        </div>
      </PanelFlotante>
    </>}


    {calculandoRutas && <div className="mapa-cartel mapa-calculando" role="status" aria-live="polite">
      <span className="indicador-calculo" aria-hidden="true" />
      <b>{ejecucion?.estado === 'PENDIENTE' ? 'Preparando la corrida…' : 'Calculando rutas…'}</b>
      <span>El planificador está trabajando. Mostraremos las rutas nuevas cuando estén listas.</span>
    </div>}
    {tip && <div ref={tipRef} className={`mapa-tip ${tip.fijo ? 'mapa-tip-fija' : ''} ${tip.esGrupo ? 'mapa-tip-grupo' : ''} ${fichaVehiculo ? 'mapa-tip-vehiculo' : ''} ${fichaAlmacen ? 'mapa-tip-almacen' : ''} ${tip.aLaIzquierda ? 'mapa-tip-izquierda' : ''}`}
      style={{ left: tip.x, top: tip.y, '--punta-y': `${tip.puntaY ?? 18}px` }} role="tooltip">
      {fichaVehiculo ? <>
        <div className="mapa-tip-cabecera">
          <div><strong>{fichaVehiculo.titulo}</strong><span className="mapa-tip-nodo">{fichaVehiculo.nodo}</span></div>
          <span className={`mapa-tip-estado mapa-tip-estado-${({ DISPONIBLE: 'disponible', EN_RUTA: 'en-ruta', AVERIADO: 'averiado', EN_MANTENIMIENTO: 'mantenimiento' })[fichaVehiculo.estadoClave] || 'otro'}`}>
            <i aria-hidden="true" />{fichaVehiculo.estado}
          </span>
        </div>
        <div className="mapa-tip-carga-compacta"><span>Carga</span><b>{fichaVehiculo.carga}</b></div>
        {fichaVehiculo.averiaTexto && <small className="mapa-tip-detalle">{fichaVehiculo.averiaTexto}</small>}
        <small className="mapa-tip-detalle">{fichaVehiculo.estadoCarga} · {fichaVehiculo.publicacion}</small>
      </> : fichaAlmacen ? <>
        <div className="mapa-tip-cabecera">
          <div><strong>{fichaAlmacen.titulo}</strong><span className="mapa-tip-nodo">{fichaAlmacen.nodo}</span></div>
          <span className={`mapa-tip-estado mapa-tip-ocupacion-${fichaAlmacen.nivel}`}>
            <i aria-hidden="true" />{fichaAlmacen.estadoTexto}
          </span>
        </div>
        <div className="mapa-tip-filas">
          <div className="mapa-tip-fila"><IconoUI nombre="caja" size={17} /><span>Stock</span><strong>{fichaAlmacen.stockActual}</strong></div>
        </div>
      </> : <>
        {tip.fijo && <button type="button" aria-label="Cerrar detalle de unidades"
          onClick={() => setTip(null)}>×</button>}
        <b>{fichaFija?.titulo || tip.titulo}</b>
        {(fichaFija?.lineas || tip.lineas).map((linea, indice) => <span key={`${indice}-${linea}`}>{linea}</span>)}
      </>}
    </div>}

    {menuAveria && createPortal(<div ref={menuAveriaRef} className="mapa-menu-averia"
      style={{ left: menuAveria.x, top: menuAveria.y }} role="menu" aria-label="Registrar avería">
      {menuAveria.ids.length > 1 && <label className="mapa-menu-averia-unidad">Unidad
        <select value={menuAveria.unidadId} onChange={e => setMenuAveria(actual => ({ ...actual, unidadId: e.target.value }))}>
          {menuAveria.ids.map(id => <option key={id} value={id}>{id}</option>)}
        </select>
      </label>}
      {menuAveria.ids.length === 1 && <strong>{menuAveria.unidadId}</strong>}
      {['TIPO_1', 'TIPO_2', 'TIPO_3'].map(tipo => <button key={tipo} type="button" role="menuitem"
        onClick={() => { alRegistrarAveria?.(menuAveria.unidadId, tipo); setMenuAveria(null); }}>
        <svg className={`leyenda-averia mapa-averia mapa-averia-${tipo.toLowerCase()}`}
          viewBox="-8 -8 16 16" aria-hidden="true" focusable="false">
          <path d="M0 -6.2 L5.6 4 H-5.6 Z" /><text y="3" textAnchor="middle">{tipo.slice(-1)}</text>
        </svg>
        <span>{ETIQUETAS_AVERIA[tipo].split(' (')[0].replace('Avería tipo', 'Tipo')}</span>
      </button>)}
    </div>, document.body)}

    {vacio && <div className="mapa-cartel"><b>Sin operación cargada</b>
      <span>Elige un periodo en el panel de la derecha e inicia una corrida para ver el mapa.</span></div>}
    </div>
    {!modoOperacion && reproductor}
  </div>;
}

/**
 * Unidades detenidas en un almacén: una pastilla al lado derecho de la casa con la silueta del tipo
 * más frecuente y la cantidad. El borde de la pastilla toma el semáforo de carga del grupo.
 */
function PastillaAparcadas({ grupo, activa, nivel, averia }) {
  const porTipo = new Map();
  for (const v of grupo) porTipo.set(v.tipo, (porTipo.get(v.tipo) || 0) + 1);
  const tipo = [...porTipo].sort((a, b) => b[1] - a[1])[0][0];
  const texto = String(grupo.length);
  const ancho = 25 + texto.length * 6.5;
  return <g transform="translate(17, 9)">
    {activa && <rect className="unidad-halo" x="-4" y="-13" width={ancho + 8} height="26" rx="13" />}
    <rect className={`aparcadas-fondo mapa-carga-${nivel}`} x="0" y="-9" width={ancho} height="18" rx="9" />
    <svg className={`vehiculo-dibujo mapa-carga-${nivel}`} x="3" y="-7" width="14" height="14" viewBox="0 0 32 32"
      aria-hidden="true" focusable="false">
      <DibujoVehiculo tipo={tipo} semaforo />
    </svg>
    <text className="aparcadas-cantidad" x={19} y="3.6">{texto}</text>
    {averia && <g className={`mapa-averia mapa-averia-${averia.tipo.toLowerCase()}`}
      transform={`translate(${ancho + 3}, -8) scale(.8)`} pointerEvents="none">
      <path d="M0 -6.2 L5.6 4 H-5.6 Z" /><text y="3" textAnchor="middle">{averia.tipo.slice(-1)}</text>
    </g>}
  </g>;
}

/**
 * Casa del almacén. Con `nivel` de ocupación (vacío, bajo, intermedio o alto) todo el ícono toma el
 * color de la codificación; sin nivel conserva el morado propio de la leyenda, del almacén central
 * (stock ilimitado) y del almacén sin corte de inventario.
 */
function DibujoAlmacen({ tipo, nivel = null, leyenda = false }) {
  const gradiente = useId();
  const paleta = COLORES_OCUPACION[nivel] || null;
  const detalle = paleta ? paleta.detalle : 'white';
  const contorno = paleta ? paleta.contorno : 'none';
  if (tipo === 'CENTRAL') {
    const { ancho, alto } = ICONO_ALMACEN.CENTRAL;
    const cuerpo = paleta ? paleta.relleno : '#8E24AA';
    return <svg x={leyenda ? undefined : -ancho / 2}
      y={leyenda ? undefined : -alto / 2} width={leyenda ? 20 : ancho} height={leyenda ? 20 : alto}
      viewBox="0 0 36 40" overflow="visible" aria-hidden="true" focusable="false">
      <defs><linearGradient id={gradiente} x1="0" y1="0" x2="0" y2="1">
        <stop offset="0" stopColor="#B667D0" /><stop offset="1" stopColor="#8E24AA" />
      </linearGradient></defs>
      <path d="M18 1 Q19 1 20 2 L34.5 17 Q36 19 34.5 21 L20 37 Q18 39 16 37 L1.5 21 Q0 19 1.5 17 L16 2 Q17 1 18 1Z"
        fill={paleta ? paleta.relleno : `url(#${gradiente})`} stroke={contorno} strokeWidth="1.4" />
      <path d="M6 19 18 9 30 19 V34 H6Z" fill={cuerpo} />
      <path d="M5.5 19 18 8 30.5 19 M5.5 19v15 M30.5 19v15"
        fill="none" stroke={detalle} strokeWidth="1.4" strokeLinecap="round" strokeLinejoin="round" />
      <text x="18" y="25.5" textAnchor="middle" fontFamily="Archivo, sans-serif" fontSize="9.5"
        fontWeight="900" fill={detalle}>C</text>
      <rect x="10" y="27" width="16" height="8" rx="1.2" fill={detalle} />
      <rect x="12" y="30" width="9" height="4" rx=".6" fill={paleta ? paleta.relleno : '#6A1B9A'} />
      <path d="M21 31h2l2 2v1h-4Z" fill={cuerpo} />
      <circle cx="14.5" cy="34" r="1.15" fill={paleta ? paleta.relleno : '#6A1B9A'} stroke={detalle} strokeWidth=".5" />
      <circle cx="23" cy="34" r="1.15" fill={paleta ? paleta.relleno : '#6A1B9A'} stroke={detalle} strokeWidth=".5" />
    </svg>;
  }
  const { ancho, alto } = ICONO_ALMACEN.INTERMEDIO;
  const cuerpo = paleta ? paleta.relleno : '#9222B4';
  return <svg x={leyenda ? undefined : -ancho / 2} y={leyenda ? undefined : -alto / 2}
    width={leyenda ? 20 : ancho} height={leyenda ? 20 : alto} viewBox="0 0 20 20"
    overflow="visible" aria-hidden="true" focusable="false">
    {paleta && <path d="M1.7 7.9 9.5 2.3q.5-.4 1 0l7.8 5.6" fill="none"
      stroke={contorno} strokeWidth="3.6" strokeLinecap="round" strokeLinejoin="round" />}
    <path d="M2.7 10.5 10 5.2l7.3 5.3V18q0 .6-.6.6H3.3q-.6 0-.6-.6Z" fill={cuerpo}
      stroke={contorno} strokeWidth=".7" strokeLinejoin="round" />
    <path d="M1.7 7.9 9.5 2.3q.5-.4 1 0l7.8 5.6" fill="none"
      stroke={cuerpo} strokeWidth="2.3" strokeLinecap="round" strokeLinejoin="round" />
    <path d="M2.4 9.2 10 4l7.6 5.2" fill="none" stroke={detalle}
      strokeWidth="1.1" strokeLinecap="round" strokeLinejoin="round" />
    <path d="M8.5 10.5h3M10 10.5v5.2M8.5 15.7h3" fill="none"
      stroke={detalle} strokeWidth="1.5" strokeLinecap="round" strokeLinejoin="round" />
  </svg>;
}

const ETIQUETA_TIPO = {
  AUTO: 'Auto', MOTO: 'Moto', BICICLETA: 'Bicicleta'
};

const ETIQUETA_ESTADO = {
  PLANIFICADO: 'planificado', EN_RUTA: 'en ruta', ENTREGADO: 'entregado', NO_ASIGNADO: 'sin asignar', VENCIDO: 'vencido'
};
