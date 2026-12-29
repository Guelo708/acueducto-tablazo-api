package com.cesde.aguas_paraiso.controller;

import com.cesde.aguas_paraiso.service.CobroWhatsappService;
import io.swagger.v3.oas.annotations.Hidden;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.GeneralSecurityException;
import java.security.MessageDigest;
import java.util.HexFormat;

/** Recibe de Meta los estados de los mensajes. Es público, pero exige su firma. */
@Hidden
@RestController
@RequestMapping("/api/public/whatsapp/webhook")
public class WhatsappWebhookController {

    private final CobroWhatsappService cobroWhatsappService;
    private final JsonMapper jsonMapper = JsonMapper.builder().build();
    private final String appSecret;
    private final String verifyToken;

    public WhatsappWebhookController(
            CobroWhatsappService cobroWhatsappService,
            @Value("${app.whatsapp.app-secret:}") String appSecret,
            @Value("${app.whatsapp.verify-token:}") String verifyToken
    ) {
        this.cobroWhatsappService = cobroWhatsappService;
        this.appSecret = appSecret;
        this.verifyToken = verifyToken;
    }

    @GetMapping
    public ResponseEntity<String> verificar(
            @RequestParam(name = "hub.mode", defaultValue = "") String modo,
            @RequestParam(name = "hub.verify_token", defaultValue = "") String token,
            @RequestParam(name = "hub.challenge", defaultValue = "") String reto
    ) {
        if (verifyToken.isBlank() || !"subscribe".equals(modo) || !sonIguales(verifyToken, token)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN).build();
        }
        return ResponseEntity.ok().contentType(MediaType.TEXT_PLAIN).body(reto);
    }

    @PostMapping
    public ResponseEntity<Void> recibir(
            @RequestBody byte[] cuerpo,
            @RequestHeader(name = "X-Hub-Signature-256", defaultValue = "") String firma
    ) {
        if (appSecret.isBlank() || !sonIguales("sha256=" + firmar(cuerpo), firma)) {
            return ResponseEntity.status(HttpStatus.UNAUTHORIZED).build();
        }
        JsonNode raiz;
        try {
            raiz = jsonMapper.readTree(cuerpo);
        } catch (JacksonException ex) {
            return ResponseEntity.badRequest().build();
        }
        for (JsonNode entrada : raiz.path("entry")) {
            for (JsonNode cambio : entrada.path("changes")) {
                for (JsonNode estado : cambio.path("value").path("statuses")) {
                    procesar(estado);
                }
            }
        }
        return ResponseEntity.ok().build();
    }

    private void procesar(JsonNode estado) {
        String envioId = estado.path("biz_opaque_callback_data").asString("");
        if (!envioId.matches("\\d{1,18}")) return;
        JsonNode codigo = estado.path("errors").path(0).path("code");
        cobroWhatsappService.registrarEstado(
                Long.valueOf(envioId),
                estado.path("status").asString(""),
                codigo.isNumber() ? codigo.asInt() : null);
    }

    private String firmar(byte[] cuerpo) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(appSecret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(cuerpo));
        } catch (GeneralSecurityException ex) {
            throw new IllegalStateException("No se pudo comprobar la firma de WhatsApp", ex);
        }
    }

    private static boolean sonIguales(String esperado, String recibido) {
        return MessageDigest.isEqual(
                esperado.getBytes(StandardCharsets.UTF_8), recibido.getBytes(StandardCharsets.UTF_8));
    }
}
