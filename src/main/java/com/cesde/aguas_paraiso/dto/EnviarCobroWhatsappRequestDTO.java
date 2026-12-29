package com.cesde.aguas_paraiso.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** El modo confirmado evita enviar de verdad si la pantalla mostraba modo de prueba. */
public record EnviarCobroWhatsappRequestDTO(
        @NotBlank(message = "La cédula es obligatoria") String cedula,
        @NotNull(message = "El modo es obligatorio") String modo
) {
}
