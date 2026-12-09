const FINAL = new Set(['TERMINADA', 'COLAPSADA', 'FALLIDA', 'CANCELADA']);

export function esFinal(estado) {
  return FINAL.has(estado);
}

async function solicitud(ruta, opciones = {}) {
  const respuesta = await fetch(ruta, {
    ...opciones,
    headers: { Accept: 'application/json', ...(opciones.headers || {}) }
  }).catch(() => { throw new Error('No se pudo conectar con el servidor.'); });
  if (respuesta.status === 204) return null;
  let cuerpo;
  try {
    cuerpo = await respuesta.json();
  } catch {
    // nginx responde en HTML cuando el cuerpo supera su client_max_body_size.
    const error = new Error(respuesta.status === 413
      ? 'El archivo supera el tamaño que acepta el servidor (límite de nginx o de la API).'
      : respuesta.ok ? 'El servidor devolvió una respuesta no válida.'
        : `Error HTTP ${respuesta.status}`);
    error.status = respuesta.status;
    throw error;
  }
  if (!respuesta.ok) {
    const error = new Error(cuerpo.mensaje || `Error HTTP ${respuesta.status}`);
    error.status = respuesta.status;
    throw error;
  }
  return cuerpo;
}

const JSON_CUERPO = { 'Content-Type': 'application/json' };

