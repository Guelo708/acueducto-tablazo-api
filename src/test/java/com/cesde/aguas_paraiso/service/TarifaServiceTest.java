package com.cesde.aguas_paraiso.service;

import com.cesde.aguas_paraiso.dto.TarifaRequestDTO;
import com.cesde.aguas_paraiso.model.entity.Tarifa;
import com.cesde.aguas_paraiso.model.entity.TipoPredio;
import com.cesde.aguas_paraiso.repository.TarifaRepository;
import com.cesde.aguas_paraiso.repository.TipoPredioRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TarifaServiceTest {

    @Mock
    private TarifaRepository tarifaRepository;

    @Mock
    private TipoPredioRepository tipoPredioRepository;

    @InjectMocks
    private TarifaService tarifaService;

    private Tarifa primerSemestre;
    private Tarifa actual;

    @BeforeEach
    void setUp() {
        TipoPredio tipo = TipoPredio.builder().nombre("Residencial").build();
        tipo.setId(1L);
        primerSemestre = tarifa(5L, tipo, LocalDate.of(2026, 1, 1), LocalDate.of(2026, 6, 30));
        actual = tarifa(6L, tipo, LocalDate.of(2026, 7, 1), null);

        when(tarifaRepository.findById(5L)).thenReturn(Optional.of(primerSemestre));
        when(tipoPredioRepository.findById(1L)).thenReturn(Optional.of(tipo));
        when(tarifaRepository.findByTipoPredioIdOrderByFechaInicioDesc(1L))
                .thenReturn(List.of(actual, primerSemestre));
        lenient().when(tarifaRepository.save(any(Tarifa.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));
    }

    private Tarifa tarifa(Long id, TipoPredio tipo, LocalDate inicio, LocalDate fin) {
        Tarifa tarifa = Tarifa.builder()
                .tipoPredio(tipo).valor(new BigDecimal("8000"))
                .fechaInicio(inicio).fechaFin(fin).build();
        tarifa.setId(id);
        return tarifa;
    }

    private TarifaRequestDTO editar(LocalDate fin) {
        return new TarifaRequestDTO(1L, new BigDecimal("9000"), LocalDate.of(2026, 1, 1), fin);
    }

    private void assertCruceRechazado(LocalDate fin) {
        IllegalArgumentException ex = assertThrows(
                IllegalArgumentException.class, () -> tarifaService.actualizar(5L, editar(fin)));
        assertTrue(ex.getMessage().contains("2026-07-01"));
        assertEquals(LocalDate.of(2026, 6, 30), primerSemestre.getFechaFin());
        verify(tarifaRepository, never()).save(any());
    }

    @Test
    void actualizar_hastaElDiaAnteriorALaSiguiente_permite() {
        tarifaService.actualizar(5L, editar(LocalDate.of(2026, 6, 30)));

        assertEquals(new BigDecimal("9000"), primerSemestre.getValor());
        verify(tarifaRepository).save(primerSemestre);
    }

    @Test
    void actualizar_terminandoElDiaQueEmpiezaLaSiguiente_rechaza() {
        assertCruceRechazado(LocalDate.of(2026, 7, 1));
    }

    @Test
    void actualizar_quitandoLaFechaFinal_rechaza() {
        assertCruceRechazado(null);
    }
}
