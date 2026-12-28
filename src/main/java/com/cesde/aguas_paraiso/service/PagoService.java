package com.cesde.aguas_paraiso.service;

import com.cesde.aguas_paraiso.dto.PagoConsolidadoRequestDTO;
import com.cesde.aguas_paraiso.dto.PagoConsolidadoResponseDTO;
import com.cesde.aguas_paraiso.dto.PagoRequestDTO;
import com.cesde.aguas_paraiso.dto.PagoResponseDTO;
import com.cesde.aguas_paraiso.model.entity.Factura;
import com.cesde.aguas_paraiso.model.entity.Pago;
import com.cesde.aguas_paraiso.model.entity.Predio;
import com.cesde.aguas_paraiso.model.enums.EstadoFactura;
import com.cesde.aguas_paraiso.repository.FacturaRepository;
import com.cesde.aguas_paraiso.repository.PagoRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * Servicio encargado de gestionar la lÃ³gica de negocio
 * relacionada con los pagos de Aguas ParaÃ­so.
 *
 * PagoRequestDTO recibe:
 *
 * - El ID de la factura.
 * - El valor pagado.
 * - La fecha del pago.
 * - El mÃ©todo de pago.
 * - Una observaciÃ³n opcional.
 *
 * PagoResponseDTO devuelve informaciÃ³n del pago y un resumen
 * de la factura relacionada, sin exponer directamente las
 * entidades JPA Pago y Factura.
 *
 * Este servicio tambiÃ©n recalcula automÃ¡ticamente el estado
 * de la factura cuando se registra o elimina un pago.
 */
@Service
@Transactional(readOnly = true)
public class PagoService {

    /**
     * Repositorio utilizado para consultar, registrar
     * y eliminar pagos.
     */
    private final PagoRepository pagoRepository;

    /**
     * Repositorio utilizado para consultar y actualizar
     * la factura asociada con cada pago.
     */
    private final FacturaRepository facturaRepository;
    private final ReciboFirmaService reciboFirmaService;

    /**
     * Constructor utilizado por Spring para inyectar
     * automÃ¡ticamente los repositorios requeridos.
     *
     * @param pagoRepository repositorio de pagos
     * @param facturaRepository repositorio de facturas
     */
    public PagoService(PagoRepository pagoRepository, FacturaRepository facturaRepository, ReciboFirmaService reciboFirmaService) {
        this.pagoRepository = pagoRepository;
        this.facturaRepository = facturaRepository;
        this.reciboFirmaService = reciboFirmaService;
    }

    /**
     * Consulta todos los pagos registrados.
     *
     * Cada entidad Pago se convierte en PagoResponseDTO
     * antes de salir de la capa de servicio.
     *
     * @return lista de pagos convertidos a DTO
     */
    public List<PagoResponseDTO> listarTodos() {
        return convertirListaADTO(
                pagoRepository.findAll()
        );
    }

    /**
     * Busca un pago mediante su identificador interno.
     *
     * @param id identificador del pago
     * @return Optional con el DTO o vacÃ­o si no existe
     */
    public Optional<PagoResponseDTO> buscarPorId(Long id) {
        return pagoRepository.findById(id)
                .map(this::convertirADTO);
    }

    /**
     * Consulta los pagos asociados a una factura,
     * ordenados desde el mÃ¡s reciente.
     *
     * @param facturaId identificador de la factura
     * @return lista de pagos convertidos a DTO
     */
    public List<PagoResponseDTO> buscarPorFactura(
            Long facturaId
    ) {
        validarExistenciaFactura(facturaId);

        return convertirListaADTO(
                pagoRepository
                        .findByFacturaIdOrderByFechaPagoDesc(
                                facturaId
                        )
        );
    }

    /**
     * Consulta los pagos asociados a las facturas
     * pertenecientes a los predios de un usuario.
     *
     * @param usuarioId identificador del usuario
     * @return lista de pagos convertidos a DTO
     */
    public List<PagoResponseDTO> buscarPorUsuario(
            Long usuarioId
    ) {
        return convertirListaADTO(
                pagoRepository
                        .findByFacturaPredioPropietarioIdOrderByFechaPagoDesc(
                                usuarioId
                        )
        );
    }

    /**
     * Consulta los pagos asociados a una cÃ©dula.
     *
     * @param cedula cÃ©dula histÃ³rica almacenada en la factura
     * @return lista de pagos convertidos a DTO
     */
    public List<PagoResponseDTO> buscarPorCedula(
            String cedula
    ) {
        validarCedula(cedula);

        return convertirListaADTO(
                pagoRepository
                        .findByFacturaCedulaPropietarioOrderByFechaPagoDesc(
                                cedula
                        )
        );
    }

