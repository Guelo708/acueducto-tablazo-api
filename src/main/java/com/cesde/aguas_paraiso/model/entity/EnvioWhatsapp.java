package com.cesde.aguas_paraiso.model.entity;

import com.cesde.aguas_paraiso.model.base.BaseEntity;
import com.cesde.aguas_paraiso.model.enums.EstadoEnvioWhatsapp;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Index;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.math.BigDecimal;

/** Cobro enviado por WhatsApp. Guarda lo que se cobró en ese momento. */
@Entity
@Table(
        name = "envios_whatsapp",
        indexes = @Index(name = "idx_envio_whatsapp_cedula", columnList = "cedula")
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class EnvioWhatsapp extends BaseEntity {

    @Column(nullable = false, length = 15)
    private String cedula;

    @Column(nullable = false, length = 15)
    private String telefono;

    @Column(nullable = false, precision = 12, scale = 2)
    private BigDecimal saldo;

    @Column(nullable = false)
    private Integer cantidadFacturas;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private EstadoEnvioWhatsapp estado;

    @Column(name = "meta_message_id", length = 200)
    private String metaMessageId;

    @Column(length = 300)
    private String detalle;
}
