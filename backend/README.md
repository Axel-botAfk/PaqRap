# Backend de PaqRap

API REST y WebSocket para ejecutar el simulador Java con GRASP o Busqueda Tabu
iniciada con Vecino Mas Cercano. Lee los archivos de `codigo/paqrap/datos/reales`.

## Requisitos y arranque

- JDK 17 o superior y Maven 3.9 o superior.
- Desde la raiz del repositorio: `mvn clean package`.
- Desde la raiz: `java -jar backend/target/paqrap-backend-1.0-SNAPSHOT.jar`.
- Por defecto escucha solo en `127.0.0.1:8080`. `GET /api/salud` debe
  responder `{"estado":"OK"}`.
- Si se arranca fuera de la raiz, configurar `PAQRAP_DATA_DIR` con la ruta
  absoluta a `codigo/paqrap/datos/reales`. `PAQRAP_PORT` y
  `PAQRAP_BIND_ADDRESS` son opcionales.

No se necesita `.env` ni base de datos. Las ejecuciones se mantienen en
memoria y se pierden al reiniciar el proceso.

Para usar MySQL como fuente de pedidos, bloqueos, mantenimiento, almacenes y
vehículos, consulta [`database/README.md`](../database/README.md). La conexión
se activa con `-Pmysql` al compilar y `--spring.profiles.active=mysql` al
ejecutar. `db.properties` externo contiene la contraseña cifrada y
`PAQRAP_DB_KEY` contiene la clave de descifrado. Las ejecuciones y sus
resultados **todavía no** se persisten.

## Contrato con la GUI

