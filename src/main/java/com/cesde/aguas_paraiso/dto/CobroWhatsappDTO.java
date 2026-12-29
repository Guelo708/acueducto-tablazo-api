package com.cesde.aguas_paraiso.dto;

import java.math.BigDecimal;
import java.time.LocalDateTime;

/** Cobro listo para revisar. Si motivoNoEnviable tiene texto, no se puede enviar. */
public record CobroWhatsappDTO(
        String cedula,
        String nombre,
        String telefono,
        int cantidadFacturas,
        BigDecimal saldo,
        BigDecimal saldoVencido,
        String mensaje,
        String motivoNoEnviable,
        String ultimoEstado,
        String ultimoDetalle,
        LocalDateTime ultimoEnvio
) {
}
