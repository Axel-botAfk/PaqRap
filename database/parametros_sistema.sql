-- PaqRap: parametros del sistema editables (mapa, semaforo, averias).
--
-- Antes estaban fijos en el codigo (Ciudad.java 70x50, umbrales.js en el navegador, TipoAveria.java).
-- Ahora viven en la base. Cada fila trae su valor ACTUAL (el que se edita desde la pantalla) y su
-- valor POR DEFECTO (columnas defecto_*, el del caso del curso). Los valores iniciales son los que
-- el sistema ya usaba, de modo que despues de ejecutar este script NADA cambia hasta que alguien edite.
--
-- Es idempotente: se puede ejecutar mas de una vez. No pisa valores ya editados (INSERT IGNORE) y no
-- borra datos. Ejecutar con una cuenta administradora (admin) desde Workbench, con la base paqrap.
-- Requiere MySQL 8.0.19 o superior (ALTER TABLE ... DROP CONSTRAINT).

USE paqrap;

-- ---------------------------------------------------------------------------------------------
-- 1. Dimensiones del mapa (B01). Una sola fila (id = 1).
-- ---------------------------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS parametro_mapa (
  id TINYINT UNSIGNED NOT NULL DEFAULT 1,
  ancho_km SMALLINT UNSIGNED NOT NULL,
  alto_km SMALLINT UNSIGNED NOT NULL,
  defecto_ancho_km SMALLINT UNSIGNED NOT NULL,
  defecto_alto_km SMALLINT UNSIGNED NOT NULL,
  actualizado_en TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  CONSTRAINT ck_parametro_mapa_fila CHECK (id = 1),
  CONSTRAINT ck_parametro_mapa_ancho CHECK (ancho_km BETWEEN 1 AND 255),
  CONSTRAINT ck_parametro_mapa_alto CHECK (alto_km BETWEEN 1 AND 255),
  CONSTRAINT ck_parametro_mapa_defecto CHECK (defecto_ancho_km BETWEEN 1 AND 255 AND defecto_alto_km BETWEEN 1 AND 255)
) ENGINE=InnoDB;

INSERT IGNORE INTO parametro_mapa (id, ancho_km, alto_km, defecto_ancho_km, defecto_alto_km)
VALUES (1, 70, 50, 70, 50);

-- ubicacion.x e y estaban limitados a 70 y 50 por CHECK. Con el mapa editable ese limite pasa a la
-- aplicacion (que rechaza guardar un mapa menor que las ubicaciones ya cargadas). Las columnas son
-- TINYINT UNSIGNED, asi que el tope fisico es 255, igual que en parametro_mapa.
SET @q = (SELECT IF(COUNT(*) > 0, 'ALTER TABLE ubicacion DROP CONSTRAINT ck_ubicacion_x', 'DO 0')
          FROM information_schema.table_constraints
          WHERE constraint_schema = DATABASE() AND table_name = 'ubicacion'
            AND constraint_name = 'ck_ubicacion_x' AND constraint_type = 'CHECK');
PREPARE s FROM @q; EXECUTE s; DEALLOCATE PREPARE s;

SET @q = (SELECT IF(COUNT(*) > 0, 'ALTER TABLE ubicacion DROP CONSTRAINT ck_ubicacion_y', 'DO 0')
          FROM information_schema.table_constraints
          WHERE constraint_schema = DATABASE() AND table_name = 'ubicacion'
            AND constraint_name = 'ck_ubicacion_y' AND constraint_type = 'CHECK');
PREPARE s FROM @q; EXECUTE s; DEALLOCATE PREPARE s;

-- ---------------------------------------------------------------------------------------------
-- 2. Rangos del semaforo (B06). Una fila por indicador.
--    CARGA: unidades de transporte. Rojo bajo corte_bajo, ambar hasta corte_alto, verde desde ahi.
--    STOCK: almacenes. Rojo (critico) bajo corte_bajo, ambar (advertencia) hasta corte_alto.
--    Son porcentajes: 1 <= corte_bajo < corte_alto <= 99. El "vacio" es aparte (0 %).
-- ---------------------------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS umbral_semaforo (
  tipo VARCHAR(5) NOT NULL,
  corte_bajo TINYINT UNSIGNED NOT NULL,
  corte_alto TINYINT UNSIGNED NOT NULL,
  defecto_bajo TINYINT UNSIGNED NOT NULL,
  defecto_alto TINYINT UNSIGNED NOT NULL,
  actualizado_en TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (tipo),
  CONSTRAINT ck_umbral_tipo CHECK (tipo IN ('CARGA', 'STOCK')),
  CONSTRAINT ck_umbral_actual CHECK (corte_bajo >= 1 AND corte_bajo < corte_alto AND corte_alto <= 99),
  CONSTRAINT ck_umbral_defecto CHECK (defecto_bajo >= 1 AND defecto_bajo < defecto_alto AND defecto_alto <= 99)
) ENGINE=InnoDB;

INSERT IGNORE INTO umbral_semaforo (tipo, corte_bajo, corte_alto, defecto_bajo, defecto_alto) VALUES
  ('CARGA', 40, 70, 40, 70),
  ('STOCK', 20, 60, 20, 60);

