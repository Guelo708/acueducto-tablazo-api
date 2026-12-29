package com.cesde.aguas_paraiso.model.enums;

/** El orden importa: un mensaje solo avanza hacia adelante. */
public enum EstadoEnvioWhatsapp {
    /** Se intentó enviar, pero Meta no confirmó si lo recibió. */
    SIN_CONFIRMAR,
    ENVIADO,
    ENTREGADO,
    LEIDO,
    FALLIDO
}
