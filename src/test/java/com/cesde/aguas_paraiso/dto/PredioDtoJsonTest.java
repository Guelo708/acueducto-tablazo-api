package com.cesde.aguas_paraiso.dto;

import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDate;
import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PredioDtoJsonTest {

    private final JsonMapper jsonMapper = JsonMapper.builder().build();

    @Test
    void deserializarPredioRequestSinFechaInicioFacturacion_mantieneRetrocompatibilidadConFrontend() {
        String jsonFrontendActual = """
                {
                  "codigoPredio": "AP-0001",
                  "propietarioId": 2,
                  "sectorId": 1,
                  "tipoPredioId": 1,
                  "nombrePredio": "Casa principal",
                  "vereda": "El Tablazo",
                  "corregimiento": "Santa Elena",
                  "municipio": "Rionegro",
                  "observaciones": "Entrada principal"
                }
                """;

        PredioRequestDTO dto = jsonMapper.readValue(jsonFrontendActual, PredioRequestDTO.class);

        assertEquals("AP-0001", dto.codigoPredio());
        assertEquals(2L, dto.propietarioId());
        assertNull(dto.fechaInicioFacturacion());
    }

    @Test
    void deserializarPredioRequestConFechaInicioFacturacion_laParseaCorrectamente() {
        String jsonConFecha = """
                {
                  "codigoPredio": "AP-0002",
                  "propietarioId": 2,
                  "sectorId": 1,
                  "tipoPredioId": 1,
                  "nombrePredio": "Finca",
                  "vereda": "El Tablazo",
                  "corregimiento": "Santa Elena",
                  "municipio": "Rionegro",
                  "observaciones": null,
                  "fechaInicioFacturacion": "2026-08-19"
                }
                """;

        PredioRequestDTO dto = jsonMapper.readValue(jsonConFecha, PredioRequestDTO.class);

        assertEquals(LocalDate.of(2026, 8, 19), dto.fechaInicioFacturacion());
    }

    @Test
    void serializarPredioResponse_conservaCamposExistentesYExponeFechaInicioFacturacion() {
        PredioResponseDTO response = new PredioResponseDTO(
                1L,
                "AP-0001",
                new UsuarioResumenDTO(2L, "1037654321", "Ana Gómez"),
                new SectorResponseDTO(1L, "Centro", "Sector centro"),
                new TipoPredioResponseDTO(1L, "Residencial", "Vivienda"),
                "Casa principal",
                "El Tablazo",
                "Santa Elena",
                "Rionegro",
                "Obs",
                LocalDateTime.of(2026, 12, 27, 10, 0),
                LocalDateTime.of(2026, 12, 27, 10, 0),
                LocalDate.of(2026, 12, 1)
        );

        String json = jsonMapper.writeValueAsString(response);
        JsonNode tree = jsonMapper.readTree(json);

        assertTrue(tree.has("codigoPredio"));
        assertTrue(tree.has("propietario"));
        assertTrue(tree.has("fechaCreacion"));
        assertEquals("2026-12-01", tree.get("fechaInicioFacturacion").asString());
    }
}
