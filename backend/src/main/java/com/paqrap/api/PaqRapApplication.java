package com.paqrap.api;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

@SpringBootApplication
public class PaqRapApplication {
    public static void main(String[] args) {
        SpringApplication aplicacion = new SpringApplication(PaqRapApplication.class);
        // Las dimensiones del mapa se leen de la base antes de crear el contexto (ver la clase).
        aplicacion.addListeners(new DimensionesDelMapaAlArrancar());
        aplicacion.run(args);
    }
}
