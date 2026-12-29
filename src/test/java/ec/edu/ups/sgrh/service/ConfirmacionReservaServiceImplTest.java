package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.model.EstadoNotificacion;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.NotificacionCorreo;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.repository.NotificacionCorreoRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Único paso a CONFIRMADA: deja pendiente su correo (RF-13, RN-04). */
class ConfirmacionReservaServiceImplTest {

    private final NotificacionCorreoRepository notificaciones = mock(NotificacionCorreoRepository.class);
    private final RegistroBitacoraService bitacora = mock(RegistroBitacoraService.class);

    @Test
    void confirmaYGuardaUnaNotificacionPendienteSinIntentos() {
        UUID actor = UUID.randomUUID();
        UUID notificacionId = UUID.randomUUID();
        Reserva reserva = new Reserva();
        reserva.setId(UUID.randomUUID());
        reserva.setEstado(EstadoReserva.PENDIENTE);
        when(notificaciones.save(any())).thenAnswer(inv -> {
            NotificacionCorreo n = inv.getArgument(0);
            n.setId(notificacionId);
            return n;
        });

        new ConfirmacionReservaServiceImpl(notificaciones, bitacora).confirmar(reserva, actor);

        assertThat(reserva.getEstado()).isEqualTo(EstadoReserva.CONFIRMADA);
        ArgumentCaptor<NotificacionCorreo> captor = ArgumentCaptor.forClass(NotificacionCorreo.class);
        verify(notificaciones).save(captor.capture());
        assertThat(captor.getValue()).extracting(NotificacionCorreo::getReserva, NotificacionCorreo::getEstado,
                        NotificacionCorreo::getIntentos, NotificacionCorreo::getFechaEnvio)
                .containsExactly(reserva, EstadoNotificacion.PENDIENTE, 0, null);
        verify(bitacora).registrar(actor, AccionBitacora.CONFIRMAR, "Reserva", reserva.getId().toString());
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "NotificacionCorreo", notificacionId.toString());
        verifyNoMoreInteractions(bitacora);
    }

    /** La reserva y su notificación se guardan juntas: exige la transacción de quien confirma. */
    @Test
    void exigeUnaTransaccionYaAbierta() throws NoSuchMethodException {
        assertThat(ConfirmacionReservaServiceImpl.class.getMethod("confirmar", Reserva.class, UUID.class)
                .getAnnotation(Transactional.class).propagation()).isEqualTo(Propagation.MANDATORY);
    }
}
