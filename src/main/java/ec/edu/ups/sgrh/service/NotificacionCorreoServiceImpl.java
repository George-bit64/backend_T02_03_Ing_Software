package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.integration.PasarelaCorreo;
import ec.edu.ups.sgrh.model.EstadoNotificacion;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.NotificacionCorreo;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.NotificacionCorreoRepository;
import ec.edu.ups.sgrh.repository.ReservaHabitacionRepository;
import ec.edu.ups.sgrh.repository.ReservaRepository;
import ec.edu.ups.sgrh.response.NotificacionCorreoResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class NotificacionCorreoServiceImpl implements NotificacionCorreoService {

    static final String ENTIDAD = "NotificacionCorreo";
    static final int MAXIMO_INTENTOS = 60;

    private static final Logger LOG = LoggerFactory.getLogger(NotificacionCorreoServiceImpl.class);
    private static final Set<EstadoReserva> SIN_CONFIRMACION =
            EnumSet.of(EstadoReserva.CANCELADA, EstadoReserva.NO_SHOW);

    private final NotificacionCorreoRepository notificacionRepository;
    private final ReservaRepository reservaRepository;
    private final ReservaHabitacionRepository reservaHabitacionRepository;
    private final RegistroBitacoraService bitacora;
    private final PasarelaCorreo pasarelaCorreo;
    private final TransactionTemplate transaccion;
    private final Clock clock;

    public NotificacionCorreoServiceImpl(NotificacionCorreoRepository notificacionRepository,
                                         ReservaRepository reservaRepository,
                                         ReservaHabitacionRepository reservaHabitacionRepository,
                                         RegistroBitacoraService bitacora, PasarelaCorreo pasarelaCorreo,
                                         PlatformTransactionManager transacciones, Clock clock) {
        this.notificacionRepository = notificacionRepository;
        this.reservaRepository = reservaRepository;
        this.reservaHabitacionRepository = reservaHabitacionRepository;
        this.bitacora = bitacora;
        this.pasarelaCorreo = pasarelaCorreo;
        this.transaccion = new TransactionTemplate(transacciones);
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<NotificacionCorreoResponse> listar(UUID reservaId, Pageable pageable) {
        if (!reservaRepository.existsById(reservaId)) {
            throw new RecursoNoEncontradoException("La reserva no existe");
        }
        Pageable pagina = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("id"));
        return notificacionRepository.findByReservaId(reservaId, pagina)
                .map(NotificacionCorreoServiceImpl::aResponse).getContent();
    }

    @Override
    @Transactional
    public NotificacionCorreoResponse reenviar(UUID id, UUID actorId) {
        NotificacionCorreo notificacion = notificacionRepository.buscarConBloqueo(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("La notificación no existe"));
        if (notificacion.getEstado() != EstadoNotificacion.ERROR) {
            throw new ConflictoException("La notificación está " + notificacion.getEstado()
                    + "; solo se reenvía una notificación en ERROR");
        }
        notificacion.setEstado(EstadoNotificacion.PENDIENTE);
        notificacion.setIntentos(0);
        bitacora.registrar(actorId, AccionBitacora.REENVIAR, ENTIDAD, id.toString());
        return aResponse(notificacion);
    }

    @Override
    public void enviarPendientes() {
        for (NotificacionCorreoRepository.PorEnviar n
                : notificacionRepository.buscarPorEnviar(EstadoNotificacion.PENDIENTE)) {
            try {
                transaccion.executeWithoutResult(estado -> notificacionRepository
                        .tomarParaEnviar(n.getId(), n.getIntentos()).ifPresent(this::procesar));
            } catch (RuntimeException ex) {
                // Una notificación con problemas no detiene a las demás; se reintenta en la próxima ejecución.
                LOG.warn("No se registró el envío de la notificación {}: {}", n.getId(),
                        ex.getClass().getSimpleName());
            }
        }
    }

    /** La notificación sigue bloqueada hasta guardar el resultado: otra ejecución no la envía a la vez. */
    private void procesar(NotificacionCorreo notificacion) {
        if (SIN_CONFIRMACION.contains(notificacion.getReserva().getEstado())) {
            cambiarEstado(notificacion, EstadoNotificacion.DESCARTADA, AccionBitacora.DESCARTAR);
            return;
        }
        boolean enviada = enviar(notificacion);
        notificacion.setIntentos(notificacion.getIntentos() + 1);
        if (enviada) {
            notificacion.setFechaEnvio(OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS));
            cambiarEstado(notificacion, EstadoNotificacion.ENVIADA, AccionBitacora.ENVIAR);
        } else if (notificacion.getIntentos() >= MAXIMO_INTENTOS) {
            cambiarEstado(notificacion, EstadoNotificacion.ERROR, AccionBitacora.AGOTAR_ENVIO);
        }
    }

    private boolean enviar(NotificacionCorreo notificacion) {
        try {
            Reserva reserva = notificacion.getReserva();
            pasarelaCorreo.enviar(CorreoConfirmacion.generar(reserva,
                    reservaHabitacionRepository.buscarPorReservas(List.of(reserva.getId())),
                    OffsetDateTime.now(clock)));
            return true;
        } catch (RuntimeException ex) {
            // Solo los tipos: los mensajes de SMTP pueden incluir la dirección del cliente (RNF-07).
            LOG.warn("No se envió la notificación {}: {}{}", notificacion.getId(), ex.getClass().getSimpleName(),
                    ex.getCause() == null ? "" : " por " + ex.getCause().getClass().getSimpleName());
            return false;
        }
    }

    /** La bitácora registra los cambios de estado; los demás intentos quedan en el contador. */
    private void cambiarEstado(NotificacionCorreo notificacion, EstadoNotificacion estado, String accion) {
        notificacion.setEstado(estado);
        bitacora.registrar(Usuario.ID_SISTEMA, accion, ENTIDAD, notificacion.getId().toString());
    }

    private static NotificacionCorreoResponse aResponse(NotificacionCorreo n) {
        return new NotificacionCorreoResponse(n.getId(), n.getReserva().getId(), n.getEstado().name(),
                n.getIntentos(), n.getFechaEnvio());
    }
}
