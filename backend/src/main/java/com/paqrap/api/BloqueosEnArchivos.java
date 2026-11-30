package com.paqrap.api;

import com.paqrap.api.CargasDeBloqueos.Carga;
import com.paqrap.api.CargasDeBloqueos.Validacion;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentSkipListMap;

/**
 * Sin el perfil {@code mysql}, los bloqueos cargados se guardan tal como llegaron en
 * {@code paqrap.upload-dir} con un nombre que arma el servidor ({@code bloqueos.aaaamm.txt}) y se
 * vuelven a leer al arrancar. Si la carpeta no está configurada o no se puede escribir, la carga
 * vive en memoria y la respuesta lo dice.
 */
@Component
@Profile("!mysql")
final class BloqueosEnArchivos implements RepositorioBloqueos {
    private static final Logger LOG = LoggerFactory.getLogger(BloqueosEnArchivos.class);

    private final Path carpeta;
    private final Map<YearMonth, Carga> cargas = new ConcurrentSkipListMap<>();

    BloqueosEnArchivos(@Value("${paqrap.upload-dir:}") String carpetaConfigurada) {
        this.carpeta = carpetaConfigurada == null || carpetaConfigurada.isBlank() ? null
                : Path.of(carpetaConfigurada).toAbsolutePath().normalize();
        recuperar();
    }

    @Override public String destino() { return "ARCHIVOS"; }

    @Override public Optional<Carga> de(YearMonth periodo) { return Optional.ofNullable(cargas.get(periodo)); }

    @Override public List<Carga> todas() { return List.copyOf(cargas.values()); }

    @Override
    public synchronized Carga guardar(YearMonth periodo, String nombre, String texto,
                                      Validacion validacion) {
        boolean persistente = escribir(periodo, texto);
        Carga carga = new Carga(periodo, nombre,
                validacion.lineas().stream().map(CargasDeBloqueos.Linea::bloqueo).toList(),
                validacion.leidas(), validacion.errores(), LocalDateTime.now(), persistente);
        cargas.put(periodo, carga);
        return carga;
    }

    @Override
    public synchronized boolean eliminar(YearMonth periodo) {
        Carga quitada = cargas.remove(periodo);
        if (carpeta != null) {
            try { Files.deleteIfExists(archivo(periodo)); }
            catch (IOException e) { LOG.warn("No se pudo borrar la carga de bloqueos de {}", periodo, e); }
        }
        return quitada != null;
    }

    private boolean escribir(YearMonth periodo, String texto) {
        if (carpeta == null) return false;
        try {
            Files.createDirectories(carpeta);
            Path temporal = Files.createTempFile(carpeta, "carga-", ".tmp");
            Files.writeString(temporal, texto, StandardCharsets.UTF_8);
            Files.move(temporal, archivo(periodo), StandardCopyOption.REPLACE_EXISTING,
                    StandardCopyOption.ATOMIC_MOVE);
            return true;
        } catch (IOException | RuntimeException e) {
            LOG.warn("No se pudo guardar los bloqueos de {} en {}; quedan solo en memoria",
                    periodo, carpeta, e);
            return false;
        }
    }

    private void recuperar() {
        if (carpeta == null || !Files.isDirectory(carpeta)) return;
        try (var archivos = Files.list(carpeta)) {
            for (Path archivo : archivos.toList()) {
                String nombre = archivo.getFileName().toString();
                if (!nombre.matches("bloqueos\\.\\d{6}\\.txt")) continue;
                try {
                    YearMonth periodo = DatosService.parsearPeriodo(nombre.substring(9, 15));
                    Validacion v = CargasDeBloqueos.validar(
                            Files.readString(archivo, StandardCharsets.UTF_8), periodo);
                    if (v.lineas().isEmpty()) continue;
                    cargas.put(periodo, new Carga(periodo, nombre,
                            v.lineas().stream().map(CargasDeBloqueos.Linea::bloqueo).toList(),
                            v.leidas(), v.errores(), LocalDateTime.ofInstant(
                                    Files.getLastModifiedTime(archivo).toInstant(),
                                    ZoneId.systemDefault()), true));
                } catch (IOException | RuntimeException e) {
                    LOG.warn("Se ignora la carga de bloqueos {}", archivo, e);
                }
            }
        } catch (IOException e) {
            LOG.warn("No se pudo leer la carpeta de cargas {}", carpeta, e);
        }
    }

    private Path archivo(YearMonth periodo) {
        return carpeta.resolve("bloqueos." + DatosConCargas.aaaamm(periodo) + ".txt");
    }
}
