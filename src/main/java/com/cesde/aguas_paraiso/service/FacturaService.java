package com.cesde.aguas_paraiso.service;

import com.cesde.aguas_paraiso.dto.FacturaRequestDTO;
import com.cesde.aguas_paraiso.dto.FacturaResponseDTO;
import com.cesde.aguas_paraiso.dto.GeneracionMensualResponseDTO;
import com.cesde.aguas_paraiso.dto.PredioOmitidoDTO;
import com.cesde.aguas_paraiso.model.entity.Factura;
import com.cesde.aguas_paraiso.model.entity.Predio;
import com.cesde.aguas_paraiso.model.entity.Tarifa;
import com.cesde.aguas_paraiso.model.entity.Usuario;
import com.cesde.aguas_paraiso.model.enums.EstadoFactura;
import com.cesde.aguas_paraiso.repository.FacturaRepository;
import com.cesde.aguas_paraiso.repository.PagoRepository;
import com.cesde.aguas_paraiso.repository.PredioRepository;
import com.cesde.aguas_paraiso.repository.TarifaRepository;
import com.cesde.aguas_paraiso.repository.UsuarioRepository;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.stream.Collectors;

/**
 * Servicio encargado de gestionar la lógica de negocio
 * relacionada con las facturas de Aguas Paraíso.
 *
 * FacturaRequestDTO recibe únicamente los datos necesarios
 * para generar una factura: predioId, mes y año.
 *
 * El sistema determina automáticamente la tarifa vigente,
 * el valor facturado, los datos históricos del propietario,
 * las fechas y el estado inicial.
 *
 * FacturaResponseDTO evita exponer directamente las entidades
 * Factura, Predio y Tarifa.
 */
@Service
@Transactional(readOnly = true)
public class FacturaService {

    private final FacturaRepository facturaRepository;
    private final PredioRepository predioRepository;
    private final TarifaRepository tarifaRepository;
    private final UsuarioRepository usuarioRepository;
    private final PagoRepository pagoRepository;

    /**
     * Constructor utilizado por Spring para inyectar
     * los repositorios requeridos por este servicio.
     */
    public FacturaService(
            FacturaRepository facturaRepository,
            PredioRepository predioRepository,
            TarifaRepository tarifaRepository,
            UsuarioRepository usuarioRepository,
            PagoRepository pagoRepository
    ) {
        this.facturaRepository = facturaRepository;
        this.predioRepository = predioRepository;
        this.tarifaRepository = tarifaRepository;
        this.usuarioRepository = usuarioRepository;
        this.pagoRepository = pagoRepository;
    }

    /**
     * Consulta todas las facturas y convierte cada entidad
     * en FacturaResponseDTO.
     */
    public List<FacturaResponseDTO> listarTodas() {
        return convertirListaADTO(
                facturaRepository.findAll()
        );
    }

    /**
     * Busca una factura por su identificador interno.
     */
    public Optional<FacturaResponseDTO> buscarPorId(Long id) {
        return facturaRepository.findById(id)
                .map(this::convertirADTO);
    }

    /**
     * Busca la factura de un predio para un mes y año concretos.
     */
    public Optional<FacturaResponseDTO> buscarPorPredioYPeriodo(
            Long predioId,
            Integer mes,
            Integer anio
    ) {
        validarPeriodo(mes, anio);

        return facturaRepository
                .findByPredioIdAndMesAndAnio(
                        predioId,
                        mes,
                        anio
                )
                .map(this::convertirADTO);
    }

    /**
     * Consulta el historial de facturas de un predio.
     */
    public List<FacturaResponseDTO> buscarPorPredio(
            Long predioId
    ) {
        return convertirListaADTO(
                facturaRepository
                        .findByPredioIdOrderByAnioDescMesDesc(
                                predioId
                        )
        );
    }

    /**
     * Consulta las facturas asociadas a los predios de un usuario.
     */
    public List<FacturaResponseDTO> buscarPorUsuario(
            Long usuarioId
    ) {
        return convertirListaADTO(
                facturaRepository
                        .findByPredioPropietarioIdOrderByAnioDescMesDesc(
                                usuarioId
                        )
        );
    }

    /**
     * Consulta las facturas utilizando la cédula histórica
     * almacenada en cada factura.
     */
    public List<FacturaResponseDTO> buscarPorCedulaPropietario(
            String cedula
    ) {
        validarUsuarioPorCedula(cedula);

        return convertirListaADTO(
                facturaRepository
                        .findByCedulaPropietarioOrderByAnioDescMesDesc(
                                cedula
                        )
        );
    }

