package com.paqrap.api;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** Sin el perfil mysql no hay base: las rutas de escritura deben negarse sin tocar nada. */
@SpringBootTest(properties = {"paqrap.upload-dir=", "paqrap.data-dir=../codigo/paqrap/datos/reales"})
@AutoConfigureMockMvc
class BaseDatosApiTest {
    @Autowired MockMvc mvc;

    @Test void enModoArchivosLaBaseSeInformaNoDisponible() throws Exception {
        mvc.perform(get("/api/base")).andExpect(status().isOk())
                .andExpect(jsonPath("$.disponible").value(false))
                .andExpect(jsonPath("$.fuente").value("ARCHIVOS"))
                .andExpect(jsonPath("$.archivos.length()").value(0));
    }

    @Test void lasRutasDeEscrituraRespondenConflictoEnModoArchivos() throws Exception {
        mvc.perform(post("/api/base/ventas").param("periodo", "202612")
                        .contentType(MediaType.TEXT_PLAIN).content("01d08h00m:1,1,c1,1,36"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("BASE_NO_ACTIVA"));
        mvc.perform(post("/api/base/bloqueos").param("periodo", "202612")
                        .contentType(MediaType.TEXT_PLAIN).content("01d00h00m-01d01h00m:1,1,2,1"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("BASE_NO_ACTIVA"));
        mvc.perform(delete("/api/base/archivos/1"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("BASE_NO_ACTIVA"));
    }

    @Test void vaciarExigeLaPalabraDeConfirmacionAntesDeCualquierOtraCosa() throws Exception {
        mvc.perform(post("/api/base/vaciar").contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("CONFIRMACION_REQUERIDA"));
        mvc.perform(post("/api/base/vaciar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmacion\":\"eliminar\"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/base/vaciar").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"confirmacion\":\"ELIMINAR\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.codigo").value("BASE_NO_ACTIVA"));
    }
}
