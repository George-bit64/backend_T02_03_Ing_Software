package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.integration.MensajeCorreo;
import ec.edu.ups.sgrh.integration.PasarelaCorreo;
import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.EstadoNotificacion;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.Habitacion;
import ec.edu.ups.sgrh.model.NotificacionCorreo;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.TipoHabitacion;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.NotificacionCorreoRepository;
import ec.edu.ups.sgrh.repository.ReservaHabitacionRepository;
import ec.edu.ups.sgrh.repository.ReservaRepository;
import ec.edu.ups.sgrh.response.NotificacionCorreoResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.mail.MailSendException;
import org.springframework.transaction.PlatformTransactionManager;

import java.math.BigDecimal;
import java.net.ConnectException;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Envío, reintentos y reenvío del correo de confirmación (RF-13, DA-02). */
class NotificacionCorreoServiceImplTest {

    private static final Clock RELOJ =
            Clock.fixed(Instant.parse("2026-12-28T15:00:00.123456789Z"), ZoneId.of("America/Guayaquil"));
    private static final OffsetDateTime AHORA = OffsetDateTime.parse("2026-12-28T10:00:00.123456-05:00");
    private static final String CORREO = "ana.prueba@example.com";

    private final UUID actor = UUID.randomUUID();
    private final NotificacionCorreoRepository repo = mock(NotificacionCorreoRepository.class);
    private final ReservaRepository reservas = mock(ReservaRepository.class);
    private final ReservaHabitacionRepository asignadas = mock(ReservaHabitacionRepository.class);
    private final RegistroBitacoraService bitacora = mock(RegistroBitacoraService.class);
    private final PasarelaCorreo pasarela = mock(PasarelaCorreo.class);
    private final NotificacionCorreoServiceImpl service = new NotificacionCorreoServiceImpl(repo, reservas, asignadas,
            bitacora, pasarela, mock(PlatformTransactionManager.class), RELOJ);
    private final Reserva reserva = new Reserva();

    private record PorEnviar(UUID getId, int getIntentos) implements NotificacionCorreoRepository.PorEnviar {
    }

    @BeforeEach
    void preparar() {
        ParametroHotel parametro = new ParametroHotel();
        parametro.setNombreHotel("Hotel Andino");
        parametro.setPorcentajeIva(new BigDecimal("15.00"));
        parametro.setHoraCheckIn(LocalTime.of(14, 0));
        parametro.setHorasSinPenalidad(48);
        parametro.setPorcentajePenalidad(new BigDecimal("50.00"));
        Cliente cliente = new Cliente();
        cliente.setCorreo(CORREO);
        reserva.setId(UUID.randomUUID());
        reserva.setCodigo("RES-ABCD2345");
        reserva.setCliente(cliente);
        reserva.setParametro(parametro);
        reserva.setEstado(EstadoReserva.CONFIRMADA);
        reserva.setFechaLlegada(LocalDate.of(2027, 1, 10));
        reserva.setFechaSalida(LocalDate.of(2027, 1, 11));
        TipoHabitacion doble = new TipoHabitacion();
        doble.setNombre("Doble");
        Habitacion habitacion = new Habitacion();
        habitacion.setNumero("101");
        habitacion.setTipo(doble);
        reserva.agregarHabitacion(habitacion).agregarNoche(reserva.getFechaLlegada(), new BigDecimal("50.00"));
        when(asignadas.buscarPorReservas(List.of(reserva.getId()))).thenReturn(reserva.getHabitaciones());
    }

    private NotificacionCorreo notificacion(EstadoNotificacion estado, int intentos) {
        NotificacionCorreo n = new NotificacionCorreo();
        n.setId(UUID.randomUUID());
        n.setReserva(reserva);
        n.setEstado(estado);
        n.setIntentos(intentos);
        return n;
    }

    /** Las deja pendientes, en ese orden, y permite tomarlas. */
    private void pendientes(NotificacionCorreo... notificaciones) {
        when(repo.buscarPorEnviar(EstadoNotificacion.PENDIENTE)).thenReturn(Arrays.stream(notificaciones)
                .<NotificacionCorreoRepository.PorEnviar>map(n -> new PorEnviar(n.getId(), n.getIntentos())).toList());
        for (NotificacionCorreo n : notificaciones) {
            when(repo.tomarParaEnviar(n.getId(), n.getIntentos())).thenReturn(Optional.of(n));
        }
    }

