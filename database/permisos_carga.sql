-- PaqRap: permisos de escritura para la carga masiva desde la aplicacion.
--
-- La cuenta paqrap_app es de SOLO LECTURA. La pantalla Pedidos > Carga masiva guarda ventas y
-- bloqueos en la base y los puede eliminar, asi que necesita INSERT y DELETE, y unicamente sobre
-- las tablas de entradas y resultados. No recibe UPDATE, ni DROP, ni ALTER, ni acceso a otras
-- bases; el esquema y los catalogos (tipo_vehiculo, vehiculo, almacen) siguen siendo de solo lectura.
--
-- Ejecutar UNA vez con una cuenta administradora (admin) desde Workbench.
-- Si la cuenta de la aplicacion se creo para un host distinto de '%', cambiar '%' abajo.
--
-- Para quitar estos permisos y volver a solo lectura, vea el bloque comentado al final.

GRANT INSERT, DELETE ON paqrap.archivo_fuente TO 'paqrap_app'@'%';
GRANT INSERT, DELETE ON paqrap.pedido TO 'paqrap_app'@'%';
GRANT INSERT, DELETE ON paqrap.bloqueo TO 'paqrap_app'@'%';
GRANT INSERT, DELETE ON paqrap.bloqueo_vertice TO 'paqrap_app'@'%';
GRANT INSERT, DELETE ON paqrap.cliente TO 'paqrap_app'@'%';
GRANT INSERT, DELETE ON paqrap.ubicacion TO 'paqrap_app'@'%';

-- Solo DELETE: el mantenimiento se carga con script, la aplicacion unicamente puede quitarlo
-- cuando se pide vaciar tambien el mantenimiento.
GRANT DELETE ON paqrap.mantenimiento_programado TO 'paqrap_app'@'%';

-- Resultados de corridas: "Eliminar todo" los vacia para no dejar filas que apunten a pedidos borrados.
GRANT DELETE ON paqrap.pedido_vencido TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.entrega TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.plan_pedido_no_asignado TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.ruta_parada TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.ruta TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.medicion_planificacion TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.plan TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.resumen_dia TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.resumen_simulacion TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.averia TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.pedido_parte TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.ejecucion_almacen TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.ejecucion_vehiculo TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.ejecucion_tipo_vehiculo TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.ejecucion_archivo TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.ejecucion TO 'paqrap_app'@'%';

-- Comprobacion: debe listar SELECT en paqrap.* y los INSERT/DELETE de arriba.
SHOW GRANTS FOR 'paqrap_app'@'%';

-- Para volver a solo lectura (descomentar y ejecutar):
-- REVOKE ALL PRIVILEGES ON paqrap.* FROM 'paqrap_app'@'%';
-- GRANT SELECT ON paqrap.* TO 'paqrap_app'@'%';