    /**
     * Reúne las facturas pendientes, parciales y vencidas
     * asociadas a una cédula.
     */
    public List<FacturaResponseDTO> buscarFacturasPorPagarPorCedula(
            String cedula
    ) {
        validarUsuarioPorCedula(cedula);

        List<Factura> facturasPorPagar = new ArrayList<>();

        facturasPorPagar.addAll(
                facturaRepository
                        .findByCedulaPropietarioAndEstadoOrderByAnioDescMesDesc(
                                cedula,
                                EstadoFactura.PENDIENTE
                        )
        );

        facturasPorPagar.addAll(
                facturaRepository
                        .findByCedulaPropietarioAndEstadoOrderByAnioDescMesDesc(
                                cedula,
                                EstadoFactura.PARCIAL
                        )
        );

        facturasPorPagar.addAll(
                facturaRepository
                        .findByCedulaPropietarioAndEstadoOrderByAnioDescMesDesc(
                                cedula,
                                EstadoFactura.VENCIDA
                        )
        );

        return convertirListaADTO(facturasPorPagar);
    }

    /**
     * Consulta facturas por usuario y estado.
     */
    public List<FacturaResponseDTO> buscarPorUsuarioYEstado(
            Long usuarioId,
            EstadoFactura estado
    ) {
        validarEstado(estado);

        return convertirListaADTO(
                facturaRepository
                        .findByPredioPropietarioIdAndEstado(
                                usuarioId,
                                estado
                        )
        );
    }

    /**
     * Consulta facturas por cédula y estado.
     */
    public List<FacturaResponseDTO> buscarPorCedulaYEstado(
            String cedula,
            EstadoFactura estado
    ) {
        validarCedula(cedula);
        validarEstado(estado);

        return convertirListaADTO(
                facturaRepository
                        .findByCedulaPropietarioAndEstadoOrderByAnioDescMesDesc(
                                cedula,
                                estado
                        )
        );
    }

    /**
     * Cuenta las facturas de un usuario que tienen un estado dado.
     */
    public long contarPorUsuarioYEstado(
            Long usuarioId,
            EstadoFactura estado
    ) {
        validarEstado(estado);

        return facturaRepository
                .countByPredioPropietarioIdAndEstado(
                        usuarioId,
                        estado
                );
    }

    /**
     * Cuenta las facturas de una cédula que tienen un estado dado.
     */
    public long contarPorCedulaYEstado(
            String cedula,
            EstadoFactura estado
    ) {
        validarCedula(cedula);
        validarEstado(estado);

        return facturaRepository
                .countByCedulaPropietarioAndEstado(
                        cedula,
                        estado
                );
    }

    /**
     * Genera una factura usando FacturaRequestDTO.
     *
     * REGLAS CONSERVADAS:
     *
     * 1. El mes debe estar entre 1 y 12.
     * 2. El año debe ser mayor que cero.
     * 3. No puede existir otra factura para el mismo predio y periodo.
     * 4. El predio, su tipo y su propietario deben existir.
     * 5. El periodo no puede ser anterior al mes de inicio de facturación del predio.
     * 6. Debe existir una tarifa vigente para el periodo.
     * 7. El valor se copia desde la tarifa vigente.
     * 8. Vence el día 15 del mes siguiente. Nace PENDIENTE, o VENCIDA si
     *    al generarla ya pasó esa fecha.
     */
    @Transactional
    public FacturaResponseDTO generarFactura(
            FacturaRequestDTO dto
    ) {
        validarDatosGeneracion(dto);

        Factura facturaGuardada = generarFacturaEntidad(
                dto.predioId(),
                dto.mes(),
                dto.anio()
        );

        return convertirADTO(facturaGuardada);
    }

    /**
     * Mantiene una sobrecarga con parámetros separados.
     * Es útil para la generación masiva y conserva la lógica
     * centralizada en un único método interno.
     */
    @Transactional
    public FacturaResponseDTO generarFactura(
            Long predioId,
            Integer mes,
            Integer anio
    ) {
        Factura facturaGuardada = generarFacturaEntidad(
                predioId,
                mes,
                anio
        );

        return convertirADTO(facturaGuardada);
    }

