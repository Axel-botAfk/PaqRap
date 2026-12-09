# Despliegue de PaqRap

Esta carpeta contiene ejemplos de configuración para la VM del curso. El
servidor lo administra otro integrante del equipo; **ninguna instalación en
la VM se realiza desde esta rama**.

La arquitectura prevista es nginx (frontend estático en `/var/www/paqrap`),
API y WebSocket redirigidos al backend Java en `127.0.0.1:8081`, y datos del
curso en `/opt/paqrap/datos/reales`. El Tomcat del curso en 8080 no se toca.

| Archivo del repositorio | Destino sugerido en la VM |
| --- | --- |
| `nginx/paqrap.conf` | `/etc/nginx/sites-available/paqrap` |
| `systemd/paqrap.service` | `/etc/systemd/system/paqrap.service` |
| `backend/target/paqrap-backend-1.0-SNAPSHOT.jar` | `/opt/paqrap/paqrap.jar` |
| `frontend/dist/` | `/var/www/paqrap/` |
| `codigo/paqrap/datos/reales/` | `/opt/paqrap/datos/reales/` |

La configuración real de nginx, HTTPS, el usuario del servicio y cualquier
política de acceso deben revisarse con el responsable antes de reemplazar el
HTML que ya está publicado. No subir llaves, contraseñas ni `.env` al repo.

### Carga masiva de ventas (una sola vez en la VM)

El workflow de `main` no toca nginx ni systemd, así que para que la pantalla «Carga masiva»
funcione en la VM hay que aplicar a mano estos dos cambios:

1. Copiar el bloque `location = /api/datos/ventas` de `nginx/paqrap.conf` al sitio real
   (permite 4 MB solo en esa ruta; el resto de `/api/` sigue en 16 KB) y recargar:
   `sudo nginx -t && sudo systemctl reload nginx`. Sin esto, la carga responde 413.
2. Crear la carpeta donde el servidor guarda los archivos cargados, fuera de
   `datos/reales` (el despliegue la vacía): `sudo install -d -o paqrap -g paqrap /opt/paqrap/cargas`.
   Con `WorkingDirectory=/opt/paqrap` el backend ya la usa por defecto; si no puede
   escribir en ella, la carga queda solo en memoria y la pantalla lo avisa.

### Carga de ventas y bloqueos en la base de datos (perfil mysql)

La pestaña Pedidos > Carga masiva tiene tres partes (Ventas, Bloqueos y Eliminar datos) que
**escriben en MySQL**. Solo funcionan cuando el backend arranca con el perfil `mysql`; en modo
archivos la pantalla sigue ofreciendo únicamente la carga de ventas en memoria y lo avisa.

1. **Permisos.** La cuenta `paqrap_app` es de solo lectura. Un administrador debe ejecutar una vez
   [`database/permisos_carga.sql`](../database/permisos_carga.sql) en Workbench: da INSERT y DELETE
   solo sobre las tablas de entradas (nada de UPDATE, DROP ni ALTER).
2. **Arranque con MySQL.** El jar debe compilarse con `-Pmysql` (incluye el driver) y arrancar con
   `--spring.profiles.active=mysql`, con `PAQRAP_DB_CONFIG` (ruta de `db.properties`, contraseña
   cifrada) y `PAQRAP_DB_KEY` como variables de entorno del servicio. La IP de la VM debe estar
   permitida en el grupo de seguridad de RDS. `GET /api/salud` debe responder `"fuente":"MYSQL"`.
3. **nginx.** Copiar el bloque `location ~ ^/api/base/(ventas|bloqueos)$` de `nginx/paqrap.conf`
   (4 MB solo en esas dos rutas) y recargar; sin esto la carga responde 413.
4. **Antes de entregar o de presentar:** abrir Pedidos > Carga masiva > Eliminar datos y vaciar la
   base (el profesor exige entregar la solución sin ventas ni bloqueos cargados).

**No existe todavía un workflow de GitHub Actions para despliegue automático.**
La preparación y verificación manual está en [BETA_ENTREGA.md](BETA_ENTREGA.md).
