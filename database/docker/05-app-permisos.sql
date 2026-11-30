-- Docker crea paqrap_app con permisos amplios antes de ejecutar los scripts de inicio.
-- El backend lee entradas y catalogos, y la carga masiva de bloqueos escribe los bloqueos
-- subidos desde la pantalla (archivo_fuente 'carga.bloqueos.*', bloqueo, bloqueo_vertice y las
-- ubicaciones que falten). Restringimos la cuenta a eso: no puede crear ni alterar tablas.
REVOKE ALL PRIVILEGES ON paqrap.* FROM 'paqrap_app'@'%';
GRANT SELECT ON paqrap.* TO 'paqrap_app'@'%';
GRANT INSERT ON paqrap.ubicacion TO 'paqrap_app'@'%';
GRANT INSERT, DELETE ON paqrap.archivo_fuente TO 'paqrap_app'@'%';
GRANT INSERT, DELETE ON paqrap.bloqueo TO 'paqrap_app'@'%';
GRANT INSERT, DELETE ON paqrap.bloqueo_vertice TO 'paqrap_app'@'%';
GRANT DELETE ON paqrap.ejecucion_archivo TO 'paqrap_app'@'%';
