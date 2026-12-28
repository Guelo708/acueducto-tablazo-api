package com.cesde.aguas_paraiso.service;

import com.cesde.aguas_paraiso.model.entity.Factura;
import com.cesde.aguas_paraiso.model.enums.EstadoFactura;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ReglaVencimientoTest {

    private EstadoFactura estado(int mes, int anio, String pagado, LocalDate hoy) {
        Factura factura = Factura.builder()
                .mes(mes).anio(anio).valorFactura(new BigDecimal("8000")).build();
        ReglaVencimiento.aplicar(factura, new BigDecimal(pagado), hoy);
        return factura.getEstado();
    }

    @Test
    void vence_elDia15DelMesSiguiente() {
        assertEquals(LocalDate.of(2026, 8, 15), ReglaVencimiento.fechaVencimiento(7, 2026));
        assertEquals(LocalDate.of(2027, 1, 15), ReglaVencimiento.fechaVencimiento(12, 2026));
    }

    @Test
    void sinPagos_soloEstaVencidaDesdeElDia16DelMesSiguiente() {
        assertEquals(EstadoFactura.PENDIENTE, estado(12, 2026, "0", LocalDate.of(2026, 12, 1)));
        assertEquals(EstadoFactura.PENDIENTE, estado(12, 2026, "0", LocalDate.of(2026, 12, 31)));
        assertEquals(EstadoFactura.PENDIENTE, estado(12, 2026, "0", LocalDate.of(2027, 1, 15)));
        assertEquals(EstadoFactura.VENCIDA, estado(12, 2026, "0", LocalDate.of(2027, 1, 16)));
    }

    @Test
    void conAbono_esParcialHastaLaFechaLimiteYLuegoVencida() {
        assertEquals(EstadoFactura.PARCIAL, estado(12, 2026, "4000", LocalDate.of(2027, 1, 15)));
        assertEquals(EstadoFactura.VENCIDA, estado(12, 2026, "4000", LocalDate.of(2027, 1, 16)));
    }

    @Test
    void pagadaPorAdelantadoODespues_quedaPagada() {
        assertEquals(EstadoFactura.PAGADA, estado(12, 2026, "8000", LocalDate.of(2026, 11, 20)));
        assertEquals(EstadoFactura.PAGADA, estado(12, 2026, "8000", LocalDate.of(2027, 3, 1)));
    }
}