export const api = {
  salud: () => solicitud('/api/salud'),
  periodos: () => solicitud('/api/datos/periodos'),
  periodo: (aaaamm) => solicitud(`/api/datos/periodos/${encodeURIComponent(aaaamm)}`),
  mapa: (aaaamm) => solicitud(`/api/datos/mapa/${encodeURIComponent(aaaamm)}`),
  iniciar: (datos) => solicitud('/api/ejecuciones', {
    method: 'POST',
    headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify(datos)
  }),
  // Sin escenario devuelve las corridas activas de todos: así las encuentra otro dispositivo.
  activas: (escenario = null) => solicitud(escenario
    ? `/api/ejecuciones/activas?escenario=${encodeURIComponent(escenario)}` : '/api/ejecuciones/activas'),
  consultar: (id) => solicitud(`/api/ejecuciones/${encodeURIComponent(id)}`),
  inventario: (id) => solicitud(`/api/ejecuciones/${encodeURIComponent(id)}/inventario`),
  refrigerios: (id, fecha) => solicitud(`/api/ejecuciones/${encodeURIComponent(id)}/refrigerios?fecha=${encodeURIComponent(fecha)}`),
  averias: (id) => solicitud(`/api/ejecuciones/${encodeURIComponent(id)}/averias`),
  registrarAveria: (id, datos) => solicitud(`/api/ejecuciones/${encodeURIComponent(id)}/averias`, {
    method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify(datos)
  }),
  fotogramas: (id, desde = 0) => solicitud(
    `/api/ejecuciones/${encodeURIComponent(id)}/fotogramas?desde=${encodeURIComponent(desde)}`),
  planes: (id, desde = 0) => solicitud(
    `/api/ejecuciones/${encodeURIComponent(id)}/planes?desde=${encodeURIComponent(desde)}`),
  cancelar: (id) => solicitud(`/api/ejecuciones/${encodeURIComponent(id)}/cancelar`, {
    method: 'POST'
  }),
  pausar: (id) => solicitud(`/api/ejecuciones/${encodeURIComponent(id)}/pausar`, { method: 'POST' }),
  reanudar: (id) => solicitud(`/api/ejecuciones/${encodeURIComponent(id)}/reanudar`, { method: 'POST' }),
  cargasVentas: () => solicitud('/api/datos/ventas'),
  pedidosManuales: (periodo) => solicitud(`/api/datos/pedidos?periodo=${encodeURIComponent(periodo)}`),
  registrarPedido: (datos) => solicitud('/api/datos/pedidos', {
    method: 'POST', headers: JSON_CUERPO, body: JSON.stringify(datos)
  }),
  cargarVentas: (periodo, nombre, contenido) => solicitud(
    `/api/datos/ventas?periodo=${encodeURIComponent(periodo)}&nombre=${encodeURIComponent(nombre || '')}`, {
      method: 'POST', headers: { 'Content-Type': 'text/plain; charset=utf-8' }, body: contenido
    }),
  quitarVentas: (periodo) => solicitud(`/api/datos/ventas/${encodeURIComponent(periodo)}`, { method: 'DELETE' }),
  // Carga y borrado en la base de datos (solo con el perfil mysql del servidor).
  baseEstado: () => solicitud('/api/base'),
  baseCargarVentas: (periodo, nombre, contenido) => solicitud(
    `/api/base/ventas?periodo=${encodeURIComponent(periodo)}&nombre=${encodeURIComponent(nombre || '')}`, {
      method: 'POST', headers: { 'Content-Type': 'text/plain; charset=utf-8' }, body: contenido
    }),
  baseCargarBloqueos: (periodo, nombre, contenido) => solicitud(
    `/api/base/bloqueos?periodo=${encodeURIComponent(periodo)}&nombre=${encodeURIComponent(nombre || '')}`, {
      method: 'POST', headers: { 'Content-Type': 'text/plain; charset=utf-8' }, body: contenido
    }),
  baseEliminarArchivo: (id) => solicitud(`/api/base/archivos/${encodeURIComponent(id)}`, { method: 'DELETE' }),
  baseVaciar: (confirmacion, incluirMantenimiento) => solicitud('/api/base/vaciar', {
    method: 'POST', headers: JSON_CUERPO, body: JSON.stringify({ confirmacion, incluirMantenimiento })
  }),
  // Parámetros del sistema: mapa, semáforo y averías (editables solo con el perfil mysql).
  parametros: () => solicitud('/api/parametros'),
  guardarMapa: (anchoKm, altoKm) => solicitud('/api/parametros/mapa', {
    method: 'PUT', headers: JSON_CUERPO, body: JSON.stringify({ anchoKm, altoKm })
  }),
  guardarSemaforo: (tipo, corteBajo, corteAlto) => solicitud(
    `/api/parametros/semaforo/${encodeURIComponent(tipo)}`, {
      method: 'PUT', headers: JSON_CUERPO, body: JSON.stringify({ corteBajo, corteAlto })
    }),
  guardarAveria: (codigo, datos) => solicitud(`/api/parametros/averias/${encodeURIComponent(codigo)}`, {
    method: 'PUT', headers: JSON_CUERPO, body: JSON.stringify(datos)
  }),
  restablecerParametros: (que) => solicitud(
    `/api/parametros/restablecer?que=${encodeURIComponent(que)}`, { method: 'POST' }),
  flota: () => solicitud('/api/flota'),
  actualizarTipoFlota: (tipo, datos) => solicitud(`/api/flota/tipos/${encodeURIComponent(tipo)}`, {
    method: 'PUT', headers: JSON_CUERPO, body: JSON.stringify(datos)
  }),
  agregarUnidad: (datos) => solicitud('/api/flota/unidades', {
    method: 'POST', headers: JSON_CUERPO, body: JSON.stringify(datos)
  }),
  actualizarUnidad: (id, datos) => solicitud(`/api/flota/unidades/${encodeURIComponent(id)}`, {
    method: 'PUT', headers: JSON_CUERPO, body: JSON.stringify(datos)
  }),
  eliminarUnidad: (id) => solicitud(`/api/flota/unidades/${encodeURIComponent(id)}`, { method: 'DELETE' }),
  restablecerFlota: () => solicitud('/api/flota/restablecer', { method: 'POST' }),
  almacenes: () => solicitud('/api/datos/almacenes'),
  refrigerio: () => solicitud('/api/datos/refrigerio'),
  // Archivo del curso sumado a la corrida activa (operación día a día); no reemplaza el mes.
  cargarPedidosEnCorrida: (id, nombre, contenido) => solicitud(
    `/api/ejecuciones/${encodeURIComponent(id)}/pedidos?nombre=${encodeURIComponent(nombre || '')}`, {
      method: 'POST', headers: { 'Content-Type': 'text/plain; charset=utf-8' }, body: contenido
    }),
  bloqueos: (id) => solicitud(`/api/ejecuciones/${encodeURIComponent(id)}/bloqueos`),
  registrarBloqueos: (id, nombre, contenido) => solicitud(
    `/api/ejecuciones/${encodeURIComponent(id)}/bloqueos?nombre=${encodeURIComponent(nombre || '')}`, {
      method: 'POST', headers: { 'Content-Type': 'text/plain; charset=utf-8' }, body: contenido
    }),
  eventos: (id, desde = 0) => solicitud(
    `/api/ejecuciones/${encodeURIComponent(id)}/eventos?desde=${encodeURIComponent(desde)}`)
};

export function urlWebSocket(id) {
  const protocolo = location.protocol === 'https:' ? 'wss:' : 'ws:';
  return `${protocolo}//${location.host}/ws/ejecuciones/${encodeURIComponent(id)}`;
}