| Metodo y ruta | Descripcion |
| --- | --- |
| `GET /api/salud` | Salud basica. |
| `GET /api/datos/periodos` | Lista de periodos `aaaamm` disponibles. |
| `GET /api/datos/periodos/{aaaamm}` | Conteos del periodo. |
| `GET /api/datos/mapa/{aaaamm}` | Almacenes y bloqueos del periodo para la GUI. |
| `POST /api/datos/pedidos` | Guarda un pedido individual; con `ejecucionId` lo incorpora también a esa corrida activa. `solicitudId` permite reintentar sin duplicarlo. |
| `GET /api/datos/pedidos?periodo=aaaamm` | Consulta las altas manuales del mes, incluso sin una corrida iniciada. |
| `POST /api/datos/ventas?periodo=aaaamm&nombre=...` | Valida un TXT mensual y reemplaza sus ventas base para las siguientes corridas; conserva altas manuales, bloqueos y mantenimiento. |
| `GET /api/datos/ventas` | Historial de cargas mensuales vigentes. |
| `DELETE /api/datos/ventas/{aaaamm}` | Quita la carga mensual y vuelve a la fuente base; conserva las altas individuales. |
| `GET /api/base` | Estado de la base: conteos, archivos guardados y lo que vive fuera de ella. Con modo archivos responde `disponible: false`. |
| `POST /api/base/ventas?periodo=aaaamm&nombre=...` | Solo perfil `mysql`. Valida el TXT y guarda el mes en `pedido` (transacción); recargar el mes lo reemplaza. |
| `POST /api/base/bloqueos?periodo=aaaamm&nombre=...` | Solo perfil `mysql`. Valida el TXT y guarda el mes en `bloqueo` y `bloqueo_vertice`. |
| `DELETE /api/base/archivos/{id}` | Solo perfil `mysql`. Elimina un archivo guardado y sus pedidos o bloqueos. |
| `POST /api/base/vaciar` | Solo perfil `mysql`. Cuerpo `{"confirmacion":"ELIMINAR","incluirMantenimiento":false}`; vacía pedidos, bloqueos y corridas guardadas, y quita cargas en memoria y pedidos manuales. Requiere `database/permisos_carga.sql`. |
| `GET /api/parametros` | Dimensiones del mapa, rangos del semáforo y atributos de las averías, cada uno con su valor por defecto. En modo archivos devuelve los valores del caso con `editable: false`. |
| `PUT /api/parametros/mapa` | Solo perfil `mysql`. Cuerpo `{"anchoKm":70,"altoKm":50}`. **Rige de inmediato, sin reiniciar**: la operación día a día, las validaciones y las corridas nuevas usan el tamaño nuevo en su siguiente consulta, y los datos ya cargados no se tocan. Rechaza (409) un mapa menor que las ubicaciones cargadas (`MAPA_MENOR_QUE_LOS_DATOS`) o que las unidades y pedidos de las corridas vivas (`MAPA_MENOR_QUE_LAS_UNIDADES`). La respuesta trae `enUsoAnchoKm/enUsoAltoKm`, lo que el servidor tiene aplicado. |
| `PUT /api/parametros/semaforo/{CARGA\|STOCK}` | Solo perfil `mysql`. Cuerpo `{"corteBajo":40,"corteAlto":70}` con 1 ≤ bajo < alto ≤ 99. |
| `PUT /api/parametros/averias/{TIPO_1\|TIPO_2\|TIPO_3}` | Solo perfil `mysql`. Cuerpo `{"permanenciaMinutos":120,"regresaAlCentral":false,"diasTaller":null,"horaReingreso":null}` (días y hora solo en el tipo 3). Rige para las averías que se registren desde ese momento; las ya registradas conservan su regla. |
| `POST /api/parametros/restablecer?que=mapa\|semaforo\|averias\|todo` | Solo perfil `mysql`. Devuelve los valores por defecto guardados en la base. Requiere `database/parametros_sistema.sql`. |
| `POST /api/ejecuciones` | Inicia una corrida; devuelve 202 e identificador. |
| `GET /api/ejecuciones/{id}` | Estado e instantanea mas reciente. |
| `GET /api/ejecuciones/{id}/fotogramas?desde=N` | Posiciones ejecutadas al cierre de cada salto, en páginas de hasta 100 fotogramas. |
| `GET /api/ejecuciones/{id}/planes?desde=N` | Versiones históricas del plan, paginadas, para sincronizar rutas con el reloj reproducido. |
| `GET /api/ejecuciones/{id}/inventario` | Stock actual de los almacenes al reloj publicado. |
| `GET /api/ejecuciones/{id}/averias` | Averías registradas y su estado. |
| `POST /api/ejecuciones/{id}/averias` | Registra una avería durante una corrida activa. |
| `POST /api/ejecuciones/{id}/cancelar` | Detiene la corrida (estado `CANCELADA`). |
| `POST /api/ejecuciones/{id}/pausar` | Congela el ritmo; estado `PAUSADA`. |
| `POST /api/ejecuciones/{id}/reanudar` | Retoma la ventana donde quedó; estado `EN_CURSO`. |
| `POST /api/ejecuciones/{id}/pedidos?nombre=…` | Archivo de pedidos en formato del curso (`text/plain`) que entra a una corrida activa; devuelve leídas, registradas, ajustadas, repetidas y errores por línea. |
| `POST /api/ejecuciones/{id}/bloqueos?nombre=…` | Bloqueos en formato del curso (`text/plain`) aplicados desde el siguiente corte; 202. |
| `GET /api/ejecuciones/{id}/bloqueos` | Bloqueos registrados en vivo en esa corrida. |
| `GET /api/datos/almacenes` | Almacenes de la ciudad, sin depender de un mes del catálogo. |
| `GET /api/datos/refrigerio` | Horario de refrigerio del motor (`horasInicio`, `duracionMinutos`), para el mapa de la operación. |
| `GET /api/datos/ventas` | Meses de ventas cargados desde la pantalla. |
| `POST /api/datos/ventas?periodo=aaaamm&nombre=…` | Carga masiva del archivo mensual (cuerpo `text/plain`, hasta 4 MB); reemplaza los pedidos de ese mes. |
| `DELETE /api/datos/ventas/{aaaamm}` | Quita la carga y vuelve a los datos originales del mes. |
| `GET /api/flota` | Flota vigente: atributos por tipo (capacidad, velocidad, costo) y unidades con su nodo de partida y estado. |
| `PUT /api/flota/tipos/{tipo}` | Cambia capacidad, velocidad o costo de un tipo (`AUTO`, `MOTO`, `BICICLETA`). |
| `POST /api/flota/unidades` | Agrega una unidad; el código TTNN lo asigna el servidor. |
| `PUT /api/flota/unidades/{id}` | Activa o desactiva una unidad, o cambia su nodo de partida. |
| `DELETE /api/flota/unidades/{id}` | Elimina una unidad agregada (las de la flota base solo se desactivan). |
| `POST /api/flota/restablecer` | Vuelve a la flota y a los valores del caso. |
| `GET /api/ejecuciones/{id}/eventos?desde=N` | Hechos de la operación: `AVERIA_REGISTRADA`, `AVERIA_APLICADA`, `REPLANIFICACION` (pedido, unidad anterior y nueva o por planificar) y `COLAPSO`. |
| `WS /ws/ejecuciones/{id}` | Instantanea inicial y eventos posteriores. |

