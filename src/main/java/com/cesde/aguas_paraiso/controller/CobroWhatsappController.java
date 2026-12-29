package com.cesde.aguas_paraiso.controller;

import com.cesde.aguas_paraiso.dto.CobrosWhatsappDTO;
import com.cesde.aguas_paraiso.dto.EnviarCobroWhatsappRequestDTO;
import com.cesde.aguas_paraiso.dto.ResultadoEnvioWhatsappDTO;
import com.cesde.aguas_paraiso.service.CobroWhatsappService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/whatsapp/cobros")
@Tag(name = "8. Cobros por WhatsApp", description = "Envío de cobros mediante la API oficial de WhatsApp")
public class CobroWhatsappController {

    private final CobroWhatsappService cobroWhatsappService;

    public CobroWhatsappController(CobroWhatsappService cobroWhatsappService) {
        this.cobroWhatsappService = cobroWhatsappService;
    }

    @GetMapping
    @Operation(summary = "Listar suscriptores con saldo y la vista previa de su mensaje")
    public CobrosWhatsappDTO listar() {
        return cobroWhatsappService.listarCobros();
    }

    @PostMapping
    @Operation(summary = "Enviar el cobro de un suscriptor (simulado si WhatsApp no está habilitado)")
    public ResultadoEnvioWhatsappDTO enviar(@Valid @RequestBody EnviarCobroWhatsappRequestDTO request) {
        return cobroWhatsappService.enviar(request.cedula().trim(), request.modo());
    }
}
