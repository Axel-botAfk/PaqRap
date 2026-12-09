package com.paqrap.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sin el perfil mysql la pantalla Parámetros muestra los valores del caso y se niega a escribir. */
@SpringBootTest(properties = {"paqrap.upload-dir=", "paqrap.data-dir=../codigo/paqrap/datos/reales"})
@AutoConfigureMockMvc
class ParametrosApiTest {
    @Autowired MockMvc mvc;

    @Test void enModoArchivosSeMuestranLosValoresPorDefectoSinPoderEditarlos() throws Exception {
        mvc.perform(get("/api/parametros")).andExpect(status().isOk())
                .andExpect(jsonPath("$.editable").value(false))
                .andExpect(jsonPath("$.fuente").value("ARCHIVOS"))
                .andExpect(jsonPath("$.mapa.anchoKm").value(70))
                .andExpect(jsonPath("$.mapa.altoKm").value(50))
                .andExpect(jsonPath("$.mapa.enUsoAnchoKm").value(70))
                .andExpect(jsonPath("$.mapa.requiereReinicio").doesNotExist())
                .andExpect(jsonPath("$.semaforo.length()").value(2))
                .andExpect(jsonPath("$.semaforo[0].tipo").value("CARGA"))
                .andExpect(jsonPath("$.semaforo[0].corteBajo").value(40))
                .andExpect(jsonPath("$.semaforo[0].corteAlto").value(70))
                .andExpect(jsonPath("$.semaforo[1].corteBajo").value(20))
                .andExpect(jsonPath("$.semaforo[1].corteAlto").value(60))
                .andExpect(jsonPath("$.averias.length()").value(3))
                .andExpect(jsonPath("$.averias[0].codigo").value("TIPO_1"))
                .andExpect(jsonPath("$.averias[0].permanenciaMinutos").value(120))
                .andExpect(jsonPath("$.averias[0].regresaAlCentral").value(false))
                .andExpect(jsonPath("$.averias[1].permanenciaMinutos").value(240))
                .andExpect(jsonPath("$.averias[1].regresaAlCentral").value(true))
                .andExpect(jsonPath("$.averias[2].diasTaller").value(2))
                .andExpect(jsonPath("$.averias[2].horaReingreso").value(15));
    }

    @Test void lasEscriturasRespondenConflictoEnModoArchivos() throws Exception {
        mvc.perform(put("/api/parametros/mapa").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"anchoKm\":80,\"altoKm\":60}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("BASE_NO_ACTIVA"));
        mvc.perform(put("/api/parametros/semaforo/CARGA").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"corteBajo\":30,\"corteAlto\":80}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("BASE_NO_ACTIVA"));
        mvc.perform(put("/api/parametros/averias/TIPO_1").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"permanenciaMinutos\":90,\"regresaAlCentral\":false}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("BASE_NO_ACTIVA"));
        mvc.perform(post("/api/parametros/restablecer"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("BASE_NO_ACTIVA"));
    }

    @Test void unaSolicitudIncompletaSeRechazaAntesDeTocarNada() throws Exception {
        mvc.perform(put("/api/parametros/mapa").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.codigo").value("PARAMETRO_INVALIDO"));
        mvc.perform(put("/api/parametros/semaforo/CARGA").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"corteBajo\":30}"))
                .andExpect(status().isBadRequest());
        mvc.perform(put("/api/parametros/averias/TIPO_1").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest());
    }
}
