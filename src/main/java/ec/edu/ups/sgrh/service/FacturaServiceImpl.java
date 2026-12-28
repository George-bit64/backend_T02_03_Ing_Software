package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.integration.PasarelaSRI;
import ec.edu.ups.sgrh.integration.RespuestaSRI;
import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.EstadoFactura;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.Factura;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.ClienteRepository;
import ec.edu.ups.sgrh.repository.FacturaRepository;
import ec.edu.ups.sgrh.repository.ReservaHabitacionRepository;
import ec.edu.ups.sgrh.repository.ReservaRepository;
import ec.edu.ups.sgrh.request.FacturaRequest;
import ec.edu.ups.sgrh.response.FacturaResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Emitir y reenviar usan dos transacciones seguidas (DA-02): la primera confirma la factura y la
 * segunda la bloquea, llama al SRI y guarda el resultado. Por eso se abren con
 * {@link TransactionTemplate} y no con {@code @Transactional}.
 */
@Service
public class FacturaServiceImpl implements FacturaService {

    static final String ENTIDAD = "Factura";
    /** 24 horas, a un intento cada 10 minutos (RF-19). */
    static final int MAXIMO_INTENTOS = 24 * 60 / MINUTOS_ENTRE_INTENTOS;

    private static final Logger LOG = LoggerFactory.getLogger(FacturaServiceImpl.class);
    /** Establecimiento y punto de emisión fijos: el modelo no los guarda (P-09). */
    private static final String SERIE = "001-001-";
    /** Identifica el bloqueo consultivo de la numeración; cualquier valor único sirve. */
    private static final long CLAVE_NUMERACION = 1_900_001L;
    private static final BigDecimal SIN_DESCUENTO = new BigDecimal("0.00");
    private static final Set<EstadoFactura> NO_VIGENTES =
            EnumSet.of(EstadoFactura.ANULADA, EstadoFactura.RECHAZADA);

    private final FacturaRepository facturaRepository;
    private final ReservaRepository reservaRepository;
    private final ReservaHabitacionRepository reservaHabitacionRepository;
    private final ClienteRepository clienteRepository;
    private final RegistroBitacoraService bitacora;
    private final PasarelaSRI pasarelaSri;
    private final TransactionTemplate transaccion;
    private final Clock clock;

    public FacturaServiceImpl(FacturaRepository facturaRepository, ReservaRepository reservaRepository,
                              ReservaHabitacionRepository reservaHabitacionRepository,
                              ClienteRepository clienteRepository, RegistroBitacoraService bitacora,
                              PasarelaSRI pasarelaSri, PlatformTransactionManager transacciones, Clock clock) {
        this.facturaRepository = facturaRepository;
        this.reservaRepository = reservaRepository;
        this.reservaHabitacionRepository = reservaHabitacionRepository;
        this.clienteRepository = clienteRepository;
        this.bitacora = bitacora;
        this.pasarelaSri = pasarelaSri;
        this.transaccion = new TransactionTemplate(transacciones);
        this.clock = clock;
    }

