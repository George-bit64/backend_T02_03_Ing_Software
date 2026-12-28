package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.model.EstadoNotificacion;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.NotificacionCorreo;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.repository.NotificacionCorreoRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

@Service
public class ConfirmacionReservaServiceImpl implements ConfirmacionReservaService {

    private final NotificacionCorreoRepository notificacionRepository;
    private final RegistroBitacoraService bitacora;

    public ConfirmacionReservaServiceImpl(NotificacionCorreoRepository notificacionRepository,
                                          RegistroBitacoraService bitacora) {
        this.notificacionRepository = notificacionRepository;
        this.bitacora = bitacora;
    }

    @Override
    @Transactional(propagation = Propagation.MANDATORY)
    public void confirmar(Reserva reserva, UUID actorId) {
        reserva.setEstado(EstadoReserva.CONFIRMADA);
        bitacora.registrar(actorId, AccionBitacora.CONFIRMAR, ReservaServiceImpl.ENTIDAD,
                reserva.getId().toString());

        NotificacionCorreo notificacion = new NotificacionCorreo();
        notificacion.setReserva(reserva);
        notificacion.setEstado(EstadoNotificacion.PENDIENTE);
        NotificacionCorreo guardada = notificacionRepository.save(notificacion);
        bitacora.registrar(actorId, AccionBitacora.CREAR, NotificacionCorreoServiceImpl.ENTIDAD,
                guardada.getId().toString());
    }
}
