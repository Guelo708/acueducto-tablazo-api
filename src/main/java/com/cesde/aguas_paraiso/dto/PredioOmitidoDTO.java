package com.cesde.aguas_paraiso.dto;

import io.swagger.v3.oas.annotations.media.Schema;

@Schema(description = "Predio que no se pudo facturar en la generación mensual")
public record PredioOmitidoDTO(

        @Schema(description = "Identificador del predio", example = "1")
        Long predioId,

        @Schema(description = "Código único del predio", example = "AP-0001")
        String codigoPredio,

        @Schema(
                description = "Motivo por el que no se generó la factura",
                example = "No existe una tarifa vigente para el tipo de predio en el periodo indicado"
        )
        String motivo

) {
}