## Operación día a día

No es una simulación ni se configura: el servidor la abre sola al arrancar
(`paqrap.operacion-diaria.automatica`, variable `PAQRAP_OPERACION_AUTOMATICA`, por
defecto `true`). Corre a tiempo real (K = 1) con cortes cada 20 s (Sa = Sc = 20 s),
empieza en el siguiente múltiplo de 20 s de la hora de `paqrap.zona-horaria`
(`PAQRAP_ZONA_HORARIA`, por defecto `America/Lima`) y usa Búsqueda Tabú.

- Arranca **limpia**: sin ventas del catálogo, sin bloqueos del archivo mensual y sin
  mantenimiento preventivo. Solo planifica lo que se registre mientras corre.
- `POST /api/ejecuciones` con `OPERACION_DIARIA` devuelve 409 `OPERACION_AUTOMATICA`;
  pausar y reanudar devuelven 409 `OPERACION_SIN_PAUSA`.
- La corrida abierta aparece en `GET /api/ejecuciones/activas?escenario=OPERACION_DIARIA`.
  `cancelar` la cierra y abre otra limpia en el acto («Reiniciar operación»).
- Pedidos: `POST /api/datos/pedidos` con `ejecucionId` de la operación, o el archivo por
  `POST /api/ejecuciones/{id}/pedidos`. La recepción efectiva es max(fecha, ahora): sin
  fecha o con fecha pasada, entra ahora (se informa como ajustada); con fecha futura,
  entra en el corte de ese minuto. Reenviar el mismo archivo no duplica pedidos.
- Bloqueos: `POST /api/ejecuciones/{id}/bloqueos`; el mes sale del nombre
  (`bloqueo.2612.txt` o `aaaamm`) y se rechazan líneas ya vencidas o fuera de la ciudad.
- Las unidades respetan el refrigerio del motor (11:00, 19:00 y 03:00, una hora) y la hora de
  acondicionamiento tras cada entrega, como en las simulaciones: un pedido registrado a las 19:10
  sale a las 20:00. Si un corte encuentra a una unidad a mitad de cuadra, la termina y queda
  ocupada hasta llegar a esa esquina; así avanza aunque una cuadra tome más que los 20 s de un corte.
- Los pedidos se guardan en `pedidos.aaaamm.txt` como las altas individuales; la corrida
  vive en memoria: recargar la página no la pierde, reiniciar el backend sí (se abre otra).

Alta individual (`POST /api/datos/pedidos`, JSON):

```json
{"solicitudId":"cf0ac90d-2227-47f3-8a1d-eb99e7d52f07","cliente":"c4910","destino":{"x":28,"y":14},"cantidad":2,"horasPlazo":36,"fechaRegistro":"2026-09-01T08:00","ejecucionId":null}
```

La GUI genera una clave por alta y la conserva al reintentar; reutilizarla para datos diferentes
devuelve 409. Con `ejecucionId` de una simulación, la fecha debe quedar desde el siguiente corte no
procesado hasta antes del fin de la corrida: no se reescribe el pasado. En la operación
día a día `fechaRegistro` es opcional (ver arriba). El pedido se encola, participa en el plan
posterior y genera `PEDIDO_REGISTRADO`; la aceptación no garantiza su asignación o entrega.
El mismo pedido queda disponible en futuras corridas, sumado a las ventas del periodo.

