package com.cesde.aguas_paraiso.service;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.http.HttpClient;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Envía plantillas aprobadas mediante la API oficial de WhatsApp (Cloud API de Meta). */
@Component
public class WhatsappClient {

    /** Errores de la cuenta, el token o la plantilla: afectan a todos los envíos. */
    private static final Set<Integer> ERRORES_DE_CUENTA = Set.of(
            0, 3, 4, 10, 190, 200, 368, 80007, 130429, 130497, 131005, 131031, 131042,
            131045, 131048, 131057, 132000, 132001, 132005, 132007, 132012, 132015, 132016, 133010);

    @Value("${app.whatsapp.habilitado:false}")
    private boolean habilitado;

    @Value("${app.whatsapp.token:}")
    private String token;

    @Value("${app.whatsapp.phone-number-id:}")
    private String phoneNumberId;

    @Value("${app.whatsapp.app-secret:}")
    private String appSecret;

    @Value("${app.whatsapp.verify-token:}")
    private String verifyToken;

    @Value("${app.portal.url:}")
    private String portalUrl;

    @Value("${app.whatsapp.plantilla:cobro_acueducto}")
    private String plantilla;

    @Value("${app.whatsapp.idioma:es_CO}")
    private String idioma;

    @Value("${app.whatsapp.api-url:https://graph.facebook.com/v27.0}")
    private String apiUrl;

    public record Respuesta(Tipo tipo, String messageId, String detalle, boolean errorDeCuenta) {
        public enum Tipo { ACEPTADO, RECHAZADO, INCIERTO }
    }

    public boolean estaHabilitado() {
        return habilitado;
    }

    public String getPortalUrl() {
        return portalUrl.isBlank() ? "" : portalUrl.trim().replaceAll("/+$", "");
    }

    public List<String> configuracionFaltante() {
        List<String> faltan = new ArrayList<>();
        if (token.isBlank()) faltan.add("WHATSAPP_TOKEN");
        if (phoneNumberId.isBlank()) faltan.add("WHATSAPP_PHONE_NUMBER_ID");
        if (appSecret.isBlank()) faltan.add("WHATSAPP_APP_SECRET");
        if (verifyToken.isBlank()) faltan.add("WHATSAPP_VERIFY_TOKEN");
        // Un enlace a localhost no le abriría al suscriptor.
        if (!getPortalUrl().startsWith("https://")) faltan.add("PORTAL_URL");
        return faltan;
    }

    public Respuesta enviarPlantilla(String telefono, Map<String, String> variables, Long envioId) {
        List<Map<String, String>> parametros = variables.entrySet().stream()
                .map(v -> Map.of(
                        "type", "text",
                        "parameter_name", v.getKey(),
                        "text", v.getValue()))
                .toList();

        Map<String, Object> cuerpo = new LinkedHashMap<>();
        cuerpo.put("messaging_product", "whatsapp");
        cuerpo.put("recipient_type", "individual");
        cuerpo.put("to", telefono);
        cuerpo.put("type", "template");
        // Meta lo devuelve en cada cambio de estado: identifica el envío sin depender de su ID.
        cuerpo.put("biz_opaque_callback_data", envioId.toString());
        cuerpo.put("template", Map.of(
                "name", plantilla,
                "language", Map.of("code", idioma),
                "components", List.of(Map.of("type", "body", "parameters", parametros))));

        try {
            Map<?, ?> respuesta = cliente().post()
                    .uri(apiUrl + "/" + phoneNumberId + "/messages")
                    .header("Authorization", "Bearer " + token.trim())
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(cuerpo)
                    .retrieve()
                    .body(Map.class);
            String id = extraerMessageId(respuesta);
            return id == null
                    ? incierto()
                    : new Respuesta(Respuesta.Tipo.ACEPTADO, id, null, false);
        } catch (RestClientResponseException ex) {
            Integer codigo = extraerCodigo(ex);
            if (ex.getStatusCode().is5xxServerError() && codigo == null) {
                return incierto();
            }
            boolean deCuenta = codigo == null || ERRORES_DE_CUENTA.contains(codigo);
            return new Respuesta(Respuesta.Tipo.RECHAZADO, null, describirError(codigo), deCuenta);
        } catch (RestClientException ex) {
            return incierto();
        }
    }

    public static String describirError(Integer codigo) {
        if (codigo == null) return "WhatsApp rechazó el mensaje";
        String motivo = switch (codigo) {
            case 131026 -> "El número no tiene WhatsApp o no puede recibir el mensaje";
            case 131049, 131050 -> "WhatsApp no entregó el mensaje a esta persona";
            case 131056 -> "Demasiados mensajes seguidos a este número";
            case 190 -> "La clave de acceso de WhatsApp venció o no es válida";
            case 131042 -> "Hay un problema con el medio de pago de la cuenta de Meta";
            case 130429, 131048, 80007 -> "Se alcanzó el límite de envíos de WhatsApp";
            case 132000, 132001, 132005, 132007, 132012, 132015, 132016 ->
                    "La plantilla de cobro no está aprobada o no coincide con la registrada en Meta";
            default -> "WhatsApp rechazó el mensaje";
        };
        return motivo + " (código " + codigo + ")";
    }

    private static Respuesta incierto() {
        return new Respuesta(Respuesta.Tipo.INCIERTO, null,
                "WhatsApp no confirmó si recibió el mensaje", true);
    }

    private static RestClient cliente() {
        JdkClientHttpRequestFactory fabrica = new JdkClientHttpRequestFactory(
                HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build());
        fabrica.setReadTimeout(Duration.ofSeconds(20));
        return RestClient.builder().requestFactory(fabrica).build();
    }

    private static String extraerMessageId(Map<?, ?> respuesta) {
        if (respuesta != null
                && respuesta.get("messages") instanceof List<?> mensajes
                && !mensajes.isEmpty()
                && mensajes.get(0) instanceof Map<?, ?> mensaje
                && mensaje.get("id") instanceof String id) {
            return id;
        }
        return null;
    }

    private static Integer extraerCodigo(RestClientResponseException ex) {
        try {
            Map<?, ?> cuerpo = ex.getResponseBodyAs(Map.class);
            if (cuerpo != null
                    && cuerpo.get("error") instanceof Map<?, ?> error
                    && error.get("code") instanceof Number codigo) {
                return codigo.intValue();
            }
        } catch (RuntimeException ignorada) {
            // La respuesta no era el JSON de error de Meta.
        }
        return null;
    }
}
