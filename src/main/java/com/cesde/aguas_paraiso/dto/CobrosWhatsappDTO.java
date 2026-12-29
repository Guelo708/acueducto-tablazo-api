package com.cesde.aguas_paraiso.dto;

import java.util.List;

/** modo: PRUEBA (no envía nada), REAL o INCOMPLETO (activado, pero falta configuración). */
public record CobrosWhatsappDTO(
        String modo,
        List<String> configuracionFaltante,
        int diasEntreCobros,
        List<CobroWhatsappDTO> cobros
) {
}
