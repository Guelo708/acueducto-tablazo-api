package com.cesde.aguas_paraiso.service;

import com.cesde.aguas_paraiso.model.entity.Factura;
import com.cesde.aguas_paraiso.model.enums.EstadoFactura;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.ZoneId;

/**
 * Regla única de vencimiento: el servicio se cobra mes vencido.
 *
 * La factura de un mes se puede pagar desde que se genera y hasta el día 15
 * del mes siguiente. Se considera vencida desde el día 16.
 */
final class ReglaVencimiento {

    static final String ZONA = "America/Bogota";

    private static final int DIA_LIMITE_PAGO = 15;

    private ReglaVencimiento() {
    }

    static LocalDate hoy() {
        return LocalDate.now(ZoneId.of(ZONA));
    }

    static LocalDate fechaVencimiento(int mes, int anio) {
        return YearMonth.of(anio, mes).plusMonths(1).atDay(DIA_LIMITE_PAGO);
    }

    /**
     * Actualiza la fecha límite y el estado de la factura.
     *
     * Una factura con abono que supera la fecha límite es VENCIDA, no PARCIAL:
     * todavía debe parte de su valor.
     */
    static void aplicar(Factura factura, BigDecimal totalPagado, LocalDate hoy) {
        LocalDate vencimiento = fechaVencimiento(factura.getMes(), factura.getAnio());
        factura.setFechaVencimiento(vencimiento);

        if (totalPagado.compareTo(factura.getValorFactura()) >= 0) {
            factura.setEstado(EstadoFactura.PAGADA);
        } else if (hoy.isAfter(vencimiento)) {
            factura.setEstado(EstadoFactura.VENCIDA);
        } else if (totalPagado.compareTo(BigDecimal.ZERO) > 0) {
            factura.setEstado(EstadoFactura.PARCIAL);
        } else {
            factura.setEstado(EstadoFactura.PENDIENTE);
        }
    }
}
