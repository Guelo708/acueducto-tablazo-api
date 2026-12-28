package com.cesde.aguas_paraiso.service;

import com.cesde.aguas_paraiso.dto.PagoConsolidadoRequestDTO;
import com.cesde.aguas_paraiso.dto.PagoRequestDTO;
import com.cesde.aguas_paraiso.model.embeddable.Ubicacion;
import com.cesde.aguas_paraiso.model.entity.Factura;
import com.cesde.aguas_paraiso.model.entity.Predio;
import com.cesde.aguas_paraiso.model.entity.Sector;
import com.cesde.aguas_paraiso.model.entity.Tarifa;
import com.cesde.aguas_paraiso.model.entity.TipoPredio;
import com.cesde.aguas_paraiso.model.entity.Usuario;
import com.cesde.aguas_paraiso.model.enums.EstadoFactura;
import com.cesde.aguas_paraiso.model.enums.MetodoPago;
import com.cesde.aguas_paraiso.repository.FacturaRepository;
import com.cesde.aguas_paraiso.repository.PagoRepository;
import com.cesde.aguas_paraiso.repository.PredioRepository;
import com.cesde.aguas_paraiso.repository.SectorRepository;
import com.cesde.aguas_paraiso.repository.TarifaRepository;
import com.cesde.aguas_paraiso.repository.TipoPredioRepository;
import com.cesde.aguas_paraiso.repository.UsuarioRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Usa transacciones reales sobre H2 en memoria. En cada caso, una operación
 * retiene la factura mientras la otra intenta entrar desde otro hilo.
 */
