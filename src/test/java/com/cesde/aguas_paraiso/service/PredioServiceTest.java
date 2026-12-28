package com.cesde.aguas_paraiso.service;

import com.cesde.aguas_paraiso.dto.PredioRequestDTO;
import com.cesde.aguas_paraiso.dto.PredioResponseDTO;
import com.cesde.aguas_paraiso.model.entity.Predio;
import com.cesde.aguas_paraiso.model.entity.Sector;
import com.cesde.aguas_paraiso.model.entity.Tarifa;
import com.cesde.aguas_paraiso.model.entity.TipoPredio;
import com.cesde.aguas_paraiso.model.entity.Usuario;
import com.cesde.aguas_paraiso.repository.PredioRepository;
import com.cesde.aguas_paraiso.repository.SectorRepository;
import com.cesde.aguas_paraiso.repository.TarifaRepository;
import com.cesde.aguas_paraiso.repository.TipoPredioRepository;
import com.cesde.aguas_paraiso.repository.UsuarioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class PredioServiceTest {

    @Mock
    private PredioRepository predioRepository;

    @Mock
    private UsuarioRepository usuarioRepository;

    @Mock
    private SectorRepository sectorRepository;

    @Mock
    private TipoPredioRepository tipoPredioRepository;

    @Mock
    private TarifaRepository tarifaRepository;

    @InjectMocks
    private PredioService predioService;

    private Usuario propietario;
    private Sector sector;
    private TipoPredio tipoPredio;

    @BeforeEach
    void setUp() {
        propietario = Usuario.builder()
                .cedula("1037654321")
                .primerNombre("Ana")
                .primerApellido("Gómez")
                .build();
        propietario.setId(2L);

        sector = Sector.builder()
                .nombre("Centro")
                .descripcion("Sector centro")
                .build();
        sector.setId(1L);

        tipoPredio = TipoPredio.builder()
                .nombre("Residencial")
                .descripcion("Vivienda")
                .build();
        tipoPredio.setId(1L);
    }

    private void stubRelacionesBasicas() {
        when(usuarioRepository.findById(2L)).thenReturn(Optional.of(propietario));
        when(sectorRepository.findById(1L)).thenReturn(Optional.of(sector));
        when(tipoPredioRepository.findById(1L)).thenReturn(Optional.of(tipoPredio));
    }

    private void stubTarifaVigente(Long tipoPredioId, boolean existe) {
        when(tarifaRepository.buscarTarifasVigentes(eq(tipoPredioId), any(LocalDate.class)))
                .thenReturn(existe ? List.of(new Tarifa()) : List.of());
    }

    private PredioRequestDTO crearDto(String codigo, Long tipoPredioId) {
        return new PredioRequestDTO(
                codigo, 2L, 1L, tipoPredioId, "Finca", "El Tablazo", null, "Rionegro", null
        );
    }

    @Test
    void registrar_tipoSinTarifaVigente_rechazaYNoGuarda() {
        stubRelacionesBasicas();
        stubTarifaVigente(1L, false);

        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class,
                () -> predioService.registrar(crearDto("AP-0010", 1L))
        );

        assertTrue(ex.getMessage().contains("Residencial"));
        verify(predioRepository, never()).save(any());
    }

    @Test
    void actualizar_cambioATipoSinTarifa_rechazaPeroSinCambioDeTipoPermite() {
        TipoPredio comercial = TipoPredio.builder().nombre("Comercial").build();
        comercial.setId(9L);
        Predio existente = Predio.builder().codigoPredio("AP-0011").tipoPredio(tipoPredio).build();
        existente.setId(14L);
        stubRelacionesBasicas();
        when(tipoPredioRepository.findById(9L)).thenReturn(Optional.of(comercial));
        when(predioRepository.findById(14L)).thenReturn(Optional.of(existente));
        when(predioRepository.save(any(Predio.class))).thenAnswer(invocation -> invocation.getArgument(0));

        predioService.actualizar(14L, crearDto("AP-0011", 1L));
        verifyNoInteractions(tarifaRepository);

        stubTarifaVigente(9L, false);
        assertThrows(
                IllegalArgumentException.class,
                () -> predioService.actualizar(14L, crearDto("AP-0011", 9L))
        );
        assertEquals(tipoPredio, existente.getTipoPredio());
    }

    @Test
    void registrar_sinFechaInicioFacturacion_asignaPrimerDiaDelMesActualColombia() {
        stubRelacionesBasicas();
        stubTarifaVigente(1L, true);
        when(predioRepository.existsByCodigoPredio("AP-0001")).thenReturn(false);
        when(predioRepository.save(any(Predio.class))).thenAnswer(invocation -> {
            Predio p = invocation.getArgument(0);
            p.setId(10L);
            return p;
        });

        PredioRequestDTO dtoLegacy = new PredioRequestDTO(
                "AP-0001",
                2L,
                1L,
                1L,
                "Casa principal",
                "El Tablazo",
                "Santa Elena",
                "Rionegro",
                null
        );

        PredioResponseDTO respuesta = predioService.registrar(dtoLegacy);
        LocalDate esperado = LocalDate.now(ZoneId.of("America/Bogota")).withDayOfMonth(1);

        ArgumentCaptor<Predio> captor = ArgumentCaptor.forClass(Predio.class);
        verify(predioRepository).save(captor.capture());

        assertEquals(esperado, captor.getValue().getFechaInicioFacturacion());
        assertEquals(esperado, respuesta.fechaInicioFacturacion());
    }

    @Test
    void registrar_conFechaInicioFacturacion_normalizaAlPrimerDiaDelMes() {
        stubRelacionesBasicas();
        stubTarifaVigente(1L, true);
        when(predioRepository.existsByCodigoPredio("AP-0002")).thenReturn(false);
        when(predioRepository.save(any(Predio.class))).thenAnswer(invocation -> {
            Predio p = invocation.getArgument(0);
            p.setId(11L);
            return p;
        });

        PredioRequestDTO dto = new PredioRequestDTO(
                "AP-0002",
                2L,
                1L,
                1L,
                "Finca",
                "El Tablazo",
                null,
                "Rionegro",
                null,
                LocalDate.of(2026, 8, 19)
        );

        PredioResponseDTO respuesta = predioService.registrar(dto);

        assertEquals(LocalDate.of(2026, 8, 1), respuesta.fechaInicioFacturacion());
    }

    @Test
    void actualizar_sinEnviarFechaInicioFacturacion_preservaValorExistente() {
        stubRelacionesBasicas();
        Predio existente = Predio.builder()
                .codigoPredio("AP-0003")
                .propietario(propietario)
                .sector(sector)
                .tipoPredio(tipoPredio)
                .fechaInicioFacturacion(LocalDate.of(2026, 5, 1))
                .build();
        existente.setId(12L);

        when(predioRepository.findById(12L)).thenReturn(Optional.of(existente));
        when(predioRepository.findByCodigoPredio("AP-0003")).thenReturn(Optional.of(existente));
        when(predioRepository.save(any(Predio.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PredioRequestDTO dtoDesdeFrontendActual = new PredioRequestDTO(
                "AP-0003",
                2L,
                1L,
                1L,
                "Casa renovada",
                "El Tablazo",
                null,
                "Rionegro",
                "Actualizada"
        );

        PredioResponseDTO respuesta = predioService.actualizar(12L, dtoDesdeFrontendActual);

        assertEquals(LocalDate.of(2026, 5, 1), respuesta.fechaInicioFacturacion());
    }

    @Test
    void actualizar_conFechaInicioFacturacion_actualizaNormalizandoDiaUno() {
        stubRelacionesBasicas();
        Predio existente = Predio.builder()
                .codigoPredio("AP-0004")
                .propietario(propietario)
                .sector(sector)
                .tipoPredio(tipoPredio)
                .fechaInicioFacturacion(LocalDate.of(2026, 5, 1))
                .build();
        existente.setId(13L);

        when(predioRepository.findById(13L)).thenReturn(Optional.of(existente));
        when(predioRepository.findByCodigoPredio("AP-0004")).thenReturn(Optional.of(existente));
        when(predioRepository.save(any(Predio.class))).thenAnswer(invocation -> invocation.getArgument(0));

        PredioRequestDTO dto = new PredioRequestDTO(
                "AP-0004",
                2L,
                1L,
                1L,
                "Finca",
                "El Tablazo",
                null,
                "Rionegro",
                null,
                LocalDate.of(2026, 6, 14)
        );

        PredioResponseDTO respuesta = predioService.actualizar(13L, dto);

        assertEquals(LocalDate.of(2026, 6, 1), respuesta.fechaInicioFacturacion());
    }
}