    private void elServidorFalla() {
        doThrow(new MailSendException("550 rechazado <" + CORREO + ">", new ConnectException(CORREO)))
                .when(pasarela).enviar(any());
    }

    @Test
    void enviaElCorreoDeLaReservaYLoRegistraANombreDeSistema() {
        NotificacionCorreo n = notificacion(EstadoNotificacion.PENDIENTE, 0);
        pendientes(n);

        service.enviarPendientes();

        assertThat(n).extracting(NotificacionCorreo::getEstado, NotificacionCorreo::getIntentos,
                NotificacionCorreo::getFechaEnvio).containsExactly(EstadoNotificacion.ENVIADA, 1, AHORA);
        ArgumentCaptor<MensajeCorreo> captor = ArgumentCaptor.forClass(MensajeCorreo.class);
        // Primero se bloquea la fila: otra ejecución no envía el mismo correo a la vez.
        InOrder orden = inOrder(repo, pasarela, bitacora);
        orden.verify(repo).tomarParaEnviar(n.getId(), 0);
        orden.verify(pasarela).enviar(captor.capture());
        orden.verify(bitacora).registrar(Usuario.ID_SISTEMA, AccionBitacora.ENVIAR, "NotificacionCorreo",
                n.getId().toString());
        assertThat(captor.getValue().destinatario()).isEqualTo(CORREO);
        assertThat(captor.getValue().asunto()).contains("RES-ABCD2345", "Hotel Andino");
        assertThat(captor.getValue().texto()).contains("101 (Doble)", "USD 57.50");
    }

    /** Tras 60 intentos fallidos deja de reintentar; el intento 60 todavía puede salir bien. */
    @ParameterizedTest
    @CsvSource({
            "0,  true,  PENDIENTE, 1",
            "58, true,  PENDIENTE, 59",
            "59, true,  ERROR,     60",
            "59, false, ENVIADA,   60"
    })
    void seAgotaEnElIntento60(int previos, boolean falla, EstadoNotificacion esperado, int intentos) {
        NotificacionCorreo n = notificacion(EstadoNotificacion.PENDIENTE, previos);
        pendientes(n);
        if (falla) {
            elServidorFalla();
        }

        service.enviarPendientes();

        assertThat(n.getEstado()).isEqualTo(esperado);
        assertThat(n.getIntentos()).isEqualTo(intentos);
        assertThat(n.getFechaEnvio()).isEqualTo(falla ? null : AHORA);
        verify(bitacora, esperado == EstadoNotificacion.ERROR ? times(1) : never()).registrar(Usuario.ID_SISTEMA,
                AccionBitacora.AGOTAR_ENVIO, "NotificacionCorreo", n.getId().toString());
        // Un intento fallido que se repetirá no deja bitácora: queda en el contador.
        verify(bitacora, esperado == EstadoNotificacion.PENDIENTE ? never() : times(1))
                .registrar(any(), any(), any(), any());
    }

    /** RNF-07: el mensaje del servidor SMTP suele incluir la dirección del cliente. */
    @Test
    @ExtendWith(OutputCaptureExtension.class)
    void elLogDeUnFalloNoMuestraElCorreoDelCliente(CapturedOutput salida) {
        NotificacionCorreo n = notificacion(EstadoNotificacion.PENDIENTE, 0);
        pendientes(n);
        elServidorFalla();
        service.enviarPendientes();
        assertThat(salida).contains(n.getId().toString(), "MailSendException por ConnectException")
                .doesNotContain("ana.prueba");
    }

    @ParameterizedTest
    @EnumSource(EstadoReserva.class)
    void soloSeDescartaSiLaReservaSeCanceloOFueNoShow(EstadoReserva estado) {
        reserva.setEstado(estado);
        NotificacionCorreo n = notificacion(EstadoNotificacion.PENDIENTE, 3);
        pendientes(n);

        service.enviarPendientes();

        if (estado == EstadoReserva.CANCELADA || estado == EstadoReserva.NO_SHOW) {
            assertThat(n).extracting(NotificacionCorreo::getEstado, NotificacionCorreo::getIntentos,
                    NotificacionCorreo::getFechaEnvio).containsExactly(EstadoNotificacion.DESCARTADA, 3, null);
            verifyNoInteractions(pasarela);
            verify(bitacora).registrar(Usuario.ID_SISTEMA, AccionBitacora.DESCARTAR, "NotificacionCorreo",
                    n.getId().toString());
        } else {
            assertThat(n.getEstado()).isEqualTo(EstadoNotificacion.ENVIADA);
            verify(pasarela).enviar(any());
            verify(bitacora).registrar(Usuario.ID_SISTEMA, AccionBitacora.ENVIAR, "NotificacionCorreo",
                    n.getId().toString());
        }
        verifyNoMoreInteractions(bitacora);
    }

