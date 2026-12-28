package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.Pago;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.repository.PagoRepository;
import ec.edu.ups.sgrh.repository.ReservaHabitacionRepository;
import ec.edu.ups.sgrh.repository.ReservaRepository;
import ec.edu.ups.sgrh.repository.UsuarioRepository;
import ec.edu.ups.sgrh.request.PagoRequest;
import ec.edu.ups.sgrh.response.PagoResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class PagoServiceImpl implements PagoService {

    static final String ENTIDAD = "Pago";
    private static final Set<EstadoReserva> ESTADOS_QUE_ADMITEN_PAGOS =
            EnumSet.of(EstadoReserva.PENDIENTE, EstadoReserva.CONFIRMADA, EstadoReserva.EN_CURSO);

    private final PagoRepository pagoRepository;
    private final ReservaRepository reservaRepository;
    private final ReservaHabitacionRepository reservaHabitacionRepository;
    private final UsuarioRepository usuarioRepository;
    private final ContabilidadService contabilidad;
    private final RegistroBitacoraService bitacora;
    private final Clock clock;

    public PagoServiceImpl(PagoRepository pagoRepository, ReservaRepository reservaRepository,
                           ReservaHabitacionRepository reservaHabitacionRepository,
                           UsuarioRepository usuarioRepository, ContabilidadService contabilidad,
                           RegistroBitacoraService bitacora, Clock clock) {
        this.pagoRepository = pagoRepository;
        this.reservaRepository = reservaRepository;
        this.reservaHabitacionRepository = reservaHabitacionRepository;
        this.usuarioRepository = usuarioRepository;
        this.contabilidad = contabilidad;
        this.bitacora = bitacora;
        this.clock = clock;
    }

    @Override
    @Transactional
    public PagoResponse registrar(UUID reservaId, PagoRequest request, UUID actorId) {
        // Desde aquí, otro pago de la misma reserva espera: así la suma no puede superar el total.
        Reserva reserva = reservaRepository.buscarConBloqueo(reservaId)
                .orElseThrow(PagoServiceImpl::reservaInexistente);
        if (!ESTADOS_QUE_ADMITEN_PAGOS.contains(reserva.getEstado())) {
            throw new ConflictoException("La reserva está " + reserva.getEstado() + " y no admite pagos");
        }
        OffsetDateTime ahora = OffsetDateTime.now(clock);
        verificarPlazo(reserva, ahora);
        if (request.valor().signum() <= 0) {
            throw new ReglaNegocioException("El valor debe ser mayor que cero", "valor");
        }
        BigDecimal total = calcularTotal(reserva);
        BigDecimal pagado = pagoRepository.sumarPorReserva(reservaId).add(request.valor());
        if (pagado.compareTo(total) > 0) {
            throw new ReglaNegocioException("El valor supera el saldo de la reserva ("
                    + total.subtract(pagado).add(request.valor()) + ")", "valor");
        }

        Pago pago = new Pago();
        pago.setReserva(reserva);
        pago.setUsuario(usuarioRepository.getReferenceById(actorId));
        pago.setFormaPago(request.formaPago());
        pago.setValor(request.valor().setScale(2));
        pago.setFecha(ahora);
        pago.setReferencia(request.referencia() == null ? "" : request.referencia().strip());
        Pago guardado = pagoRepository.save(pago);
        contabilidad.registrarIngreso(guardado);
        bitacora.registrar(actorId, AccionBitacora.CREAR, ENTIDAD, guardado.getId().toString());
        confirmarSiAlcanzaAnticipo(reserva, total, pagado, actorId);
        return aResponse(guardado, total, total.subtract(pagado));
    }

    @Override
    @Transactional(readOnly = true)
    public List<PagoResponse> listar(UUID reservaId, Pageable pageable) {
        Reserva reserva = reservaRepository.buscarConParametros(reservaId)
                .orElseThrow(PagoServiceImpl::reservaInexistente);
        BigDecimal total = calcularTotal(reserva);
        BigDecimal saldo = total.subtract(pagoRepository.sumarPorReserva(reservaId));
        Pageable pagina = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("fecha", "id"));
        return pagoRepository.findByReservaId(reservaId, pagina).map(p -> aResponse(p, total, saldo)).getContent();
    }

    /** Sin check-in y con el plazo vencido no se cobra: el pago acabaría en un No-show (RF-16). */
    private static void verificarPlazo(Reserva reserva, OffsetDateTime ahora) {
        if (reserva.getEstado() != EstadoReserva.EN_CURSO
                && CalculadoraEstadia.plazoCheckInVencido(reserva, ahora)) {
            OffsetDateTime limite = CalculadoraEstadia.limiteCheckIn(reserva);
            throw new ConflictoException("El plazo de check-in venció el " + limite.toLocalDate() + " a las "
                    + limite.toLocalTime() + " y la reserva no admite pagos. Si sigue PENDIENTE, se pueden cambiar "
                    + "sus fechas antes de cobrar");
        }
    }

    /** RN-04: el mínimo usa los parámetros de esa reserva y el total con IVA. */
    private void confirmarSiAlcanzaAnticipo(Reserva reserva, BigDecimal total, BigDecimal pagado, UUID actorId) {
        BigDecimal minimo = CalculadoraEstadia.anticipoMinimo(total, reserva.getParametro());
        if (reserva.getEstado() == EstadoReserva.PENDIENTE && pagado.compareTo(minimo) >= 0) {
            reserva.setEstado(EstadoReserva.CONFIRMADA);
            bitacora.registrar(actorId, AccionBitacora.CONFIRMAR, ReservaServiceImpl.ENTIDAD,
                    reserva.getId().toString());
        }
    }

    private BigDecimal calcularTotal(Reserva reserva) {
        return CalculadoraEstadia.importes(List.of(reservaHabitacionRepository.sumarPrecios(reserva.getId())),
                reserva.getParametro().getPorcentajeIva()).total();
    }

    private static RecursoNoEncontradoException reservaInexistente() {
        return new RecursoNoEncontradoException("La reserva no existe");
    }

    private static PagoResponse aResponse(Pago p, BigDecimal total, BigDecimal saldo) {
        return new PagoResponse(p.getId(), p.getReserva().getId(), p.getUsuario().getId(), p.getFormaPago().name(),
                p.getValor(), p.getFecha(), p.getReferencia(), p.getReserva().getEstado().name(), total, saldo);
    }
}