Ambas cargas se guardan en `PAQRAP_UPLOAD_DIR` (por defecto `cargas/`), también con la fuente
MySQL: el usuario SQL sigue siendo de solo lectura. No se insertan en las tablas de ventas.
Los archivos `pedidos.aaaamm.txt` conservan las altas e identificadores; `ventas.aaaamm.txt`
conserva la carga mensual. Configurar una carpeta persistente y escribible en el despliegue.
Si la variable se deja vacía, la respuesta indica `persistente=false`; si una carpeta configurada
no se puede escribir, la API devuelve 503 sin aplicar la modificación. Las cargas mensuales
no modifican una corrida ya iniciada. Límite: 4 MiB UTF-8 y 100000 líneas; los errores por línea
se informan y se descartan, pero un archivo sin pedidos válidos se rechaza y conserva el anterior.
Al cruzar meses, los correlativos repetidos del TXT se distinguen por el periodo.

Para cinco dias usar `PERIODO_5_DIAS`; para colapso usar `COLAPSO` y,
opcionalmente, `horizonteDias` entre 1 y 60. El segundo algoritmo se llama
`TABU`. El campo `pausaMs` (0 a 500) se sigue aceptando por compatibilidad,
pero ya no hace falta para registrar averías. El cuerpo de avería es
`{"unidadId":"TA01","tipo":"TIPO_3"}`. El stock de `/datos/mapa` es inicial;
`/ejecuciones/{id}/inventario` es dinámico y el central devuelve
`ilimitado=true`, `disponible=null`.

El `inicio` debe caer en un periodo con archivos disponibles; no se
admiten nombres de archivo enviados por el cliente. Los eventos son objetos
`{"tipo":"PROGRESO","ejecucion":{...}}`; `INSTANTANEA`, `INICIADA`,
`CALCULANDO_RUTAS`, `PLAN_SIN_ASIGNACIONES`, `COLAPSO`, `TERMINADA`, `FALLIDA` y `CANCELADA` son
otros tipos posibles. Ante desconexion del WebSocket, consultar el mismo ID
por REST. Las `rutas` son el plan vigente, no entregas ya realizadas; la
cantidad entregada se toma de `avance` o `resumen`.
Durante una replanificación, `calculandoRutas=true` y `rutas=[]` evitan
presentar el plan anterior como si fuera el nuevo. Al publicarse el plan,
el indicador vuelve a `false`.

Los fotogramas registran las posiciones de las unidades **después** de avanzar
el reloj, sin ralentizar el motor ni falsear las mediciones de tiempo. La
respuesta incluye `primero`, `siguiente`, `completo` y `fotogramas`; el cliente
usa `siguiente` para consultar la página posterior. Se conservan como máximo
2048 fotogramas por ejecución en memoria, por lo que una corrida muy larga
puede descartar los más antiguos. El último fotograma alimenta las posiciones
de vehículos de la respuesta final. Como las ejecuciones, este historial se
pierde al reiniciar el backend.

Cada replanificación guarda además un `PlanVista` con `reloj` y todas las
rutas y paradas simultáneas de ese instante. `/planes` se pagina igual que
`/fotogramas` y conserva hasta 2048 versiones por ejecución. El plan sirve
para mostrar lo previsto en ese momento; no equivale a un historial GPS ni
certifica la entrega de cada pedido.

## Ritmo de la simulación

La corrida se publica por ventanas: cada `Sa` segundos reales sale una
ventana de unos `Sc` minutos simulados (`K = Sc / Sa`). El simulador conserva
su propia cadencia de replanificación (latido de 30 min, mínimo de 15 y cortes
por llegadas, bloqueos y averías; en la operación día a día, latido de 20 s), así que **el ritmo no cambia ninguna
decisión**: solo decide cuándo se publica. El backend junta las iteraciones
hasta cruzar el siguiente límite de una grilla fija de `Sc`, publica la
ventana entera (planes, recorridos, posiciones e inventario) y espera n × Sa
(n = límites cruzados, más de uno solo a tiempo real) descontando lo que tardó
el cálculo. Así la duración total es N × Sa.