    @Override
    public FacturaResponse emitir(UUID reservaId, FacturaRequest request, UUID actorId) {
        FacturaRequest datos = request == null ? new FacturaRequest(null, null) : request;
        return enviarAhora(transaccion.execute(estado -> generar(reservaId, datos, actorId)), actorId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<FacturaResponse> listar(UUID reservaId, Pageable pageable) {
        if (!reservaRepository.existsById(reservaId)) {
            throw reservaInexistente();
        }
        Pageable pagina = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("numero"));
        return facturaRepository.findByReservaId(reservaId, pagina).map(f -> aResponse(f, null)).getContent();
    }

    @Override
    @Transactional(readOnly = true)
    public FacturaResponse obtener(UUID id) {
        return aResponse(facturaRepository.findById(id).orElseThrow(FacturaServiceImpl::inexistente), null);
    }

    @Override
    public FacturaResponse reenviar(UUID id, UUID actorId) {
        return enviarAhora(transaccion.execute(estado -> reactivar(id, actorId)), actorId);
    }

    @Override
    public void reintentarEnvios() {
        for (FacturaRepository.PorEnviar f : facturaRepository.buscarPorEnviar(OffsetDateTime.now(clock),
                MINUTOS_ENTRE_INTENTOS)) {
            try {
                intentarEnvio(f.getId(), f.getIntentos(), Usuario.ID_SISTEMA);
            } catch (RuntimeException ex) {
                // Una factura con problemas no detiene a las demás; se reintenta en la próxima ejecución.
                avisarEnvioNoRegistrado(f.getId(), ex);
            }
        }
    }

    // ---------- Primera transacción: guardar ----------

    private Factura nuevaFactura(Reserva reserva, Cliente cliente, CalculadoraEstadia.Importes importes) {
        Factura factura = new Factura();
        factura.setReserva(reserva);
        factura.setCliente(cliente);
        factura.setSubtotal(importes.subtotal());
        factura.setDescuento(SIN_DESCUENTO);
        factura.setIva(importes.iva());
        factura.setTotal(importes.total());
        factura.setEstado(EstadoFactura.GENERADA);
        return factura;
    }

    private FacturaResponse generar(UUID reservaId, FacturaRequest request, UUID actorId) {
        Reserva reserva = reservaRepository.buscarConBloqueo(reservaId)
                .orElseThrow(FacturaServiceImpl::reservaInexistente);
        if (reserva.getEstado() != EstadoReserva.FINALIZADA) {
            throw new ConflictoException("La reserva está " + reserva.getEstado()
                    + "; solo se factura una reserva FINALIZADA");
        }
        // La garantía es el índice uk_factura_reserva_vigente.
        if (facturaRepository.existsByReservaIdAndEstadoNotIn(reservaId, NO_VIGENTES)) {
            throw new ConflictoException("La reserva ya tiene una factura vigente");
        }
        var importes = CalculadoraEstadia.importes(List.of(reservaHabitacionRepository.sumarPrecios(reservaId)),
                reserva.getParametro().getPorcentajeIva());
        Factura factura = nuevaFactura(reserva, comprador(reserva, request, importes.total()), importes);

        // Al final, para que las demás emisiones esperen lo menos posible.
        facturaRepository.bloquearNumeracion(CLAVE_NUMERACION);
        factura.setNumero(siguienteNumero());
        factura.setFechaEmision(OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS));
        factura.setXmlFirmado(ComprobanteXml.generar(factura));
        Factura guardada = facturaRepository.saveAndFlush(factura);
        bitacora.registrar(actorId, AccionBitacora.CREAR, ENTIDAD, guardada.getId().toString());
        return aResponse(guardada, null);
    }

    /** @return nulo si es a consumidor final */
    private Cliente comprador(Reserva reserva, FacturaRequest request, BigDecimal total) {
        if (!Boolean.TRUE.equals(request.consumidorFinal())) {
            return request.clienteId() == null ? reserva.getCliente()
                    : clienteRepository.findById(request.clienteId())
                    .orElseThrow(() -> new ReglaNegocioException("El cliente no existe", "clienteId"));
        }
        if (request.clienteId() != null) {
            throw new ReglaNegocioException("Indique un cliente o consumidor final, no ambos", "consumidorFinal");
        }
        BigDecimal maximo = reserva.getParametro().getMaxConsumidorFinal();
        if (total.compareTo(maximo) > 0) {
            throw new ReglaNegocioException("El total (" + total + ") supera el máximo para consumidor final ("
                    + maximo + "). Identifique al cliente", "consumidorFinal");
        }
        return null;
    }

    /** Continúa desde el último número guardado: una emisión que falla no deja saltos. */
    private String siguienteNumero() {
        int ultimo = facturaRepository.buscarUltimoNumero(SERIE)
                .map(n -> Integer.parseInt(n.substring(SERIE.length()))).orElse(0);
        return SERIE + "%09d".formatted(ultimo + 1);
    }

    private FacturaResponse reactivar(UUID id, UUID actorId) {
        Factura factura = facturaRepository.buscarConBloqueo(id).orElseThrow(FacturaServiceImpl::inexistente);
        if (factura.getEstado() != EstadoFactura.ERROR_ENVIO) {
            throw new ConflictoException("La factura está " + factura.getEstado()
                    + "; solo se reenvía una factura en ERROR_ENVIO");
        }
        factura.setEstado(EstadoFactura.PENDIENTE_ENVIO);
        factura.setIntentosEnvio(0);
        bitacora.registrar(actorId, AccionBitacora.REENVIAR, ENTIDAD, id.toString());
        return aResponse(factura, null);
    }