    /**
     * Consulta pagos de una cÃ©dula dentro de un rango de fechas.
     *
     * @param cedula cÃ©dula del propietario
     * @param fechaInicial fecha inicial inclusiva
     * @param fechaFinal fecha final inclusiva
     * @return pagos encontrados convertidos a DTO
     */
    public List<PagoResponseDTO> buscarPorCedulaYRangoDeFechas(
            String cedula,
            LocalDate fechaInicial,
            LocalDate fechaFinal
    ) {
        validarCedula(cedula);
        validarRangoFechas(fechaInicial, fechaFinal);

        return convertirListaADTO(
                pagoRepository
                        .findByFacturaCedulaPropietarioAndFechaPagoBetweenOrderByFechaPagoDesc(
                                cedula,
                                fechaInicial,
                                fechaFinal
                        )
        );
    }

    /**
     * Calcula la suma de todos los pagos asociados a una cÃ©dula.
     */
    public BigDecimal calcularTotalPagadoPorCedula(
            String cedula
    ) {
        validarCedula(cedula);

        return normalizarTotal(
                pagoRepository.sumarPagosPorCedula(cedula)
        );
    }

    /**
     * Calcula la suma de los pagos registrados para una factura.
     */
    public BigDecimal calcularTotalPagadoPorFactura(
            Long facturaId
    ) {
        validarExistenciaFactura(facturaId);

        return normalizarTotal(
                pagoRepository.sumarPagosPorFactura(facturaId)
        );
    }

    /**
     * Calcula el saldo pendiente de una factura.
     *
     * Si por cualquier circunstancia la resta produce un valor
     * negativo, el mÃ©todo devuelve cero.
     */
    public BigDecimal calcularSaldoPendiente(
            Long facturaId
    ) {
        Factura factura = buscarFactura(facturaId);

        BigDecimal totalPagado = normalizarTotal(
                pagoRepository.sumarPagosPorFactura(facturaId)
        );

        BigDecimal saldoPendiente = factura
                .getValorFactura()
                .subtract(totalPagado);

        if (saldoPendiente.compareTo(BigDecimal.ZERO) < 0) {
            return BigDecimal.ZERO;
        }

        return saldoPendiente;
    }

    /**
     * Calcula la suma de todos los pagos asociados
     * a las facturas de un usuario.
     */
    public BigDecimal calcularTotalPagadoPorUsuario(
            Long usuarioId
    ) {
        return normalizarTotal(
                pagoRepository.sumarPagosPorUsuario(usuarioId)
        );
    }

    /**
     * Registra un nuevo pago mediante PagoRequestDTO.
     *
     * REGLAS DE NEGOCIO CONSERVADAS:
     *
     * 1. La factura debe existir.
     * 2. La factura no puede estar completamente pagada.
     * 3. El valor pagado debe ser mayor que cero.
     * 4. La fecha del pago es obligatoria y no puede ser futura.
     * 5. El mÃ©todo de pago es obligatorio.
     * 6. El pago no puede superar el saldo pendiente.
     * 7. DespuÃ©s del pago se actualiza el estado de la factura.
     *
     * @param dto datos necesarios para registrar el pago
     * @return pago registrado como PagoResponseDTO
     */
    @Transactional
    public PagoResponseDTO registrar(
            PagoRequestDTO dto
    ) {
        validarDatosPago(dto);

        Factura factura = bloquearFactura(dto.facturaId());

        if (factura.getEstado() == EstadoFactura.PAGADA) {
            throw new IllegalArgumentException(
                    "La factura ya se encuentra completamente pagada"
            );
        }

        BigDecimal totalPagadoAnterior = normalizarTotal(
                pagoRepository.sumarPagosPorFactura(
                        dto.facturaId()
                )
        );

        BigDecimal saldoPendiente = factura
                .getValorFactura()
                .subtract(totalPagadoAnterior);

        if (dto.valorPagado().compareTo(saldoPendiente) > 0) {
            throw new IllegalArgumentException(
                    "El valor del pago supera el saldo pendiente. "
                            + "Saldo pendiente: "
                            + saldoPendiente
            );
        }

        Pago pago = Pago.builder()
                .factura(factura)
                .valorPagado(dto.valorPagado())
                .fechaPago(dto.fechaPago())
                .metodoPago(dto.metodoPago())
                .observacion(normalizarObservacion(dto.observacion()))
                .build();

        Pago pagoGuardado = pagoRepository.save(pago);

        BigDecimal nuevoTotalPagado = totalPagadoAnterior.add(
                dto.valorPagado()
        );

        actualizarEstadoFactura(
                factura,
                nuevoTotalPagado
        );

        return convertirADTO(pagoGuardado);
    }