| Escenario | Por defecto | Campos opcionales |
| --- | --- | --- |
| `PERIODO_5_DIAS` | 40 min reales: 120 ventanas de 1 h cada 20 s | `duracionObjetivoMin` (30 a 60) o `minutosPorVentana` + `segundosPorVentana` (el total debe quedar entre 30 y 60 min) |
| `OPERACION_DIARIA` | Tiempo real: 20 s simulados cada 20 s, replanificación en cada corte | Ninguno: se abre sola |
| `COLAPSO` | 2 h simuladas cada 10 s (30 días ≤ 1 h); se corta en el primer pedido vencido | `minutosPorVentana`, `segundosPorVentana` |

`ejecucion.ritmo` trae `saMs`, `minutosPorVentana`, `ventana`/`ventanas`,
`relojDesde`/`relojHasta` de la ventana visible, su `duracionVentanaMs` y su
`k` real, `publicadoMs` (cuándo se publicó) y `servidorAhoraMs`; con eso la
GUI ancla su reloj al tiempo real.
En pausa llega `transcurridoAlPausarMs`. `ejecucion.trayectos` son los hitos
de cada unidad en la ventana (salida, almacén, entrega, fin de entrega,
inicio y fin de retorno y corte) con su hora; cada `PlanVista` los guarda junto a `hasta`. Si la
corrida colapsa, `ejecucion.colapso` detalla pedido, instante, ventana,
tiempo real y métricas en ese momento. Hasta tres corridas avanzan a la vez.

Las coordenadas son celdas de la grilla del modelo, no latitud/longitud. La
GUI React consume este contrato; el HTML v6 permanece como referencia visual.

## Seguridad y limites

- `.gitignore` excluye `.env`, llaves y artefactos de compilacion. No colocar
  secretos en archivos versionados ni en el frontend.
- Se validan formato de fecha, enums, horizonte, UUID y periodo. Los errores
  de API no devuelven trazas ni rutas del servidor.
- El servidor ejecuta una simulacion por vez y admite dos en cola; las instantaneas
  expiran tras dos horas. El perfil MySQL usa consultas parametrizadas y un
  usuario de solo lectura; no construye SQL con entrada HTTP concatenada.
- El despliegue publico requiere autenticacion/autorizacion o restriccion de
  acceso, ademas de limite por cliente. Actualmente quien conoce un UUID
  puede leer o cancelar su corrida; no usar este backend como servicio publico
  multiusuario sin esos controles.

La guia de decisiones y pruebas pendientes esta en [GUIA_IMPLEMENTACION.md](GUIA_IMPLEMENTACION.md).

## Mantenimiento de flota

`FlotaService` guarda en memoria los cambios hechos desde la pantalla «Mantenimiento de flota»
sobre la flota base de la fuente de datos. Cada corrida toma una copia al crearse, con su propia
`ConfiguracionFlota`: los cambios rigen para las corridas que se inicien después y no alteran una
corrida en marcha. Como las corridas, se pierden al reiniciar el servidor. `VehiculoVista` publica
además `kmAlOrigen` (por calles, con los bloqueos del instante) y `kmRecorridos` (desde la última
carga en almacén) para las búsquedas y ordenamientos por distancia de la lista de unidades.

## Carga masiva de ventas

`CargasDePedidos` valida el archivo con las reglas de `frontend/src/pedidos.js` y lo guarda en
`paqrap.upload-dir` (`PAQRAP_UPLOAD_DIR`, por defecto `cargas/` en el directorio de trabajo);
al arrancar se vuelven a leer. `DatosConCargas` es la `DatosFuente` primaria: sobre la fuente
base (archivos o MySQL) reemplaza los pedidos de los meses cargados y conserva sus bloqueos y
mantenimiento. No escribe en MySQL, así que el usuario de la aplicación sigue siendo de solo
lectura. Si la carpeta no se puede escribir, la carga queda en memoria y la respuesta trae
`persistente: false`.