-- ---------------------------------------------------------------------------------------------
-- 3. Atributos de las averias tipo 1, 2 y 3 (B07, B08, B09).
--    permanencia_minutos: cuanto se queda la unidad donde se averio (ventana para trasvasar carga).
--    regresa_al_central: 1 = al terminar la permanencia la unidad pasa al almacen central.
--    regla_reingreso (no se edita desde la pantalla, define el tipo de averia):
--      PERMANENCIA          reingresa al cumplirse la permanencia (tipo 1).
--      FIN_TURNO_SIGUIENTE  reingresa al final del turno siguiente al de la averia (tipo 2).
--      TALLER               minimo dias_taller dias fuera y reingresa a hora_reingreso (tipo 3).
-- ---------------------------------------------------------------------------------------------
CREATE TABLE IF NOT EXISTS tipo_averia (
  codigo VARCHAR(6) NOT NULL,
  descripcion VARCHAR(120) NOT NULL,
  regla_reingreso VARCHAR(20) NOT NULL,
  permanencia_minutos INT UNSIGNED NOT NULL,
  regresa_al_central TINYINT(1) NOT NULL,
  dias_taller TINYINT UNSIGNED NULL,
  hora_reingreso TINYINT UNSIGNED NULL,
  defecto_permanencia_minutos INT UNSIGNED NOT NULL,
  defecto_regresa_al_central TINYINT(1) NOT NULL,
  defecto_dias_taller TINYINT UNSIGNED NULL,
  defecto_hora_reingreso TINYINT UNSIGNED NULL,
  actualizado_en TIMESTAMP NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (codigo),
  CONSTRAINT ck_tipo_averia_codigo CHECK (codigo IN ('TIPO_1', 'TIPO_2', 'TIPO_3')),
  CONSTRAINT ck_tipo_averia_regla CHECK (regla_reingreso IN ('PERMANENCIA', 'FIN_TURNO_SIGUIENTE', 'TALLER')),
  CONSTRAINT ck_tipo_averia_permanencia CHECK (permanencia_minutos BETWEEN 1 AND 10080
    AND defecto_permanencia_minutos BETWEEN 1 AND 10080),
  CONSTRAINT ck_tipo_averia_regresa CHECK (regresa_al_central IN (0, 1) AND defecto_regresa_al_central IN (0, 1)),
  CONSTRAINT ck_tipo_averia_taller CHECK (
    (regla_reingreso = 'TALLER'
       AND dias_taller BETWEEN 1 AND 30 AND hora_reingreso BETWEEN 0 AND 23
       AND defecto_dias_taller BETWEEN 1 AND 30 AND defecto_hora_reingreso BETWEEN 0 AND 23)
    OR (regla_reingreso <> 'TALLER'
       AND dias_taller IS NULL AND hora_reingreso IS NULL
       AND defecto_dias_taller IS NULL AND defecto_hora_reingreso IS NULL))
) ENGINE=InnoDB;

INSERT IGNORE INTO tipo_averia
  (codigo, descripcion, regla_reingreso, permanencia_minutos, regresa_al_central, dias_taller, hora_reingreso,
   defecto_permanencia_minutos, defecto_regresa_al_central, defecto_dias_taller, defecto_hora_reingreso) VALUES
  ('TIPO_1', 'Reparacion en sitio: la unidad sigue su ruta donde estaba',
   'PERMANENCIA', 120, 0, NULL, NULL, 120, 0, NULL, NULL),
  ('TIPO_2', 'Vuelve al almacen central; reingresa al final del turno siguiente',
   'FIN_TURNO_SIGUIENTE', 240, 1, NULL, NULL, 240, 1, NULL, NULL),
  ('TIPO_3', 'Mantenimiento prolongado: dias de taller y reingreso a una hora fija',
   'TALLER', 240, 1, 2, 15, 240, 1, 2, 15);

-- ---------------------------------------------------------------------------------------------
-- 4. Permisos. La cuenta de la aplicacion (paqrap_app) ya tiene SELECT sobre paqrap.*.
--    Estas tablas solo necesitan UPDATE: las filas ya existen, la aplicacion no las crea ni las borra,
--    asi los valores por defecto nunca se pierden. Si la cuenta no es '%', cambiar el host.
-- ---------------------------------------------------------------------------------------------
GRANT UPDATE ON paqrap.parametro_mapa TO 'paqrap_app'@'%';
GRANT UPDATE ON paqrap.umbral_semaforo TO 'paqrap_app'@'%';
GRANT UPDATE ON paqrap.tipo_averia TO 'paqrap_app'@'%';

-- ---------------------------------------------------------------------------------------------
-- Comprobacion: debe devolver 1 fila de mapa, 2 de semaforo y 3 de averias, con actual = defecto.
-- ---------------------------------------------------------------------------------------------
SELECT * FROM parametro_mapa;
SELECT * FROM umbral_semaforo;
SELECT codigo, permanencia_minutos, regresa_al_central, dias_taller, hora_reingreso FROM tipo_averia;

-- Restablecer los valores por defecto (lo que hara el boton "Restablecer" de la pantalla):
--   UPDATE parametro_mapa SET ancho_km = defecto_ancho_km, alto_km = defecto_alto_km WHERE id = 1;
--   UPDATE umbral_semaforo SET corte_bajo = defecto_bajo, corte_alto = defecto_alto;
--   UPDATE tipo_averia SET permanencia_minutos = defecto_permanencia_minutos,
--          regresa_al_central = defecto_regresa_al_central, dias_taller = defecto_dias_taller,
--          hora_reingreso = defecto_hora_reingreso;