    @Test
    void siOtraEjecucionYaLaTomoNoSeEnviaDosVeces() {
        NotificacionCorreo n = notificacion(EstadoNotificacion.PENDIENTE, 0);
        pendientes(n);
        when(repo.tomarParaEnviar(n.getId(), 0)).thenReturn(Optional.empty());
        service.enviarPendientes();
        assertThat(n.getEstado()).isEqualTo(EstadoNotificacion.PENDIENTE);
        verifyNoInteractions(pasarela, bitacora);
    }

    @Test
    void unaNotificacionConErrorNoDetieneALasDemas() {
        NotificacionCorreo conError = notificacion(EstadoNotificacion.PENDIENTE, 0);
        NotificacionCorreo siguiente = notificacion(EstadoNotificacion.PENDIENTE, 0);
        pendientes(conError, siguiente);
        when(repo.tomarParaEnviar(conError.getId(), 0)).thenThrow(new CannotAcquireLockException("55P03"));

        service.enviarPendientes();

        assertThat(conError.getEstado()).isEqualTo(EstadoNotificacion.PENDIENTE);
        assertThat(siguiente.getEstado()).isEqualTo(EstadoNotificacion.ENVIADA);
        verify(pasarela).enviar(any());
    }

    // ---------- Consulta y reenvío manual ----------

    /** Solo la deja pendiente: quien la envía es la tarea. */
    @Test
    void reenviarDesdeErrorReiniciaLosIntentosYNoEnviaTodavia() {
        NotificacionCorreo n = notificacion(EstadoNotificacion.ERROR, 60);
        when(repo.buscarConBloqueo(n.getId())).thenReturn(Optional.of(n));
        assertThat(service.reenviar(n.getId(), actor)).isEqualTo(
                new NotificacionCorreoResponse(n.getId(), reserva.getId(), "PENDIENTE", 0, null));
        verify(bitacora).registrar(actor, AccionBitacora.REENVIAR, "NotificacionCorreo", n.getId().toString());
        verifyNoInteractions(pasarela);
    }

    @ParameterizedTest
    @EnumSource(value = EstadoNotificacion.class, names = "ERROR", mode = EnumSource.Mode.EXCLUDE)
    void enOtroEstadoNoSeReenvia(EstadoNotificacion estado) {
        NotificacionCorreo n = notificacion(estado, 7);
        when(repo.buscarConBloqueo(n.getId())).thenReturn(Optional.of(n));
        assertThatExceptionOfType(ConflictoException.class).isThrownBy(() -> service.reenviar(n.getId(), actor))
                .withMessageStartingWith("La notificación está " + estado);
        assertThat(n).extracting(NotificacionCorreo::getEstado, NotificacionCorreo::getIntentos)
                .containsExactly(estado, 7);
        verifyNoInteractions(bitacora);
    }

    @Test
    void listarDevuelveLasDeLaReservaConOrdenFijo() {
        NotificacionCorreo n = notificacion(EstadoNotificacion.ENVIADA, 2);
        n.setFechaEnvio(AHORA);
        when(reservas.existsById(reserva.getId())).thenReturn(true);
        when(repo.findByReservaId(reserva.getId(), PageRequest.of(1, 5, Sort.by("id"))))
                .thenReturn(new PageImpl<>(List.of(n)));
        assertThat(service.listar(reserva.getId(), PageRequest.of(1, 5, Sort.by("estado")))).containsExactly(
                new NotificacionCorreoResponse(n.getId(), reserva.getId(), "ENVIADA", 2, AHORA));
    }

    @Test
    void reservaONotificacionInexistenteNoSeEncuentra() {
        assertThatExceptionOfType(RecursoNoEncontradoException.class)
                .isThrownBy(() -> service.listar(UUID.randomUUID(), PageRequest.of(0, 5)))
                .withMessage("La reserva no existe");
        assertThatExceptionOfType(RecursoNoEncontradoException.class)
                .isThrownBy(() -> service.reenviar(UUID.randomUUID(), actor))
                .withMessage("La notificación no existe");
        verifyNoInteractions(bitacora);
    }
}
