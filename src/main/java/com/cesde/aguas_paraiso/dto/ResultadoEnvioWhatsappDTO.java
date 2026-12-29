package com.cesde.aguas_paraiso.dto;

/** detenerLote indica un problema de la cuenta que haría fallar también a los demás. */
public record ResultadoEnvioWhatsappDTO(
        String cedula,
        String estado,
        String detalle,
        boolean detenerLote
) {
}
