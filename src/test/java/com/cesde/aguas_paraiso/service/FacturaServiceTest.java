package com.cesde.aguas_paraiso.service;

import com.cesde.aguas_paraiso.dto.FacturaRequestDTO;
import com.cesde.aguas_paraiso.dto.FacturaResponseDTO;
import com.cesde.aguas_paraiso.dto.GeneracionMensualResponseDTO;
import com.cesde.aguas_paraiso.model.entity.Factura;
import com.cesde.aguas_paraiso.model.entity.Predio;
import com.cesde.aguas_paraiso.model.entity.Tarifa;
import com.cesde.aguas_paraiso.model.entity.TipoPredio;
import com.cesde.aguas_paraiso.model.entity.Usuario;
import com.cesde.aguas_paraiso.repository.FacturaRepository;
import com.cesde.aguas_paraiso.repository.PagoRepository;
import com.cesde.aguas_paraiso.repository.PredioRepository;
import com.cesde.aguas_paraiso.repository.TarifaRepository;
import com.cesde.aguas_paraiso.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class FacturaServiceTest {

    @Mock
    private FacturaRepository facturaRepository;

    @Mock
    private PredioRepository predioRepository;

    @Mock
    private TarifaRepository tarifaRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private PagoRepository pagoRepository;

    @InjectMocks
    private FacturaService facturaService;

    private Usuario propietario;
    private TipoPredio tipoPredio;
    private Tarifa tarifa;

    @BeforeEach
    void setUp() {
        propietario = Usuario.builder()
                .cedula("1037654321")
                .primerNombre("Ana")
                .primerApellido("Gómez")
                .build();
        propietario.setId(2L);

        tipoPredio = TipoPredio.builder()
                .nombre("Residencial")
                .descripcion("Vivienda")
                .build();
        tipoPredio.setId(1L);

        tarifa = Tarifa.builder()
                .tipoPredio(tipoPredio)
                .valor(new BigDecimal("15000.00"))
                .fechaInicio(LocalDate.of(2026, 1, 1))
                .build();
        tarifa.setId(5L);
    }

    private Predio crearPredio(Long id, String codigo, LocalDate fechaInicioFacturacion, LocalDateTime fechaCreacion) {
        Predio predio = Predio.builder()
                .codigoPredio(codigo)
                .propietario(propietario)
                .tipoPredio(tipoPredio)
                .fechaInicioFacturacion(fechaInicioFacturacion)
                .build();
        predio.setId(id);
        predio.setFechaCreacion(fechaCreacion);
        return predio;
    }

    private void stubGeneracionExitosa(Predio predio, LocalDate fechaGeneracion) {
        when(facturaRepository.existsByPredioIdAndMesAndAnio(
                predio.getId(),
                fechaGeneracion.getMonthValue(),
                fechaGeneracion.getYear()
        )).thenReturn(false);
        when(predioRepository.findById(predio.getId())).thenReturn(Optional.of(predio));
        when(usuarioRepository.findById(propietario.getId())).thenReturn(Optional.of(propietario));
        when(tarifaRepository.buscarTarifasVigentes(tipoPredio.getId(), fechaGeneracion))
                .thenReturn(List.of(tarifa));
        when(facturaRepository.save(any(Factura.class))).thenAnswer(invocation -> {
            Factura f = invocation.getArgument(0);
            f.setId(100L);
            return f;
        });
    }

    @Test
    void generarFactura_mesAnteriorAlInicio_lanzaExcepcionYNoGuarda() {
        Predio predio = crearPredio(1L, "AP-0001", LocalDate.of(2026, 12, 1), null);
        when(facturaRepository.existsByPredioIdAndMesAndAnio(1L, 11, 2026)).thenReturn(false);
        when(predioRepository.findById(1L)).thenReturn(Optional.of(predio));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> facturaService.generarFactura(new FacturaRequestDTO(1L, 11, 2026))
        );

        assertTrue(ex.getMessage().contains("11/2026"));
        assertTrue(ex.getMessage().contains("12/2026"));
        verify(facturaRepository, never()).save(any());
    }

    @Test
    void generarFactura_mismoMesDeInicio_generaCorrectamente() {
        Predio predio = crearPredio(1L, "AP-0001", LocalDate.of(2026, 12, 1), null);
        stubGeneracionExitosa(predio, LocalDate.of(2026, 12, 1));

        FacturaResponseDTO respuesta = facturaService.generarFactura(
                new FacturaRequestDTO(1L, 12, 2026)
        );

        assertEquals(12, respuesta.mes());
        assertEquals(LocalDate.of(2027, 1, 15), respuesta.fechaVencimiento());
        assertEquals(2026, respuesta.anio());
        assertEquals(new BigDecimal("15000.00"), respuesta.valorFactura());
    }

    @Test
    void generarFactura_mesPosteriorAlInicio_generaCorrectamente() {
        Predio predio = crearPredio(1L, "AP-0001", LocalDate.of(2026, 12, 1), null);
        stubGeneracionExitosa(predio, LocalDate.of(2027, 1, 1));

        FacturaResponseDTO respuesta = facturaService.generarFactura(
                new FacturaRequestDTO(1L, 1, 2027)
        );

        assertEquals(1, respuesta.mes());
        assertEquals(2027, respuesta.anio());
    }

    @Test
    void generarFactura_predioAntiguoSinFechaInicio_usaFechaCreacionComoRespaldo() {
        Predio predioAntiguo = crearPredio(
                1L,
                "AP-0009",
                null,
                LocalDateTime.of(2026, 10, 18, 9, 30)
        );
        when(facturaRepository.existsByPredioIdAndMesAndAnio(1L, 9, 2026)).thenReturn(false);
        when(predioRepository.findById(1L)).thenReturn(Optional.of(predioAntiguo));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> facturaService.generarFactura(new FacturaRequestDTO(1L, 9, 2026))
        );

        assertTrue(ex.getMessage().contains("09/2026"));
        assertTrue(ex.getMessage().contains("10/2026"));

        stubGeneracionExitosa(predioAntiguo, LocalDate.of(2026, 10, 1));
        FacturaResponseDTO facturaOctubre = facturaService.generarFactura(
                new FacturaRequestDTO(1L, 10, 2026)
        );
        assertEquals(10, facturaOctubre.mes());
        assertEquals(2026, facturaOctubre.anio());
    }

    @Test
    void generarFacturasMensuales_omitePrediosConInicioPosteriorSinAbortarLote() {
        Predio predioAntiguo = crearPredio(1L, "AP-0001", LocalDate.of(2026, 8, 1), null);
        Predio predioNuevo = crearPredio(2L, "AP-0002", LocalDate.of(2026, 12, 1), null);

        when(predioRepository.findAll()).thenReturn(List.of(predioAntiguo, predioNuevo));
        stubGeneracionExitosa(predioAntiguo, LocalDate.of(2026, 10, 1));

        GeneracionMensualResponseDTO resultado = facturaService.generarFacturasMensuales(10, 2026);

        assertEquals(1, resultado.generadas().size());
        assertEquals("AP-0001", resultado.generadas().get(0).codigoPredio());
        assertTrue(resultado.omitidos().isEmpty());
        verify(facturaRepository, never()).existsByPredioIdAndMesAndAnio(2L, 10, 2026);
    }

    @Test
    void generarFacturasMensuales_predioSinTarifa_seInformaYNoDetieneALosDemas() {
        TipoPredio sinTarifa = TipoPredio.builder().nombre("Comercial").build();
        sinTarifa.setId(9L);
        Predio predioSinTarifa = crearPredio(1L, "AP-0001", LocalDate.of(2026, 1, 1), null);
        predioSinTarifa.setTipoPredio(sinTarifa);
        Predio predioNormal = crearPredio(2L, "AP-0002", LocalDate.of(2026, 1, 1), null);

        when(predioRepository.findAll()).thenReturn(List.of(predioSinTarifa, predioNormal));
        when(facturaRepository.existsByPredioIdAndMesAndAnio(1L, 10, 2026)).thenReturn(false);
        when(predioRepository.findById(1L)).thenReturn(Optional.of(predioSinTarifa));
        when(tarifaRepository.buscarTarifasVigentes(9L, LocalDate.of(2026, 10, 1))).thenReturn(List.of());
        stubGeneracionExitosa(predioNormal, LocalDate.of(2026, 10, 1));

        GeneracionMensualResponseDTO resultado = facturaService.generarFacturasMensuales(10, 2026);

        assertEquals(1, resultado.generadas().size());
        assertEquals("AP-0002", resultado.generadas().get(0).codigoPredio());
        assertEquals(1, resultado.omitidos().size());
        assertEquals("AP-0001", resultado.omitidos().get(0).codigoPredio());
        assertTrue(resultado.omitidos().get(0).motivo().contains("tarifa vigente"));
    }

    @Test
    void generarFactura_tarifasSuperpuestas_rechazaSinElegirUna() {
        Predio predio = crearPredio(1L, "AP-0001", LocalDate.of(2026, 1, 1), null);
        when(predioRepository.findById(1L)).thenReturn(Optional.of(predio));
        when(usuarioRepository.findById(propietario.getId())).thenReturn(Optional.of(propietario));
        when(tarifaRepository.buscarTarifasVigentes(1L, LocalDate.of(2026, 10, 1)))
                .thenReturn(List.of(tarifa, tarifa));

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> facturaService.generarFactura(new FacturaRequestDTO(1L, 10, 2026))
        );

        assertTrue(ex.getMessage().contains("más de una tarifa"));
        verify(facturaRepository, never()).save(any());
    }
}
