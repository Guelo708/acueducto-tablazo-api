package com.cesde.aguas_paraiso.repository;

import com.cesde.aguas_paraiso.model.entity.Pago;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Collection;
import java.util.List;
import java.util.Optional;

public interface PagoRepository extends JpaRepository<Pago, Long> {

    /**
     * Obtiene solo el ID de la factura, sin cargarla, para poder bloquearla
     * antes de leer su estado.
     */
    @Query("SELECT p.factura.id FROM Pago p WHERE p.id = :pagoId")
    Optional<Long> buscarFacturaIdPorPagoId(
            @Param("pagoId") Long pagoId
    );

    long countByFacturaId(Long facturaId);

    interface TotalPagado {
        Long getFacturaId();

        BigDecimal getTotal();
    }

    /**
     * Suma los pagos de varias facturas en una sola consulta.
     * Las facturas sin pagos no aparecen en el resultado.
     */
    @Query("""
        SELECT p.factura.id AS facturaId, SUM(p.valorPagado) AS total
        FROM Pago p
        WHERE p.factura.id IN :facturaIds
        GROUP BY p.factura.id
    """)
    List<TotalPagado> sumarPagosPorFacturas(
            @Param("facturaIds") Collection<Long> facturaIds
    );

    List<Pago> findByFacturaIdOrderByFechaPagoDesc(
            Long facturaId
    );

    List<Pago>
    findByFacturaPredioPropietarioIdOrderByFechaPagoDesc(
            Long usuarioId
    );

    List<Pago>
    findByFacturaCedulaPropietarioOrderByFechaPagoDesc(
            String cedulaPropietario
    );

    List<Pago>
    findByFacturaCedulaPropietarioAndFechaPagoBetweenOrderByFechaPagoDesc(
            String cedulaPropietario,
            LocalDate fechaInicial,
            LocalDate fechaFinal
    );

    @Query("""
        SELECT COALESCE(SUM(p.valorPagado), 0)
        FROM Pago p
        WHERE p.factura.id = :facturaId
    """)
    BigDecimal sumarPagosPorFactura(
            @Param("facturaId") Long facturaId
    );

    @Query("""
        SELECT COALESCE(SUM(p.valorPagado), 0)
        FROM Pago p
        WHERE p.factura.predio.propietario.id = :usuarioId
    """)
    BigDecimal sumarPagosPorUsuario(
            @Param("usuarioId") Long usuarioId
    );

    @Query("""
        SELECT COALESCE(SUM(p.valorPagado), 0)
        FROM Pago p
        WHERE p.factura.cedulaPropietario = :cedula
    """)
    BigDecimal sumarPagosPorCedula(
            @Param("cedula") String cedula
    );
}
