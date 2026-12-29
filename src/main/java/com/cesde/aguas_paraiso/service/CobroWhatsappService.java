package com.cesde.aguas_paraiso.service;

import com.cesde.aguas_paraiso.dto.CobroWhatsappDTO;
import com.cesde.aguas_paraiso.dto.CobrosWhatsappDTO;
import com.cesde.aguas_paraiso.dto.ResultadoEnvioWhatsappDTO;
import com.cesde.aguas_paraiso.model.entity.EnvioWhatsapp;
import com.cesde.aguas_paraiso.model.entity.Usuario;
import com.cesde.aguas_paraiso.model.enums.EstadoEnvioWhatsapp;
import com.cesde.aguas_paraiso.model.enums.EstadoFactura;
import com.cesde.aguas_paraiso.repository.EnvioWhatsappRepository;
import com.cesde.aguas_paraiso.repository.FacturaRepository;
import com.cesde.aguas_paraiso.repository.FacturaRepository.FacturaPorCobrar;
import com.cesde.aguas_paraiso.repository.PagoRepository;
import com.cesde.aguas_paraiso.repository.UsuarioRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class CobroWhatsappService {

    public static final String MODO_PRUEBA = "PRUEBA";
    public static final String MODO_REAL = "REAL";
    public static final String MODO_INCOMPLETO = "INCOMPLETO";
    private static final String SIMULADO = "SIMULADO";

    /**
     * Debe ser idéntica a la plantilla aprobada en Meta, con las variables entre
     * dobles llaves. Aquí solo se usa para mostrar la vista previa.
     */
    static final String TEXTO_PLANTILLA = """
            Hola {{nombre}}, le saluda el Acueducto Vereda El Tablazo (NIT 811.022.038-6).

            Su cuenta tiene {{facturas}} por un saldo de {{saldo}}. De ese valor, {{vencido}} ya está vencido.

            Consulte el detalle y descargue sus facturas en {{enlace}} con su cédula y los últimos 4 dígitos de su celular.

            Canales oficiales de pago:
            Nequi: 310 530 1220
            Ahorros Bancolombia: 10172699002

            Si ya pagó, puede reportarlo desde esa misma página. Gracias por apoyar nuestro acueducto comunitario.""";

    private final FacturaRepository facturaRepository;
    private final PagoRepository pagoRepository;
    private final UsuarioRepository usuarioRepository;
    private final EnvioWhatsappRepository envioRepository;
    private final WhatsappClient whatsappClient;
    private final TransactionTemplate transaccion;
    private final int diasEntreCobros;

    public CobroWhatsappService(
            FacturaRepository facturaRepository,
            PagoRepository pagoRepository,
            UsuarioRepository usuarioRepository,
            EnvioWhatsappRepository envioRepository,
            WhatsappClient whatsappClient,
            PlatformTransactionManager transactionManager,
            @Value("${app.whatsapp.dias-entre-cobros:7}") int diasEntreCobros
    ) {
        this.facturaRepository = facturaRepository;
        this.pagoRepository = pagoRepository;
        this.usuarioRepository = usuarioRepository;
        this.envioRepository = envioRepository;
        this.whatsappClient = whatsappClient;
        this.transaccion = new TransactionTemplate(transactionManager);
        this.diasEntreCobros = diasEntreCobros;
    }

    private record Deuda(int cantidad, BigDecimal saldo, BigDecimal vencido) {
    }

    private record Preparado(Long envioId, String telefono, Map<String, String> variables) {
    }

    public String modo() {
        if (!whatsappClient.estaHabilitado()) return MODO_PRUEBA;
        return whatsappClient.configuracionFaltante().isEmpty() ? MODO_REAL : MODO_INCOMPLETO;
    }

    public CobrosWhatsappDTO listarCobros() {
        Map<String, Deuda> deudas = calcularDeudas(
                facturaRepository.buscarPorCobrar(EstadoFactura.PAGADA));
        Map<String, Usuario> usuarios = usuarioRepository.findAll().stream()
                .collect(Collectors.toMap(Usuario::getCedula, u -> u));
        Map<String, EnvioWhatsapp> ultimos = envioRepository.buscarUltimoPorCedula().stream()
                .collect(Collectors.toMap(EnvioWhatsapp::getCedula, e -> e));
        LocalDateTime limite = LocalDateTime.now().minusDays(diasEntreCobros);

        List<CobroWhatsappDTO> cobros = deudas.entrySet().stream()
                .map(d -> crearVistaPrevia(
                        d.getKey(), d.getValue(), usuarios.get(d.getKey()), ultimos.get(d.getKey()), limite))
                .sorted(Comparator.comparing(CobroWhatsappDTO::saldoVencido).reversed()
                        .thenComparing(CobroWhatsappDTO::nombre))
                .toList();

        String modo = modo();
        return new CobrosWhatsappDTO(
                modo,
                MODO_INCOMPLETO.equals(modo) ? whatsappClient.configuracionFaltante() : List.of(),
                diasEntreCobros,
                cobros);
    }

    /**
     * Envía el cobro de un suscriptor. La llamada a Meta queda fuera de la
     * transacción, y el envío se registra antes para no repetirlo si algo falla.
     */
    public ResultadoEnvioWhatsappDTO enviar(String cedula, String modoConfirmado) {
        String modo = modo();
        if (MODO_INCOMPLETO.equals(modo)) {
            throw new IllegalArgumentException("Falta configurar WhatsApp en el servidor: "
                    + String.join(", ", whatsappClient.configuracionFaltante()));
        }
        if (!modo.equals(modoConfirmado)) {
            throw new IllegalArgumentException(
                    "El modo de envío cambió. Cierra la ventana y vuelve a abrirla antes de enviar");
        }

        boolean real = MODO_REAL.equals(modo);
        Preparado preparado = transaccion.execute(estado -> preparar(cedula, real));
        if (!real) {
            return new ResultadoEnvioWhatsappDTO(
                    cedula, SIMULADO, "Modo de prueba: no se envió ningún mensaje", false);
        }

        WhatsappClient.Respuesta respuesta = whatsappClient.enviarPlantilla(
                preparado.telefono(), preparado.variables(), preparado.envioId());

        EstadoEnvioWhatsapp estadoFinal = transaccion.execute(estado -> {
            EnvioWhatsapp envio = envioRepository
                    .buscarPorIdParaActualizar(preparado.envioId()).orElseThrow();
            envio.setMetaMessageId(respuesta.messageId());
            switch (respuesta.tipo()) {
                case ACEPTADO -> avanzar(envio, EstadoEnvioWhatsapp.ENVIADO, null);
                case RECHAZADO -> avanzar(envio, EstadoEnvioWhatsapp.FALLIDO, respuesta.detalle());
                case INCIERTO -> avanzar(envio, EstadoEnvioWhatsapp.SIN_CONFIRMAR, respuesta.detalle());
            }
            return envio.getEstado();
        });

        return new ResultadoEnvioWhatsappDTO(
                cedula, estadoFinal.name(), respuesta.detalle(), respuesta.errorDeCuenta());
    }

    /** Aplica un estado informado por Meta. Pueden llegar repetidos o desordenados. */
    public void registrarEstado(Long envioId, String estadoMeta, Integer codigoError) {
        EstadoEnvioWhatsapp nuevo = switch (estadoMeta) {
            case "sent" -> EstadoEnvioWhatsapp.ENVIADO;
            case "delivered" -> EstadoEnvioWhatsapp.ENTREGADO;
            case "read" -> EstadoEnvioWhatsapp.LEIDO;
            case "failed" -> EstadoEnvioWhatsapp.FALLIDO;
            default -> null;
        };
        if (nuevo == null) return;

        transaccion.executeWithoutResult(estado -> envioRepository
                .buscarPorIdParaActualizar(envioId)
                .ifPresent(envio -> avanzar(envio, nuevo,
                        nuevo == EstadoEnvioWhatsapp.FALLIDO
                                ? WhatsappClient.describirError(codigoError)
                                : null)));
    }

    private Preparado preparar(String cedula, boolean real) {
        // El bloqueo evita que dos operadores cobren a la misma persona a la vez.
        Usuario usuario = usuarioRepository.buscarPorCedulaParaActualizar(cedula)
                .orElseThrow(() -> new IllegalArgumentException(
                        "No existe un suscriptor con la cédula indicada"));
        Deuda deuda = calcularDeudas(
                facturaRepository.buscarPorCobrarDeCedula(cedula, EstadoFactura.PAGADA)).get(cedula);
        if (deuda == null) {
            throw new IllegalArgumentException("El suscriptor ya no tiene saldo pendiente");
        }
        String telefono = normalizarCelular(usuario.getCelular());
        if (telefono == null) {
            throw new IllegalArgumentException("El suscriptor no tiene un celular válido");
        }
        if (!real) {
            return new Preparado(null, telefono, Map.of());
        }
        if (envioRepository.existsByCedulaAndEstadoNotAndFechaCreacionAfter(
                cedula, EstadoEnvioWhatsapp.FALLIDO, LocalDateTime.now().minusDays(diasEntreCobros))) {
            throw new IllegalArgumentException(
                    "Ya se le envió un cobro en los últimos " + diasEntreCobros + " días");
        }

        EnvioWhatsapp envio = envioRepository.save(EnvioWhatsapp.builder()
                .cedula(cedula)
                .telefono(telefono)
                .saldo(deuda.saldo())
                .cantidadFacturas(deuda.cantidad())
                .estado(EstadoEnvioWhatsapp.SIN_CONFIRMAR)
                .detalle("WhatsApp no confirmó si recibió el mensaje")
                .build());
        return new Preparado(envio.getId(), telefono, variables(nombreCompleto(usuario), deuda));
    }

    private static void avanzar(EnvioWhatsapp envio, EstadoEnvioWhatsapp nuevo, String detalle) {
        EstadoEnvioWhatsapp actual = envio.getEstado();
        boolean yaLlego = actual == EstadoEnvioWhatsapp.ENTREGADO || actual == EstadoEnvioWhatsapp.LEIDO;
        if (nuevo == EstadoEnvioWhatsapp.FALLIDO ? yaLlego : nuevo.ordinal() < actual.ordinal()) {
            return;
        }
        envio.setEstado(nuevo);
        envio.setDetalle(detalle);
    }

    private CobroWhatsappDTO crearVistaPrevia(
            String cedula, Deuda deuda, Usuario usuario, EnvioWhatsapp ultimo, LocalDateTime limite
    ) {
        String telefono = usuario == null ? null : normalizarCelular(usuario.getCelular());
        String nombre = usuario == null ? "Suscriptor no registrado" : nombreCompleto(usuario);
        String motivo = null;
        if (usuario == null) {
            motivo = "La cédula de sus facturas no está registrada como suscriptor";
        } else if (telefono == null) {
            motivo = "Sin celular válido";
        } else if (ultimo != null && ultimo.getEstado() != EstadoEnvioWhatsapp.FALLIDO
                && ultimo.getFechaCreacion().isAfter(limite)) {
            motivo = "Ya se le cobró hace menos de " + diasEntreCobros + " días";
        }
        return new CobroWhatsappDTO(
                cedula, nombre, telefono, deuda.cantidad(), deuda.saldo(), deuda.vencido(),
                renderizar(variables(nombre, deuda)), motivo,
                ultimo == null ? null : ultimo.getEstado().name(),
                ultimo == null ? null : ultimo.getDetalle(),
                ultimo == null ? null : ultimo.getFechaCreacion());
    }

    private Map<String, Deuda> calcularDeudas(Collection<FacturaPorCobrar> facturas) {
        if (facturas.isEmpty()) return Map.of();
        Map<Long, BigDecimal> pagado = new HashMap<>();
        pagoRepository.sumarPagosPorFacturas(facturas.stream().map(FacturaPorCobrar::getId).toList())
                .forEach(p -> pagado.put(p.getFacturaId(), p.getTotal()));

        Map<String, Deuda> deudas = new LinkedHashMap<>();
        for (FacturaPorCobrar factura : facturas) {
            BigDecimal saldo = factura.getValor()
                    .subtract(pagado.getOrDefault(factura.getId(), BigDecimal.ZERO));
            if (saldo.signum() <= 0) continue;
            BigDecimal vencido = factura.getEstado() == EstadoFactura.VENCIDA ? saldo : BigDecimal.ZERO;
            deudas.merge(factura.getCedula(), new Deuda(1, saldo, vencido), (a, b) -> new Deuda(
                    a.cantidad() + b.cantidad(), a.saldo().add(b.saldo()), a.vencido().add(b.vencido())));
        }
        return deudas;
    }

    private Map<String, String> variables(String nombre, Deuda deuda) {
        String portal = whatsappClient.getPortalUrl();
        Map<String, String> variables = new LinkedHashMap<>();
        variables.put("nombre", nombre);
        variables.put("facturas", deuda.cantidad() == 1
                ? "1 factura pendiente"
                : deuda.cantidad() + " facturas pendientes");
        variables.put("saldo", formatearPesos(deuda.saldo()));
        variables.put("vencido", formatearPesos(deuda.vencido()));
        variables.put("enlace", (portal.isEmpty() ? "(enlace del portal sin configurar)" : portal + "/consulta"));
        return variables;
    }

    private static String renderizar(Map<String, String> variables) {
        String texto = TEXTO_PLANTILLA;
        for (Map.Entry<String, String> variable : variables.entrySet()) {
            texto = texto.replace("{{" + variable.getKey() + "}}", variable.getValue());
        }
        return texto;
    }

    /** Devuelve 57 + 10 dígitos, o null si no es un celular colombiano. */
    static String normalizarCelular(String celular) {
        String digitos = celular == null ? "" : celular.replaceAll("\\D", "");
        if (digitos.length() == 12 && digitos.startsWith("57")) {
            digitos = digitos.substring(2);
        }
        return digitos.matches("3\\d{9}") ? "57" + digitos : null;
    }

    private static String formatearPesos(BigDecimal valor) {
        return "$" + String.format(Locale.US, "%,d",
                valor.setScale(0, RoundingMode.HALF_UP).toBigInteger()).replace(',', '.');
    }

    private static String nombreCompleto(Usuario u) {
        return Stream.of(u.getPrimerNombre(), u.getSegundoNombre(), u.getPrimerApellido(), u.getSegundoApellido())
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(p -> !p.isEmpty())
                .collect(Collectors.joining(" "))
                .replaceAll("\\s+", " ");
    }
}