    /**
     * Genera las facturas mensuales de todos los predios.
     * Omite los predios que ya tienen factura para ese periodo.
     *
     * Un predio que no se puede facturar (por ejemplo, sin tarifa vigente)
     * no detiene a los demás: se informa en la lista de omitidos.
     */
    @Transactional
    public GeneracionMensualResponseDTO generarFacturasMensuales(
            Integer mes,
            Integer anio
    ) {
        validarPeriodo(mes, anio);

        List<Predio> predios = predioRepository.findAll();
        List<Factura> facturasGeneradas = new ArrayList<>();
        List<PredioOmitidoDTO> omitidos = new ArrayList<>();

        for (Predio predio : predios) {
            if (esPeriodoAnteriorAlInicio(
                    obtenerMesInicioFacturacion(predio),
                    mes,
                    anio
            )) {
                continue;
            }

            boolean facturaExistente = facturaRepository
                    .existsByPredioIdAndMesAndAnio(
                            predio.getId(),
                            mes,
                            anio
                    );

            if (!facturaExistente) {
                // Solo se capturan las validaciones de negocio; un error de
                // base de datos sí debe deshacer toda la operación.
                try {
                    facturasGeneradas.add(generarFacturaEntidad(
                            predio.getId(),
                            mes,
                            anio
                    ));
                } catch (IllegalArgumentException ex) {
                    omitidos.add(new PredioOmitidoDTO(
                            predio.getId(),
                            predio.getCodigoPredio(),
                            ex.getMessage()
                    ));
                }
            }
        }

        return new GeneracionMensualResponseDTO(
                convertirListaADTO(facturasGeneradas),
                omitidos
        );
    }

    /**
     * Recalcula la fecha límite y el estado de todas las facturas no pagadas
     * según {@link ReglaVencimiento}. También corrige las que se generaron con
     * la regla anterior, que vencían el día 15 del mismo mes.
     *
     * @return cantidad de facturas que cambiaron de estado
     */
    @Transactional
    public int actualizarFacturasVencidas() {
        List<Factura> facturas = facturaRepository
                .findByEstadoNotOrderByAnioAscMesAscIdAsc(
                        EstadoFactura.PAGADA
                );

        if (facturas.isEmpty()) {
            return 0;
        }

        // Los pagos se suman después de bloquear las facturas.
        Map<Long, BigDecimal> pagadoPorFactura = pagoRepository
                .sumarPagosPorFacturas(
                        facturas.stream().map(Factura::getId).toList()
                )
                .stream()
                .collect(Collectors.toMap(
                        PagoRepository.TotalPagado::getFacturaId,
                        PagoRepository.TotalPagado::getTotal
                ));

        LocalDate hoy = ReglaVencimiento.hoy();
        int cantidadActualizada = 0;

        for (Factura factura : facturas) {
            EstadoFactura estadoAnterior = factura.getEstado();

            ReglaVencimiento.aplicar(
                    factura,
                    pagadoPorFactura.getOrDefault(factura.getId(), BigDecimal.ZERO),
                    hoy
            );
            facturaRepository.save(factura);

            if (factura.getEstado() != estadoAnterior) {
                cantidadActualizada++;
            }
        }

        return cantidadActualizada;
    }

