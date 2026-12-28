package com.cesde.aguas_paraiso.dto;

import io.swagger.v3.oas.annotations.media.Schema;

import java.util.List;

@Schema(description = "Resultado de la generación mensual de facturas")
public record GeneracionMensualResponseDTO(

        @Schema(description = "Facturas creadas en esta operación")
        List<FacturaResponseDTO> generadas,

        @Schema(description = "Predios que debían facturarse y no se pudo. No incluye los ya facturados ni los que aún no inician facturación")
        List<PredioOmitidoDTO> omitidos

) {
}
