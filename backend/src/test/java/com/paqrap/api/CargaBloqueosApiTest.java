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

@SpringBootTest(properties = "paqrap.upload-dir=")
@AutoConfigureMockMvc
class CargaBloqueosApiTest {
    @Autowired MockMvc mvc;

    @Test
    void cargaConsultaYQuitaUnMes() throws Exception {
        mvc.perform(post("/api/datos/bloqueos").param("periodo", "203107").param("nombre", "bloqueo.3107.txt")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("01d08h00m-01d10h00m:10,20,10,25\nmal\n02d09h00m-02d24h00m:11,21,15,21\n"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.registros").value(2))
                .andExpect(jsonPath("$.descartados").value(1))
                .andExpect(jsonPath("$.errores[0].numero").value(2))
                .andExpect(jsonPath("$.primerInicio").value("2031-07-01T08:00:00"))
                .andExpect(jsonPath("$.ultimoFin").value("2031-07-03T00:00:00"))
                .andExpect(jsonPath("$.persistente").value(false))
                .andExpect(jsonPath("$.destino").value("MEMORIA"))
                .andExpect(jsonPath("$.reemplazo").value(false));
        mvc.perform(get("/api/datos/bloqueos"))
                .andExpect(jsonPath("$[?(@.periodo == '203107')].registros").value(2));
        mvc.perform(delete("/api/datos/bloqueos/203107")).andExpect(status().isNoContent());
        mvc.perform(delete("/api/datos/bloqueos/203107")).andExpect(status().isNotFound());
    }

    @Test
    void reemplazaLaCargaAnteriorYLaUsanElPeriodoYElMapa() throws Exception {
        mvc.perform(post("/api/datos/ventas").param("periodo", "203108")
                        .contentType(MediaType.TEXT_PLAIN).content("01d08h00m:10,20,c1,5,36"))
                .andExpect(status().isCreated());
        mvc.perform(post("/api/datos/bloqueos").param("periodo", "203108")
                        .contentType(MediaType.TEXT_PLAIN)
                        .content("01d08h00m-01d10h00m:10,20,10,25\n01d09h00m-01d10h00m:5,5,9,5"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reemplazo").value(false));
        mvc.perform(post("/api/datos/bloqueos").param("periodo", "203108")
                        .contentType(MediaType.TEXT_PLAIN).content("01d08h00m-01d10h00m:10,20,10,25"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.reemplazo").value(true));
        mvc.perform(get("/api/datos/periodos/203108")).andExpect(jsonPath("$.bloqueos").value(1));
        mvc.perform(get("/api/datos/mapa/203108"))
                .andExpect(jsonPath("$.bloqueos.length()").value(1))
                .andExpect(jsonPath("$.bloqueos[0].nodos.length()").value(6));
        mvc.perform(delete("/api/datos/bloqueos/203108")).andExpect(status().isNoContent());
        mvc.perform(get("/api/datos/periodos/203108")).andExpect(jsonPath("$.bloqueos").value(0));
        mvc.perform(delete("/api/datos/ventas/203108")).andExpect(status().isNoContent());
    }

    @Test
    void rechazaPeriodoInvalidoYArchivoSinBloqueos() throws Exception {
        mvc.perform(post("/api/datos/bloqueos").param("periodo", "../x")
                        .contentType(MediaType.TEXT_PLAIN).content("01d08h00m-01d10h00m:10,20,10,25"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("PERIODO_INVALIDO"));
        mvc.perform(post("/api/datos/bloqueos").param("periodo", "203107")
                        .contentType(MediaType.TEXT_PLAIN).content("nada valido"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.codigo").value("ARCHIVO_INVALIDO"));
    }
}