    /**
     * Elimina una factura que no tenga pagos registrados.
     *
     * Se bloquea la factura para que no entre un pago entre la
     * comprobación y la eliminación.
     */
    @Transactional
    public void eliminar(Long id) {
        Factura factura = facturaRepository.buscarPorIdParaActualizar(id)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "No existe una factura con el ID: " + id
                        )
                );

        long cantidadPagos = pagoRepository.countByFacturaId(id);

        if (cantidadPagos > 0) {
            throw new IllegalArgumentException(
                    String.format(
                            "No se puede eliminar la factura %02d/%d del predio %s porque tiene %s. "
                                    + "Si el cobro es incorrecto, elimina primero sus pagos",
                            factura.getMes(),
                            factura.getAnio(),
                            factura.getPredio().getCodigoPredio(),
                            cantidadPagos == 1
                                    ? "1 pago registrado"
                                    : cantidadPagos + " pagos registrados"
                    )
            );
        }

        facturaRepository.delete(factura);
    }

    /**
     * Consulta facturas de una cédula dentro de un rango
     * de fechas de generación.
     */
    public List<FacturaResponseDTO> buscarPorCedulaYRangoDeFechas(
            String cedula,
            LocalDate fechaInicial,
            LocalDate fechaFinal
    ) {
        validarUsuarioPorCedula(cedula);
        validarRangoFechas(fechaInicial, fechaFinal);

        return convertirListaADTO(
                facturaRepository
                        .findByCedulaPropietarioAndFechaGeneracionBetweenOrderByFechaGeneracionDesc(
                                cedula,
                                fechaInicial,
                                fechaFinal
                        )
        );
    }

    /**
     * Consulta facturas por cédula, estado y rango de fechas.
     */
    public List<FacturaResponseDTO>
    buscarPorCedulaEstadoYRangoDeFechas(
            String cedula,
            EstadoFactura estado,
            LocalDate fechaInicial,
            LocalDate fechaFinal
    ) {
        validarUsuarioPorCedula(cedula);
        validarEstado(estado);
        validarRangoFechas(fechaInicial, fechaFinal);

        return convertirListaADTO(
                facturaRepository
                        .findByCedulaPropietarioAndEstadoAndFechaGeneracionBetweenOrderByFechaGeneracionDesc(
                                cedula,
                                estado,
                                fechaInicial,
                                fechaFinal
                        )
        );
    }

    /**
     * Método interno que contiene la generación real de la entidad.
     * Permite reutilizar exactamente las mismas reglas en la
     * generación individual y en la generación masiva.
     */
    private Factura generarFacturaEntidad(
            Long predioId,
            Integer mes,
            Integer anio
    ) {
        if (predioId == null) {
            throw new IllegalArgumentException(
                    "El ID del predio es obligatorio"
            );
        }

        validarPeriodo(mes, anio);

        if (facturaRepository.existsByPredioIdAndMesAndAnio(
                predioId,
                mes,
                anio
        )) {
            throw new IllegalArgumentException(
                    "El predio ya tiene una factura para el periodo "
                            + mes + "/" + anio
            );
        }

        Predio predio = predioRepository.findById(predioId)
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "No existe un predio con el ID: "
                                        + predioId
                        )
                );

        YearMonth mesInicio = obtenerMesInicioFacturacion(predio);
        if (esPeriodoAnteriorAlInicio(mesInicio, mes, anio)) {
            throw new IllegalArgumentException(
                    String.format(
                            "No se puede facturar el periodo %02d/%d porque el predio inicia facturación en %02d/%d",
                            mes,
                            anio,
                            mesInicio.getMonthValue(),
                            mesInicio.getYear()
                    )
            );
        }

        if (predio.getTipoPredio() == null
                || predio.getTipoPredio().getId() == null) {
            throw new IllegalArgumentException(
                    "El predio no tiene un tipo de predio asignado"
            );
        }

        if (predio.getPropietario() == null
                || predio.getPropietario().getId() == null) {
            throw new IllegalArgumentException(
                    "El predio no tiene un propietario asignado"
            );
        }

        Usuario propietario = usuarioRepository
                .findById(predio.getPropietario().getId())
                .orElseThrow(() ->
                        new IllegalArgumentException(
                                "El propietario asignado al predio no existe"
                        )
                );

        LocalDate fechaGeneracion = LocalDate.of(
                anio,
                mes,
                1
        );

        Tarifa tarifaVigente = obtenerTarifaUnica(
                predio.getTipoPredio().getId(),
                fechaGeneracion
        );

        Factura factura = Factura.builder()
                .predio(predio)
                .tarifaAplicada(tarifaVigente)
                .cedulaPropietario(propietario.getCedula())
                .nombrePropietario(
                        construirNombreCompleto(propietario)
                )
                .mes(mes)
                .anio(anio)
                .valorFactura(tarifaVigente.getValor())
                .fechaGeneracion(fechaGeneracion)
                .build();

        ReglaVencimiento.aplicar(
                factura,
                BigDecimal.ZERO,
                ReglaVencimiento.hoy()
        );

        return facturaRepository.save(factura);
    }

    /**
     * Obtiene la única tarifa vigente en la fecha. Si hay varias, no se elige
     * una al azar: el valor de la factura dependería de ello.
     */
    private Tarifa obtenerTarifaUnica(
            Long tipoPredioId,
            LocalDate fecha
    ) {
        List<Tarifa> vigentes = tarifaRepository.buscarTarifasVigentes(
                tipoPredioId,
                fecha
        );

        if (vigentes.isEmpty()) {
            throw new IllegalArgumentException(
                    "No existe una tarifa vigente para "
                            + "el tipo de predio en el periodo indicado"
            );
        }

        if (vigentes.size() > 1) {
            throw new IllegalArgumentException(
                    "El tipo de predio tiene más de una tarifa vigente "
                            + "en el periodo indicado. Corrige sus fechas"
            );
        }

        return vigentes.get(0);
    }

    /**
     * Convierte una entidad Factura en FacturaResponseDTO.
     */
    public FacturaResponseDTO convertirADTO(
            Factura factura
    ) {
        Predio predio = factura.getPredio();
        Tarifa tarifa = factura.getTarifaAplicada();

        return new FacturaResponseDTO(
                factura.getId(),
                predio != null ? predio.getId() : null,
                predio != null ? predio.getCodigoPredio() : null,
                tarifa != null ? tarifa.getId() : null,
                tarifa != null && tarifa.getTipoPredio() != null
                        ? tarifa.getTipoPredio().getNombre()
                        : null,
                factura.getCedulaPropietario(),
                factura.getNombrePropietario(),
                factura.getMes(),
                factura.getAnio(),
                factura.getValorFactura(),
                factura.getFechaGeneracion(),
                factura.getFechaVencimiento(),
                factura.getEstado() != null
                        ? factura.getEstado().name()
                        : null,
                factura.getFechaCreacion(),
                factura.getFechaActualizacion()
        );
    }

    /**
     * Convierte una lista de entidades Factura en una lista de DTO.
     */
    private List<FacturaResponseDTO> convertirListaADTO(
            List<Factura> facturas
    ) {
        return facturas.stream()
                .map(this::convertirADTO)
                .toList();
    }

    /**
     * Construye el nombre completo del propietario sin espacios
     * innecesarios cuando alguna parte está vacía.
     */
    private String construirNombreCompleto(
            Usuario propietario
    ) {
        StringBuilder nombreCompleto = new StringBuilder();

        agregarParteNombre(
                nombreCompleto,
                propietario.getPrimerNombre()
        );
        agregarParteNombre(
                nombreCompleto,
                propietario.getSegundoNombre()
        );
        agregarParteNombre(
                nombreCompleto,
                propietario.getPrimerApellido()
        );
        agregarParteNombre(
                nombreCompleto,
                propietario.getSegundoApellido()
        );

        return nombreCompleto.toString().trim();
    }

    private void agregarParteNombre(
            StringBuilder nombreCompleto,
            String parte
    ) {
        if (parte != null && !parte.isBlank()) {
            if (!nombreCompleto.isEmpty()) {
                nombreCompleto.append(" ");
            }

            nombreCompleto.append(parte.trim());
        }
    }

    /**
     * Valida el DTO utilizado para generar una factura individual.
     */
    private void validarDatosGeneracion(
            FacturaRequestDTO dto
    ) {
        if (dto == null) {
            throw new IllegalArgumentException(
                    "Los datos de la factura son obligatorios"
            );
        }

        if (dto.predioId() == null) {
            throw new IllegalArgumentException(
                    "El ID del predio es obligatorio"
            );
        }

        validarPeriodo(dto.mes(), dto.anio());
    }

    private void validarUsuarioPorCedula(
            String cedula
    ) {
        validarCedula(cedula);

        if (!usuarioRepository.existsByCedula(cedula)) {
            throw new IllegalArgumentException(
                    "No existe un usuario registrado con esta cédula"
            );
        }
    }

    private void validarCedula(String cedula) {
        if (cedula == null || cedula.isBlank()) {
            throw new IllegalArgumentException(
                    "La cédula es obligatoria"
            );
        }
    }

    private void validarEstado(
            EstadoFactura estado
    ) {
        if (estado == null) {
            throw new IllegalArgumentException(
                    "El estado de la factura es obligatorio"
            );
        }
    }

    private void validarPeriodo(
            Integer mes,
            Integer anio
    ) {
        if (mes == null || mes < 1 || mes > 12) {
            throw new IllegalArgumentException(
                    "El mes debe estar entre 1 y 12"
            );
        }

        if (anio == null || anio <= 0) {
            throw new IllegalArgumentException(
                    "El año debe ser mayor que cero"
            );
        }
    }

    /**
     * Resuelve el primer mes facturable de un predio usando fechaInicioFacturacion
     * y, como respaldo para registros antiguos sin ese campo, su fechaCreacion.
     */
    private YearMonth obtenerMesInicioFacturacion(Predio predio) {
        if (predio.getFechaInicioFacturacion() != null) {
            return YearMonth.from(predio.getFechaInicioFacturacion());
        }

        if (predio.getFechaCreacion() != null) {
            return YearMonth.from(predio.getFechaCreacion());
        }

        return null;
    }

    private boolean esPeriodoAnteriorAlInicio(
            YearMonth mesInicio,
            Integer mes,
            Integer anio
    ) {
        return mesInicio != null
                && YearMonth.of(anio, mes).isBefore(mesInicio);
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
}
