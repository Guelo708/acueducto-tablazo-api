package com.cesde.aguas_paraiso.service;

import com.cesde.aguas_paraiso.controller.WhatsappWebhookController;
import com.cesde.aguas_paraiso.dto.CobroWhatsappDTO;
import com.cesde.aguas_paraiso.dto.ResultadoEnvioWhatsappDTO;
import com.cesde.aguas_paraiso.model.embeddable.Ubicacion;
import com.cesde.aguas_paraiso.model.entity.EnvioWhatsapp;
import com.cesde.aguas_paraiso.model.entity.Factura;
import com.cesde.aguas_paraiso.model.entity.Pago;
import com.cesde.aguas_paraiso.model.entity.Predio;
import com.cesde.aguas_paraiso.model.entity.Sector;
import com.cesde.aguas_paraiso.model.entity.Tarifa;
import com.cesde.aguas_paraiso.model.entity.TipoPredio;
import com.cesde.aguas_paraiso.model.entity.Usuario;
import com.cesde.aguas_paraiso.model.enums.EstadoEnvioWhatsapp;
import com.cesde.aguas_paraiso.model.enums.EstadoFactura;
import com.cesde.aguas_paraiso.model.enums.MetodoPago;
import com.cesde.aguas_paraiso.repository.EnvioWhatsappRepository;
import com.cesde.aguas_paraiso.repository.FacturaRepository;
import com.cesde.aguas_paraiso.repository.PagoRepository;
import com.cesde.aguas_paraiso.repository.PredioRepository;
import com.cesde.aguas_paraiso.repository.SectorRepository;
import com.cesde.aguas_paraiso.repository.TarifaRepository;
import com.cesde.aguas_paraiso.repository.TipoPredioRepository;
import com.cesde.aguas_paraiso.repository.UsuarioRepository;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.math.BigDecimal;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.HexFormat;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Envía contra un servidor local que imita a Meta: nunca sale un mensaje real. */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:whatsapp;MODE=PostgreSQL;LOCK_TIMEOUT=10000;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.whatsapp.habilitado=true",
        "app.whatsapp.token=token-de-prueba",
        "app.whatsapp.phone-number-id=555",
        "app.whatsapp.app-secret=secreto-de-prueba",
        "app.whatsapp.verify-token=verificacion-de-prueba",
        "app.whatsapp.dias-entre-cobros=7",
        "app.portal.url=https://ejemplo.test/"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({CobroWhatsappService.class, WhatsappClient.class, WhatsappWebhookController.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class CobroWhatsappTest {

    private static final String CEDULA = "1000";
    private static final String ACEPTADO = "{\"messages\":[{\"id\":\"wamid.1\"}]}";
    private static final List<String> recibidos = new CopyOnWriteArrayList<>();
    private static final HttpServer meta = iniciarMeta();
    private static volatile int estadoHttp;
    private static volatile String respuesta;

    @Autowired private CobroWhatsappService servicio;
    @Autowired private WhatsappClient cliente;
    @Autowired private WhatsappWebhookController webhook;
    @Autowired private EnvioWhatsappRepository envioRepository;
    @Autowired private FacturaRepository facturaRepository;
    @Autowired private PagoRepository pagoRepository;
    @Autowired private PredioRepository predioRepository;
    @Autowired private TarifaRepository tarifaRepository;
    @Autowired private TipoPredioRepository tipoPredioRepository;
    @Autowired private SectorRepository sectorRepository;
    @Autowired private UsuarioRepository usuarioRepository;

    private static HttpServer iniciarMeta() {
        try {
            HttpServer servidor = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            servidor.createContext("/555/messages", intercambio -> {
                recibidos.add(new String(intercambio.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
                byte[] cuerpo = respuesta.getBytes(StandardCharsets.UTF_8);
                intercambio.getResponseHeaders().add("Content-Type", "application/json");
                intercambio.sendResponseHeaders(estadoHttp, cuerpo.length);
                intercambio.getResponseBody().write(cuerpo);
                intercambio.close();
            });
            servidor.start();
            return servidor;
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }

    @DynamicPropertySource
    static void apuntarAlServidorLocal(DynamicPropertyRegistry registro) {
        registro.add("app.whatsapp.api-url", () -> "http://127.0.0.1:" + meta.getAddress().getPort());
    }

    @AfterAll
    static void detenerMeta() {
        meta.stop(0);
    }

    /** Debe 8.000 + 4.000 vencidos (la segunda tiene un abono de 4.000) y 8.000 a tiempo. */
    @BeforeEach
    void crearDeudor() {
        estadoHttp = 200;
        respuesta = ACEPTADO;
        recibidos.clear();
        ReflectionTestUtils.setField(cliente, "habilitado", true);

        Usuario usuario = usuarioRepository.save(Usuario.builder()
                .cedula(CEDULA).primerNombre("Ana").primerApellido("Gómez").celular("300 123 4567").build());
        Sector sector = sectorRepository.save(Sector.builder()
                .nombre("Centro").descripcion("Centro").build());
        TipoPredio tipo = tipoPredioRepository.save(TipoPredio.builder()
                .nombre("Residencial").descripcion("Vivienda").build());
        Tarifa tarifa = tarifaRepository.save(Tarifa.builder()
                .tipoPredio(tipo).valor(new BigDecimal("8000"))
                .fechaInicio(LocalDate.of(2026, 1, 1)).build());
        Predio predio = predioRepository.save(Predio.builder()
                .codigoPredio("AP-1").propietario(usuario).sector(sector).tipoPredio(tipo)
                .ubicacion(Ubicacion.builder()
                        .nombrePredio("Casa").vereda("El Tablazo")
                        .corregimiento("El Hatillo").municipio("Barbosa").build())
                .fechaInicioFacturacion(LocalDate.of(2026, 1, 1)).build());
        crearFactura(predio, tarifa, 1, EstadoFactura.PAGADA);
        crearFactura(predio, tarifa, 2, EstadoFactura.VENCIDA);
        Factura conAbono = crearFactura(predio, tarifa, 3, EstadoFactura.VENCIDA);
        crearFactura(predio, tarifa, 4, EstadoFactura.PENDIENTE);
        pagoRepository.save(Pago.builder()
                .factura(conAbono).valorPagado(new BigDecimal("4000"))
                .fechaPago(LocalDate.of(2026, 4, 1)).metodoPago(MetodoPago.EFECTIVO).build());
    }

    private Factura crearFactura(Predio predio, Tarifa tarifa, int mes, EstadoFactura estado) {
        return facturaRepository.save(Factura.builder()
                .predio(predio).tarifaAplicada(tarifa)
                .cedulaPropietario(CEDULA).nombrePropietario("Ana Gómez")
                .mes(mes).anio(2026).valorFactura(new BigDecimal("8000"))
                .fechaGeneracion(LocalDate.of(2026, mes, 1))
                .fechaVencimiento(LocalDate.of(2026, mes + 1, 15))
                .estado(estado).build());
    }

    @AfterEach
    void limpiar() {
        envioRepository.deleteAll();
        pagoRepository.deleteAll();
        facturaRepository.deleteAll();
        predioRepository.deleteAll();
        tarifaRepository.deleteAll();
        tipoPredioRepository.deleteAll();
        sectorRepository.deleteAll();
        usuarioRepository.deleteAll();
    }

    private ResultadoEnvioWhatsappDTO enviar() {
        return servicio.enviar(CEDULA, CobroWhatsappService.MODO_REAL);
    }

    private EnvioWhatsapp unicoEnvio() {
        List<EnvioWhatsapp> envios = envioRepository.findAll();
        assertEquals(1, envios.size());
        return envios.get(0);
    }

    private int recibirDeMeta(String cuerpo, String secreto) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secreto.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] bytes = cuerpo.getBytes(StandardCharsets.UTF_8);
        return webhook.recibir(bytes, "sha256=" + HexFormat.of().formatHex(mac.doFinal(bytes)))
                .getStatusCode().value();
    }

    private String estado(String estado, Long envioId) {
        return "{\"entry\":[{\"changes\":[{\"value\":{\"statuses\":[{\"status\":\"" + estado
                + "\",\"biz_opaque_callback_data\":\"" + envioId
                + "\",\"errors\":[{\"code\":131026}]}]}}]}]}";
    }

    @Test
    void vistaPrevia_descuentaAbonosYSeparaLoVencido() {
        CobroWhatsappDTO cobro = servicio.listarCobros().cobros().get(0);

        assertEquals(3, cobro.cantidadFacturas());
        assertEquals(0, new BigDecimal("20000").compareTo(cobro.saldo()));
        assertEquals(0, new BigDecimal("12000").compareTo(cobro.saldoVencido()));
        assertNull(cobro.motivoNoEnviable());
        assertTrue(cobro.mensaje().contains("3 facturas pendientes por un saldo de $20.000"));
        assertTrue(cobro.mensaje().contains("$12.000 ya está vencido"));
        assertTrue(cobro.mensaje().contains("https://ejemplo.test/consulta "));
        assertFalse(cobro.mensaje().contains("{{"));
    }

    @Test
    void envioReal_mandaLaPlantillaYNoPermiteRepetir() {
        assertEquals("ENVIADO", enviar().estado());

        JsonNode cuerpo = JsonMapper.builder().build().readTree(recibidos.get(0));
        assertEquals("573001234567", cuerpo.path("to").asString());
        assertEquals(unicoEnvio().getId().toString(), cuerpo.path("biz_opaque_callback_data").asString());
        JsonNode plantilla = cuerpo.path("template");
        assertEquals("cobro_acueducto", plantilla.path("name").asString());
        assertEquals("es_CO", plantilla.path("language").path("code").asString());
        JsonNode parametros = plantilla.path("components").path(0).path("parameters");
        assertEquals(5, parametros.size());
        assertEquals("saldo", parametros.path(2).path("parameter_name").asString());
        assertEquals("$20.000", parametros.path(2).path("text").asString());

        assertThrows(IllegalArgumentException.class, this::enviar);
        assertEquals(1, recibidos.size());
        assertTrue(servicio.listarCobros().cobros().get(0).motivoNoEnviable().contains("7 días"));
    }

    @Test
    void dosEnviosALaVez_soloMandanUno() throws Exception {
        ExecutorService hilos = Executors.newFixedThreadPool(2);
        try {
            Callable<ResultadoEnvioWhatsappDTO> tarea = this::enviar;
            int rechazados = 0;
            for (Future<ResultadoEnvioWhatsappDTO> futura : hilos.invokeAll(List.of(tarea, tarea))) {
                try {
                    futura.get();
                } catch (ExecutionException ex) {
                    rechazados++;
                }
            }
            assertEquals(1, rechazados);
            assertEquals(1, recibidos.size());
        } finally {
            hilos.shutdownNow();
        }
    }

    @Test
    void errorDeLaCuenta_detieneElLoteYPermiteReintentar() {
        estadoHttp = 401;
        respuesta = "{\"error\":{\"code\":190,\"message\":\"token\"}}";
        ResultadoEnvioWhatsappDTO resultado = enviar();
        assertEquals("FALLIDO", resultado.estado());
        assertTrue(resultado.detenerLote());

        estadoHttp = 200;
        respuesta = ACEPTADO;
        assertEquals("ENVIADO", enviar().estado());
    }

    @Test
    void sinRespuestaClara_noReintentaPorSiYaSeEnvio() {
        estadoHttp = 502;
        respuesta = "{}";
        assertEquals("SIN_CONFIRMAR", enviar().estado());
        assertThrows(IllegalArgumentException.class, this::enviar);
        assertEquals(1, recibidos.size());
    }

    @Test
    void modoPrueba_noMandaNiGuardaNada() {
        ReflectionTestUtils.setField(cliente, "habilitado", false);

        assertThrows(IllegalArgumentException.class, this::enviar);
        assertEquals("SIMULADO", servicio.enviar(CEDULA, CobroWhatsappService.MODO_PRUEBA).estado());
        assertTrue(recibidos.isEmpty());
        assertEquals(0, envioRepository.count());
    }

    @Test
    void webhook_exigeFirmaYSoloAvanza() throws Exception {
        enviar();
        Long id = unicoEnvio().getId();

        assertEquals(401, recibirDeMeta(estado("read", id), "otro-secreto"));
        assertEquals(EstadoEnvioWhatsapp.ENVIADO, unicoEnvio().getEstado());

        assertEquals(200, recibirDeMeta(estado("delivered", id), "secreto-de-prueba"));
        assertEquals(200, recibirDeMeta(estado("sent", id), "secreto-de-prueba"));
        assertEquals(EstadoEnvioWhatsapp.ENTREGADO, unicoEnvio().getEstado());
        assertEquals(200, recibirDeMeta(estado("read", id), "secreto-de-prueba"));
        assertEquals(EstadoEnvioWhatsapp.LEIDO, unicoEnvio().getEstado());
    }

    @Test
    void webhook_numeroSinWhatsapp_quedaFallidoConElMotivo() throws Exception {
        enviar();
        recibirDeMeta(estado("failed", unicoEnvio().getId()), "secreto-de-prueba");

        assertEquals(EstadoEnvioWhatsapp.FALLIDO, unicoEnvio().getEstado());
        assertTrue(unicoEnvio().getDetalle().contains("no tiene WhatsApp"));
    }

    @Test
    void webhook_verificacionInicial() {
        assertEquals("reto", webhook.verificar("subscribe", "verificacion-de-prueba", "reto").getBody());
        assertEquals(403, webhook.verificar("subscribe", "otra", "reto").getStatusCode().value());
    }

    @Test
    void normalizaSoloCelularesColombianos() {
        assertEquals("573001234567", CobroWhatsappService.normalizarCelular("+57 300-123-4567"));
        assertNull(CobroWhatsappService.normalizarCelular("6041234567"));
        assertNull(CobroWhatsappService.normalizarCelular(null));
    }
}
