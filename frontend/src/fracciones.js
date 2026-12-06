/**
 * Pedido.fraccion añade letras al ID. Cuando un plan reemplaza un pedido por sus
 * fracciones, el padre histórico deja de ser otra cantidad pendiente que sumar.
 * Un padre aún publicado en ese plan o ya entregado conserva su registro.
 */
export function descartarPadresSustituidos(conocidos, publicados, entregados = new Set()) {
  const ids = new Set(publicados.map(p => p.id));
  for (const hijo of publicados) {
    const original = hijo.idOriginal || hijo.original || hijo.id;
    if (hijo.id === original) continue;
    for (const [id, padre] of conocidos) {
      if (ids.has(id) || entregados.has(id) || id === hijo.id
          || (padre.idOriginal || padre.original || padre.id) !== original) continue;
      if (hijo.id.startsWith(id) && /^[a-z]+$/.test(hijo.id.slice(id.length))) conocidos.delete(id);
    }
  }
}
