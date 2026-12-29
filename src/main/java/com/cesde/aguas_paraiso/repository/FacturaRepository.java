package com.cesde.aguas_paraiso.repository;

import com.cesde.aguas_paraiso.model.entity.Factura;
import com.cesde.aguas_paraiso.model.enums.EstadoFactura;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;

public interface FacturaRepository
        extends JpaRepository<Factura, Long> {

    /**
     * Carga la factura bloqueando su fila hasta que termine la transacción.
     * Todo cambio de pagos o de estado debe pasar por aquí (o por otra consulta
     * con bloqueo) antes de calcular el saldo.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("SELECT f FROM Factura f WHERE f.id = :id")
    Optional<Factura> buscarPorIdParaActualizar(
            @Param("id") Long id
    );

    Optional<Factura> findByPredioIdAndMesAndAnio(
            Long predioId,
            Integer mes,
            Integer anio
    );

    boolean existsByPredioIdAndMesAndAnio(
            Long predioId,
            Integer mes,
            Integer anio
    );

    List<Factura> findByPredioIdOrderByAnioDescMesDesc(
            Long predioId
    );

    List<Factura>
    findByPredioPropietarioIdOrderByAnioDescMesDesc(
            Long usuarioId
    );

    List<Factura> findByCedulaPropietarioOrderByAnioDescMesDesc(
            String cedulaPropietario
    );

    List<Factura>
    findByCedulaPropietarioAndEstadoOrderByAnioDescMesDesc(
            String cedulaPropietario,
            EstadoFactura estado
    );

    List<Factura> findByPredioPropietarioIdAndEstado(
            Long usuarioId,
            EstadoFactura estado
    );

    long countByPredioPropietarioIdAndEstado(
            Long usuarioId,
            EstadoFactura estado
    );

    long countByCedulaPropietarioAndEstado(
            String cedulaPropietario,
            EstadoFactura estado
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Factura> findByEstadoNotOrderByAnioAscMesAscIdAsc(
            EstadoFactura estado
    );

    List<Factura>
findByCedulaPropietarioAndFechaGeneracionBetweenOrderByFechaGeneracionDesc(
        String cedulaPropietario,
        LocalDate fechaInicial,
        LocalDate fechaFinal
);

List<Factura>
findByCedulaPropietarioAndEstadoAndFechaGeneracionBetweenOrderByFechaGeneracionDesc(
        String cedulaPropietario,
        EstadoFactura estado,
        LocalDate fechaInicial,
        LocalDate fechaFinal
);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Factura> findByCedulaPropietarioAndEstadoNotOrderByAnioAscMesAscIdAsc(
            String cedulaPropietario,
            EstadoFactura estado
    );

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    List<Factura> findByCedulaPropietarioAndPredioCodigoPredioIgnoreCaseAndEstadoNotOrderByAnioAscMesAscIdAsc(
            String cedulaPropietario,
            String codigoPredio,
            EstadoFactura estado
    );

    interface FacturaPorCobrar {
        Long getId();

        String getCedula();

        BigDecimal getValor();

        EstadoFactura getEstado();
    }

    @Query("""
        SELECT f.id AS id, f.cedulaPropietario AS cedula, f.valorFactura AS valor, f.estado AS estado
        FROM Factura f
        WHERE f.estado <> :pagada
    """)
    List<FacturaPorCobrar> buscarPorCobrar(@Param("pagada") EstadoFactura pagada);

    @Query("""
        SELECT f.id AS id, f.cedulaPropietario AS cedula, f.valorFactura AS valor, f.estado AS estado
        FROM Factura f
        WHERE f.cedulaPropietario = :cedula AND f.estado <> :pagada
    """)
    List<FacturaPorCobrar> buscarPorCobrarDeCedula(
            @Param("cedula") String cedula,
            @Param("pagada") EstadoFactura pagada
    );
}