    /**
     * Elimina un pago y recalcula el estado de la factura.
     *
     * DespuÃ©s de eliminar se utiliza flush() para forzar que
     * la eliminaciÃ³n llegue a la base de datos antes de volver
     * a calcular el total pagado restante.
     *
     * @param id identificador del pago que se eliminarÃ¡
     */
    @Transactional
    public void eliminar(Long id) {
        // La factura se bloquea antes de cargar el pago: cargarlo primero
        // dejaría en memoria un estado que otro pago pudo haber cambiado.
        Factura factura = pagoRepository.buscarFacturaIdPorPagoId(id)
                .map(this::bloquearFactura)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "No existe un pago con el ID: " + id
                        )
                );

        Pago pago = pagoRepository.findById(id)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "No existe un pago con el ID: " + id
                        )
                );

        pagoRepository.delete(pago);
        pagoRepository.flush();

        BigDecimal totalPagadoRestante = normalizarTotal(
                pagoRepository.sumarPagosPorFactura(
                        factura.getId()
                )
        );

        actualizarEstadoFactura(
                factura,
                totalPagadoRestante
        );
    }

    /**
     * Actualiza el estado de una factura segÃºn el total pagado.
     *
     * - PAGADA: total pagado igual o superior al valor facturado.
     * - PARCIAL: existe un abono, pero aÃºn queda saldo.
     * - VENCIDA: no hay pagos y la fecha lÃ­mite ya pasÃ³.
     * - PENDIENTE: no hay pagos y todavÃ­a no ha vencido.
     */
    private void actualizarEstadoFactura(
            Factura factura,
            BigDecimal totalPagado
    ) {
        if (totalPagado.compareTo(
                factura.getValorFactura()
        ) >= 0) {
            factura.setEstado(EstadoFactura.PAGADA);
        } else if (totalPagado.compareTo(BigDecimal.ZERO) > 0) {
            factura.setEstado(EstadoFactura.PARCIAL);
        } else if (LocalDate.now().isAfter(
                factura.getFechaVencimiento()
        )) {
            factura.setEstado(EstadoFactura.VENCIDA);
        } else {
            factura.setEstado(EstadoFactura.PENDIENTE);
        }

        facturaRepository.save(factura);
    }

    /**
     * Convierte una entidad Pago en PagoResponseDTO.
     *
     * La respuesta incluye los datos esenciales de la factura,
     * del predio y del propietario, sin devolver objetos JPA.
     */
    public PagoResponseDTO convertirADTO(Pago pago) {
        Factura factura = pago.getFactura();
        Predio predio = factura != null
                ? factura.getPredio()
                : null;

        return new PagoResponseDTO(
                pago.getId(),
                factura != null ? factura.getId() : null,
                predio != null ? predio.getCodigoPredio() : null,
                factura != null
                        ? factura.getCedulaPropietario()
                        : null,
                factura != null
                        ? factura.getNombrePropietario()
                        : null,
                factura != null ? factura.getMes() : null,
                factura != null ? factura.getAnio() : null,
                factura != null
                        ? factura.getValorFactura()
                        : null,
                pago.getValorPagado(),
                pago.getFechaPago(),
                pago.getMetodoPago(),
                pago.getObservacion(),
                factura != null && factura.getEstado() != null
                        ? factura.getEstado().name()
                        : null,
                pago.getFechaCreacion(),
                pago.getFechaActualizacion(),
                reciboFirmaService.generarCodigoVerificacion(pago)
        );
    }

    /**
     * Convierte una lista de entidades Pago en una lista de DTO.
     */
    private List<PagoResponseDTO> convertirListaADTO(
            List<Pago> pagos
    ) {
        return pagos.stream()
                .map(this::convertirADTO)
                .toList();
    }

    /**
     * Busca una factura y produce un mensaje controlado
     * cuando el identificador no existe.
     */
    private Factura buscarFactura(Long facturaId) {
        if (facturaId == null) {
            throw new IllegalArgumentException(
                    "El ID de la factura es obligatorio"
            );
        }

        return facturaRepository.findById(facturaId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "No existe una factura con el ID: "
                                        + facturaId
                        )
                );
    }

    /**
     * Carga la factura y bloquea su fila hasta el final de la transacción,
     * para que dos pagos simultáneos no calculen el mismo saldo.
     */
    private Factura bloquearFactura(Long facturaId) {
        return facturaRepository.buscarPorIdParaActualizar(facturaId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "No existe una factura con el ID: "
                                        + facturaId
                        )
                );
    }

    /**
     * Valida la existencia de una factura para las consultas
     * que Ãºnicamente necesitan comprobar su ID.
     */
    private void validarExistenciaFactura(Long facturaId) {
        buscarFactura(facturaId);
    }

    /**
     * Valida los datos recibidos para registrar un pago.
     */
    private void validarDatosPago(PagoRequestDTO dto) {
        if (dto == null) {
            throw new IllegalArgumentException(
                    "Los datos del pago son obligatorios"
            );
        }

        if (dto.facturaId() == null) {
            throw new IllegalArgumentException(
                    "El pago debe estar asociado a una factura"
            );
        }

        if (dto.valorPagado() == null
                || dto.valorPagado().compareTo(
                BigDecimal.ZERO
        ) <= 0) {
            throw new IllegalArgumentException(
                    "El valor pagado debe ser mayor que cero"
            );
        }

        if (dto.fechaPago() == null) {
            throw new IllegalArgumentException(
                    "La fecha del pago es obligatoria"
            );
        }

        if (dto.fechaPago().isAfter(LocalDate.now())) {
            throw new IllegalArgumentException(
                    "La fecha del pago no puede ser futura"
            );
        }

        if (dto.metodoPago() == null) {
            throw new IllegalArgumentException(
                    "El mÃ©todo de pago es obligatorio"
            );
        }
    }

    /**
     * Convierte un total nulo en cero para evitar errores
     * cuando todavÃ­a no existen pagos asociados.
     */
    private BigDecimal normalizarTotal(BigDecimal total) {
        return total != null ? total : BigDecimal.ZERO;
    }

    /**
     * Convierte una observaciÃ³n vacÃ­a en null y elimina
     * espacios innecesarios en los extremos.
     */
    private String normalizarObservacion(String observacion) {
        if (observacion == null || observacion.isBlank()) {
            return null;
        }

        return observacion.trim();
    }

    private void validarCedula(String cedula) {
        if (cedula == null || cedula.isBlank()) {
            throw new IllegalArgumentException(
                    "La cÃ©dula es obligatoria"
            );
        }
    }

    private void validarRangoFechas(
            LocalDate fechaInicial,
            LocalDate fechaFinal
    ) {
        if (fechaInicial == null || fechaFinal == null) {
            throw new IllegalArgumentException(
                    "La fecha inicial y la fecha final son obligatorias"
            );
        }

        if (fechaFinal.isBefore(fechaInicial)) {
            throw new IllegalArgumentException(
                    "La fecha final no puede ser anterior a la fecha inicial"
            );
        }
    }

    /**
     * Registra una consignación consolidada y la distribuye automáticamente
     * entre las facturas pendientes del suscriptor en orden FIFO
     * (de la más antigua a la más reciente).
     */
    @Transactional
    public PagoConsolidadoResponseDTO registrarConsolidado(
            PagoConsolidadoRequestDTO dto
    ) {
        validarDatosPagoConsolidado(dto);

        String cedulaLimpia = dto.cedula().trim();
        boolean filtraPorPredio = dto.codigoPredio() != null && !dto.codigoPredio().isBlank();

        List<Factura> facturasPendientes = filtraPorPredio
                ? facturaRepository.findByCedulaPropietarioAndPredioCodigoPredioIgnoreCaseAndEstadoNotOrderByAnioAscMesAscIdAsc(
                        cedulaLimpia,
                        dto.codigoPredio().trim(),
                        EstadoFactura.PAGADA
                )
                : facturaRepository.findByCedulaPropietarioAndEstadoNotOrderByAnioAscMesAscIdAsc(
                        cedulaLimpia,
                        EstadoFactura.PAGADA
                );

        if (facturasPendientes.isEmpty()) {
            throw new IllegalArgumentException(
                    filtraPorPredio
                            ? "No existen facturas pendientes para la cédula " + cedulaLimpia + " en el predio " + dto.codigoPredio().trim()
                            : "El suscriptor con cédula " + cedulaLimpia + " no tiene facturas pendientes de pago"
            );
        }

        BigDecimal deudaTotalAnterior = BigDecimal.ZERO;
        List<BigDecimal> saldosIniciales = new ArrayList<>(facturasPendientes.size());

        for (Factura factura : facturasPendientes) {
            BigDecimal pagadoPrevio = normalizarTotal(
                    pagoRepository.sumarPagosPorFactura(factura.getId())
            );
            BigDecimal saldo = factura.getValorFactura().subtract(pagadoPrevio);
            if (saldo.compareTo(BigDecimal.ZERO) < 0) {
                saldo = BigDecimal.ZERO;
            }
            saldosIniciales.add(saldo);
            deudaTotalAnterior = deudaTotalAnterior.add(saldo);
        }

        if (deudaTotalAnterior.compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "Las facturas consultadas no presentan saldo pendiente"
            );
        }

        if (dto.valorTotalPagado().compareTo(deudaTotalAnterior) > 0) {
            throw new IllegalArgumentException(
                    "El valor consignado (" + dto.valorTotalPagado().stripTrailingZeros().toPlainString()
                            + ") supera la deuda total pendiente ("
                            + deudaTotalAnterior.stripTrailingZeros().toPlainString() + ")"
            );
        }

        BigDecimal remanente = dto.valorTotalPagado();
        List<PagoResponseDTO> pagosGenerados = new ArrayList<>();
        int facturasSaldadas = 0;
        int facturasAbonadasParcial = 0;

        String obsBase = normalizarObservacion(dto.observacion());
        String etiquetaConsignacion = "Pago consolidado ($"
                + dto.valorTotalPagado().stripTrailingZeros().toPlainString()
                + ")";
        String observacionAplicada = obsBase != null
                ? etiquetaConsignacion + " · " + obsBase
                : etiquetaConsignacion;

        for (int i = 0; i < facturasPendientes.size(); i++) {
            if (remanente.compareTo(BigDecimal.ZERO) <= 0) {
                break;
            }

            Factura factura = facturasPendientes.get(i);
            BigDecimal saldoFactura = saldosIniciales.get(i);

            if (saldoFactura.compareTo(BigDecimal.ZERO) <= 0) {
                continue;
            }

            BigDecimal montoAAplicar = remanente.min(saldoFactura);
            BigDecimal pagadoAnterior = factura.getValorFactura().subtract(saldoFactura);

            Pago pago = Pago.builder()
                    .factura(factura)
                    .valorPagado(montoAAplicar)
                    .fechaPago(dto.fechaPago())
                    .metodoPago(dto.metodoPago())
                    .observacion(observacionAplicada)
                    .build();

            Pago pagoGuardado = pagoRepository.save(pago);

            BigDecimal nuevoTotalPagado = pagadoAnterior.add(montoAAplicar);
            actualizarEstadoFactura(factura, nuevoTotalPagado);

            if (factura.getEstado() == EstadoFactura.PAGADA) {
                facturasSaldadas++;
            } else if (factura.getEstado() == EstadoFactura.PARCIAL) {
                facturasAbonadasParcial++;
            }

            pagosGenerados.add(convertirADTO(pagoGuardado));
            remanente = remanente.subtract(montoAAplicar);
        }

        BigDecimal deudaTotalRestante = deudaTotalAnterior.subtract(dto.valorTotalPagado());
        int facturasPendientesRestantes = facturasPendientes.size() - facturasSaldadas;
        String nombrePropietario = facturasPendientes.get(0).getNombrePropietario();

        return new PagoConsolidadoResponseDTO(
                cedulaLimpia,
                nombrePropietario,
                dto.valorTotalPagado(),
                deudaTotalAnterior,
                deudaTotalRestante,
                facturasSaldadas,
                facturasAbonadasParcial,
                facturasPendientesRestantes,
                pagosGenerados
        );
    }

    private void validarDatosPagoConsolidado(PagoConsolidadoRequestDTO dto) {
        if (dto == null) {
            throw new IllegalArgumentException(
                    "Los datos del pago consolidado son obligatorios"
            );
        }

        validarCedula(dto.cedula());

        if (dto.valorTotalPagado() == null
                || dto.valorTotalPagado().compareTo(BigDecimal.ZERO) <= 0) {
            throw new IllegalArgumentException(
                    "El valor total consignado debe ser mayor que cero"
            );
        }

        if (dto.fechaPago() == null) {
            throw new IllegalArgumentException(
                    "La fecha del pago es obligatoria"
            );
        }

        if (dto.fechaPago().isAfter(LocalDate.now())) {
            throw new IllegalArgumentException(
                    "La fecha del pago no puede ser futura"
            );
        }

        if (dto.metodoPago() == null) {
            throw new IllegalArgumentException(
                    "El método de pago es obligatorio"
            );
        }
    }
}