    // ---------- Segunda transacción: enviar ----------

    /** La factura ya está guardada: un fallo aquí no llega a quien la emitió. */
    private FacturaResponse enviarAhora(FacturaResponse guardada, UUID actorId) {
        try {
            // Vacío solo si la tarea de reintentos se adelantó: se devuelve lo que haya guardado.
            return intentarEnvio(guardada.id(), guardada.intentosEnvio(), actorId)
                    .orElseGet(() -> facturaRepository.findById(guardada.id()).map(f -> aResponse(f, null))
                            .orElse(guardada));
        } catch (RuntimeException ex) {
            avisarEnvioNoRegistrado(guardada.id(), ex);
            return guardada;
        }
    }

    /**
     * Un intento de envío, con la factura bloqueada hasta guardar su resultado.
     *
     * @return vacío si otra ejecución ya tomó este intento
     */
    private Optional<FacturaResponse> intentarEnvio(UUID id, int intentos, UUID actorId) {
        return transaccion.execute(estado -> facturaRepository.tomarParaEnviar(id, intentos).map(factura -> {
            RespuestaSRI respuesta = llamarAlSri(factura);
            factura.setIntentosEnvio(intentos + 1);
            aplicar(factura, respuesta, actorId);
            return aResponse(factura, respuesta.motivo());
        }));
    }

    private RespuestaSRI llamarAlSri(Factura factura) {
        try {
            return pasarelaSri.enviar(factura.getXmlFirmado());
        } catch (RuntimeException ex) {
            // Sin el mensaje de la excepción: podría incluir el XML (RNF-07).
            LOG.warn("El SRI no respondió para la factura {}: {}", factura.getId(), ex.getClass().getSimpleName());
            return RespuestaSRI.sinRespuesta();
        }
    }

    /** La bitácora registra los cambios de estado; los demás intentos quedan en el contador. */
    private void aplicar(Factura factura, RespuestaSRI respuesta, UUID actorId) {
        EstadoFactura anterior = factura.getEstado();
        String accion = switch (respuesta.resultado()) {
            case AUTORIZADA -> {
                factura.setNumeroAutorizacion(respuesta.numeroAutorizacion());
                factura.setEstado(EstadoFactura.AUTORIZADA);
                yield AccionBitacora.AUTORIZAR;
            }
            case RECHAZADA -> {
                factura.setEstado(EstadoFactura.RECHAZADA);
                yield AccionBitacora.RECHAZAR;
            }
            case SIN_RESPUESTA -> {
                boolean agotada = factura.getIntentosEnvio() >= MAXIMO_INTENTOS;
                factura.setEstado(agotada ? EstadoFactura.ERROR_ENVIO : EstadoFactura.PENDIENTE_ENVIO);
                yield agotada ? AccionBitacora.AGOTAR_ENVIO : AccionBitacora.DEJAR_PENDIENTE_ENVIO;
            }
        };
        if (factura.getEstado() != anterior) {
            bitacora.registrar(actorId, accion, ENTIDAD, factura.getId().toString());
        }
    }

    private static void avisarEnvioNoRegistrado(UUID id, RuntimeException ex) {
        LOG.warn("No se registró el envío de la factura {}: {}", id, ex.getClass().getSimpleName());
    }

    private static RecursoNoEncontradoException inexistente() {
        return new RecursoNoEncontradoException("La factura no existe");
    }

    private static RecursoNoEncontradoException reservaInexistente() {
        return new RecursoNoEncontradoException("La reserva no existe");
    }

    private static FacturaResponse aResponse(Factura f, String motivoRechazo) {
        return new FacturaResponse(f.getId(), f.getReserva().getId(),
                f.getCliente() == null ? null : f.getCliente().getId(), f.getNumero(), f.getFechaEmision(),
                f.getSubtotal(), f.getDescuento(), f.getIva(), f.getTotal(), f.getEstado().name(),
                f.getNumeroAutorizacion(), f.getIntentosEnvio(), motivoRechazo);
    }
}