@DataJpaTest(properties = {
        "spring.datasource.url=jdbc:h2:mem:concurrencia;MODE=PostgreSQL;LOCK_TIMEOUT=10000;DB_CLOSE_DELAY=-1",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "app.recibo.secret=clave-solo-para-tests"
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({PagoService.class, FacturaService.class, ReciboFirmaService.class})
@Transactional(propagation = Propagation.NOT_SUPPORTED)
class PagoConcurrenciaTest {

    private static final String CEDULA = "1037654321";

    @Autowired private PagoService pagoService;
    @Autowired private FacturaService facturaService;
    @Autowired private PagoRepository pagoRepository;
    @Autowired private FacturaRepository facturaRepository;
    @Autowired private PredioRepository predioRepository;
    @Autowired private TarifaRepository tarifaRepository;
    @Autowired private TipoPredioRepository tipoPredioRepository;
    @Autowired private SectorRepository sectorRepository;
    @Autowired private UsuarioRepository usuarioRepository;
    @Autowired private PlatformTransactionManager transactionManager;

    private final ExecutorService hilo = Executors.newSingleThreadExecutor();
    private Long facturaId;

    @BeforeEach
    void crearFacturaDe15000() {
        Usuario usuario = usuarioRepository.save(Usuario.builder()
                .cedula(CEDULA).primerNombre("Ana").primerApellido("Gómez").build());
        Sector sector = sectorRepository.save(Sector.builder()
                .nombre("Centro").descripcion("Centro").build());
        TipoPredio tipo = tipoPredioRepository.save(TipoPredio.builder()
                .nombre("Residencial").descripcion("Vivienda").build());
        Tarifa tarifa = tarifaRepository.save(Tarifa.builder()
                .tipoPredio(tipo).valor(new BigDecimal("15000"))
                .fechaInicio(LocalDate.of(2026, 1, 1)).build());
        Predio predio = predioRepository.save(Predio.builder()
                .codigoPredio("AP-0001").propietario(usuario).sector(sector).tipoPredio(tipo)
                .ubicacion(Ubicacion.builder()
                        .nombrePredio("Casa").vereda("El Tablazo")
                        .corregimiento("El Hatillo").municipio("Barbosa").build())
                .fechaInicioFacturacion(LocalDate.of(2026, 1, 1)).build());
        facturaId = facturaRepository.save(Factura.builder()
                .predio(predio).tarifaAplicada(tarifa)
                .cedulaPropietario(CEDULA).nombrePropietario("Ana Gómez")
                .mes(1).anio(2026).valorFactura(new BigDecimal("15000"))
                .fechaGeneracion(LocalDate.of(2026, 1, 1))
                .fechaVencimiento(LocalDate.of(2026, 1, 15))
                .estado(EstadoFactura.PENDIENTE).build()).getId();
    }

    @AfterEach
    void limpiar() {
        hilo.shutdownNow();
        pagoRepository.deleteAll();
        facturaRepository.deleteAll();
        predioRepository.deleteAll();
        tarifaRepository.deleteAll();
        tipoPredioRepository.deleteAll();
        sectorRepository.deleteAll();
        usuarioRepository.deleteAll();
    }

    private PagoRequestDTO pago(String valor) {
        return new PagoRequestDTO(
                facturaId, new BigDecimal(valor), LocalDate.of(2026, 2, 1), MetodoPago.EFECTIVO, null);
    }

    /**
     * Registra un pago y, antes de confirmarlo, lanza la otra operación:
     * debe quedarse esperando hasta que el pago se confirme.
     */
    private Future<?> pagarMientrasOtraOperacionEspera(String valor, Runnable otra) {
        return new TransactionTemplate(transactionManager).execute(estado -> {
            pagoService.registrar(pago(valor));
            pagoRepository.flush();
            Future<?> futura = hilo.submit(otra);
            assertThrows(TimeoutException.class, () -> futura.get(700, TimeUnit.MILLISECONDS));
            return futura;
        });
    }

    private void assertRechazada(Future<?> futura) {
        ExecutionException ex = assertThrows(
                ExecutionException.class, () -> futura.get(10, TimeUnit.SECONDS));
        assertInstanceOf(IllegalArgumentException.class, ex.getCause());
    }

    private void assertFactura(String pagado, EstadoFactura estado) {
        assertEquals(0, new BigDecimal(pagado).compareTo(pagoRepository.sumarPagosPorFactura(facturaId)));
        assertEquals(estado, facturaRepository.findById(facturaId).orElseThrow().getEstado());
    }

    /** Factura del mes actual generada con la regla anterior: vencía el mismo mes. */
    private void dejarComoFacturaAntiguaDelMesActual() {
        YearMonth mesActual = YearMonth.now(ZoneId.of("America/Bogota"));
        Factura factura = facturaRepository.findById(facturaId).orElseThrow();
        factura.setMes(mesActual.getMonthValue());
        factura.setAnio(mesActual.getYear());
        factura.setFechaVencimiento(mesActual.atDay(15));
        factura.setEstado(EstadoFactura.VENCIDA);
        facturaRepository.save(factura);
    }

    @Test
    void actualizarVencidas_corrigeLasFacturasDelMesActual() {
        dejarComoFacturaAntiguaDelMesActual();

        assertEquals(1, facturaService.actualizarFacturasVencidas());

        Factura corregida = facturaRepository.findById(facturaId).orElseThrow();
        assertEquals(EstadoFactura.PENDIENTE, corregida.getEstado());
        assertEquals(
                YearMonth.now(ZoneId.of("America/Bogota")).plusMonths(1).atDay(15),
                corregida.getFechaVencimiento());
        assertEquals(0, facturaService.actualizarFacturasVencidas());
    }

    @Test
    void actualizarVencidas_conAbono_quedaParcialEnElPlazoYVencidaDespues() {
        pagoService.registrar(pago("5000"));
        facturaService.actualizarFacturasVencidas();
        assertFactura("5000", EstadoFactura.VENCIDA);

        dejarComoFacturaAntiguaDelMesActual();
        facturaService.actualizarFacturasVencidas();
        assertFactura("5000", EstadoFactura.PARCIAL);
    }

    @Test
    void eliminarFactura_conPagos_explicaElMotivoYLaConserva() {
        pagoService.registrar(pago("5000"));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> facturaService.eliminar(facturaId));

        assertTrue(ex.getMessage().contains("01/2026"));
        assertTrue(ex.getMessage().contains("1 pago registrado"));
        assertTrue(facturaRepository.existsById(facturaId));
    }

    @Test
    void eliminarFactura_sinPagos_laElimina() {
        facturaService.eliminar(facturaId);

        assertFalse(facturaRepository.existsById(facturaId));
    }

    @Test
    void eliminarFacturaDuranteUnPago_laConserva() {
        Future<?> eliminacion = pagarMientrasOtraOperacionEspera(
                "15000", () -> facturaService.eliminar(facturaId));

        assertRechazada(eliminacion);
        assertFactura("15000", EstadoFactura.PAGADA);
    }

    @Test
    void dosPagosIndividuales_noSuperanElSaldo() {
        Future<?> segundo = pagarMientrasOtraOperacionEspera(
                "10000", () -> pagoService.registrar(pago("10000")));

        assertRechazada(segundo);
        assertFactura("10000", EstadoFactura.VENCIDA);
    }

    @Test
    void pagoConsolidadoDuranteOtroPago_noSuperaElSaldo() {
        Future<?> consolidado = pagarMientrasOtraOperacionEspera(
                "10000", () -> pagoService.registrarConsolidado(new PagoConsolidadoRequestDTO(
                        CEDULA, null, new BigDecimal("15000"),
                        LocalDate.of(2026, 2, 1), MetodoPago.NEQUI, null)));

        assertRechazada(consolidado);
        assertFactura("10000", EstadoFactura.VENCIDA);
    }

    @Test
    void pagoConsolidadoPorPredioDuranteOtroPago_noSuperaElSaldo() {
        Future<?> consolidado = pagarMientrasOtraOperacionEspera(
                "15000", () -> pagoService.registrarConsolidado(new PagoConsolidadoRequestDTO(
                        CEDULA, "AP-0001", new BigDecimal("15000"),
                        LocalDate.of(2026, 2, 1), MetodoPago.NEQUI, null)));

        assertRechazada(consolidado);
        assertFactura("15000", EstadoFactura.PAGADA);
    }

    @Test
    void eliminarPagoDuranteOtroPago_dejaElEstadoCorrecto() throws Exception {
        Long abonoId = pagoService.registrar(pago("5000")).id();

        Future<?> eliminacion = pagarMientrasOtraOperacionEspera(
                "10000", () -> pagoService.eliminar(abonoId));

        eliminacion.get(10, TimeUnit.SECONDS);
        assertFactura("10000", EstadoFactura.VENCIDA);
    }

    @Test
    void actualizarVencidasDuranteUnPago_noPisaLaFacturaPagada() throws Exception {
        Future<?> vencidas = pagarMientrasOtraOperacionEspera(
                "15000", () -> facturaService.actualizarFacturasVencidas());

        vencidas.get(10, TimeUnit.SECONDS);
        assertFactura("15000", EstadoFactura.PAGADA);
    }
}
