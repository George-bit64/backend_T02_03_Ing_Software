package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.FormaPago;
import ec.edu.ups.sgrh.model.Pago;
import ec.edu.ups.sgrh.model.NotificacionCorreo;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.NotificacionCorreoRepository;
import ec.edu.ups.sgrh.repository.PagoRepository;
import ec.edu.ups.sgrh.repository.ReservaHabitacionRepository;
import ec.edu.ups.sgrh.repository.ReservaRepository;
import ec.edu.ups.sgrh.repository.UsuarioRepository;
import ec.edu.ups.sgrh.request.PagoRequest;
import ec.edu.ups.sgrh.response.PagoResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** El total de la reserva es 38.35 (33.35 más IVA) y su anticipo mínimo, 11.51. */
class PagoServiceImplTest {

    private static final Clock RELOJ =
            Clock.fixed(Instant.parse("2026-12-28T15:00:00Z"), ZoneId.of("America/Guayaquil"));

    private final UUID actor = UUID.randomUUID();
    private final UUID reservaId = UUID.randomUUID();
    private final Reserva reserva = new Reserva();

    private PagoRepository pagos;
    private ReservaRepository reservas;
    private ContabilidadService contabilidad;
    private RegistroBitacoraService bitacora;
    private final NotificacionCorreoRepository notificaciones = mock(NotificacionCorreoRepository.class);
    private PagoServiceImpl service;

    @BeforeEach
    void preparar() {
        pagos = mock(PagoRepository.class);
        reservas = mock(ReservaRepository.class);
        contabilidad = mock(ContabilidadService.class);
        bitacora = mock(RegistroBitacoraService.class);
        when(notificaciones.save(any())).thenAnswer(inv -> {
            NotificacionCorreo n = inv.getArgument(0);
            n.setId(UUID.randomUUID());
            return n;
        });
        ConfirmacionReservaService confirmacion = new ConfirmacionReservaServiceImpl(notificaciones, bitacora);
        ReservaHabitacionRepository habitaciones = mock(ReservaHabitacionRepository.class);
        UsuarioRepository usuarios = mock(UsuarioRepository.class);
        service = new PagoServiceImpl(pagos, reservas, habitaciones, usuarios, contabilidad, confirmacion, bitacora,
                RELOJ);

        ParametroHotel parametro = new ParametroHotel();
        parametro.setPorcentajeIva(new BigDecimal("15.00"));
        parametro.setPorcentajeAnticipo(new BigDecimal("30.00"));
        parametro.setHoraCheckOut(LocalTime.of(12, 0));
        reserva.setId(reservaId);
        reserva.setFechaLlegada(LocalDate.of(2026, 12, 28));
        reserva.setEstado(EstadoReserva.PENDIENTE);
        reserva.setParametro(parametro);
        Usuario usuario = new Usuario();
        usuario.setId(actor);
        when(usuarios.getReferenceById(actor)).thenReturn(usuario);
        when(reservas.buscarConBloqueo(reservaId)).thenReturn(Optional.of(reserva));
        when(habitaciones.sumarPrecios(reservaId)).thenReturn(new BigDecimal("33.35"));
        when(pagos.sumarPorReserva(reservaId)).thenReturn(BigDecimal.ZERO);
        when(pagos.save(any(Pago.class))).thenAnswer(inv -> {
            Pago p = inv.getArgument(0);
            p.setId(UUID.randomUUID());
            return p;
        });
    }

    private PagoResponse pagar(String valor) {
        return service.registrar(reservaId, new PagoRequest(FormaPago.EFECTIVO, new BigDecimal(valor), null), actor);
    }

    private void noGuardaNada() {
        verify(pagos, never()).save(any());
        verifyNoInteractions(contabilidad, bitacora);
    }

    @ParameterizedTest
    @CsvSource({
            "0,     11.50, PENDIENTE,  26.85",
            "0,     11.51, CONFIRMADA, 26.84",
            "11.50, 0.01,  CONFIRMADA, 26.84",
            "38.34, 0.01,  CONFIRMADA, 0.00"
    })
    void confirmaCuandoLoAcumuladoAlcanzaElAnticipo(BigDecimal previo, String valor, String estado,
                                                    BigDecimal saldo) {
        when(pagos.sumarPorReserva(reservaId)).thenReturn(previo);
        PagoResponse r = pagar(valor);
        assertEquals(estado, r.estadoReserva());
        assertEquals(saldo, r.saldoReserva());
        assertEquals(new BigDecimal("38.35"), r.totalReserva());
        assertEquals("", r.referencia());
        verify(contabilidad).registrarIngreso(any());
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "Pago", r.id().toString());
        verify(bitacora, "CONFIRMADA".equals(estado) ? times(1) : never())
                .registrar(actor, AccionBitacora.CONFIRMAR, "Reserva", reservaId.toString());
        verify(notificaciones, "CONFIRMADA".equals(estado) ? times(1) : never()).save(any());
    }

    @ParameterizedTest
    @EnumSource(value = EstadoReserva.class, names = {"CONFIRMADA", "EN_CURSO"})
    void enOtrosEstadosAdmitidosNoCambiaElEstado(EstadoReserva estado) {
        reserva.setEstado(estado);
        assertEquals(estado.name(), pagar("38.35").estadoReserva());
        verify(bitacora, never()).registrar(any(), eq(AccionBitacora.CONFIRMAR), any(), any());
        verifyNoInteractions(notificaciones);
    }

    @ParameterizedTest
    @EnumSource(value = EstadoReserva.class, names = {"CANCELADA", "NO_SHOW", "FINALIZADA"})
    void enEstadosFinalesNoSeAceptanPagos(EstadoReserva estado) {
        reserva.setEstado(estado);
        assertThrows(ConflictoException.class, () -> pagar("1"));
        noGuardaNada();
    }

    @Test
    void valorNoPositivoOMayorQueElSaldo() {
        when(pagos.sumarPorReserva(reservaId)).thenReturn(new BigDecimal("30.00"));
        for (String valor : List.of("0", "-5", "8.36")) {
            assertEquals("valor", assertThrows(ReglaNegocioException.class, () -> pagar(valor)).getCampo());
        }
        assertEquals("El valor supera el saldo de la reserva (8.35)",
                assertThrows(ReglaNegocioException.class, () -> pagar("8.36")).getMessage());
        noGuardaNada();
    }

    @Test
    void reservaInexistente() {
        UUID otra = UUID.randomUUID();
        assertThrows(RecursoNoEncontradoException.class, () -> service.registrar(otra,
                new PagoRequest(FormaPago.EFECTIVO, BigDecimal.ONE, null), actor));
        assertThrows(RecursoNoEncontradoException.class, () -> service.listar(otra, PageRequest.of(0, 5)));
    }

    @Test
    void listarUsaElSaldoActualYOrdenFijo() {
        Pago pago = new Pago();
        pago.setReserva(reserva);
        pago.setUsuario(new Usuario());
        pago.setFormaPago(FormaPago.TARJETA);
        pago.setValor(new BigDecimal("10.00"));
        pago.setReferencia("Dato privado");
        when(reservas.buscarConParametros(reservaId)).thenReturn(Optional.of(reserva));
        when(pagos.sumarPorReserva(reservaId)).thenReturn(new BigDecimal("30.00"));
        when(pagos.findByReservaId(reservaId, PageRequest.of(0, 5, Sort.by("fecha", "id"))))
                .thenReturn(new PageImpl<>(List.of(pago)));

        PagoResponse r = service.listar(reservaId, PageRequest.of(0, 5, Sort.by("otro"))).getFirst();
        assertEquals(new BigDecimal("8.35"), r.saldoReserva());
        assertEquals("Dato privado", r.referencia());
        for (Object o : List.of(pago, r, new PagoRequest(FormaPago.TARJETA, BigDecimal.ONE, "Dato privado"))) {
            assertFalse(o.toString().contains("privado"));
        }
    }

    /** El reloj marca las 10:00 del día siguiente a la llegada: la hora límite, con check-out a las 10:00. */
    private void conLimite(EstadoReserva estado, LocalTime horaCheckOut) {
        reserva.setEstado(estado);
        reserva.setFechaLlegada(LocalDate.of(2026, 12, 27));
        reserva.getParametro().setHoraCheckOut(horaCheckOut);
    }

    /** RF-16: el pago de una reserva vencida acabaría en un No-show. */
    @ParameterizedTest
    @EnumSource(value = EstadoReserva.class, names = {"PENDIENTE", "CONFIRMADA"})
    void conElPlazoDeCheckInVencidoNoSeCobra(EstadoReserva estado) {
        conLimite(estado, LocalTime.of(9, 59));
        assertThatExceptionOfType(ConflictoException.class).isThrownBy(() -> pagar("38.35"))
                .withMessageStartingWith("El plazo de check-in venció el 2026-12-28 a las 09:59");
        assertThat(reserva.getEstado()).isEqualTo(estado);
        noGuardaNada();
    }

    @Test
    void enLaHoraLimiteExactaTodaviaSeCobra() {
        conLimite(EstadoReserva.PENDIENTE, LocalTime.of(10, 0));
        assertThat(pagar("38.35").estadoReserva()).isEqualTo("CONFIRMADA");
    }

    @Test
    void unaReservaEnCursoNoTieneEseLimite() {
        conLimite(EstadoReserva.EN_CURSO, LocalTime.of(9, 59));
        assertThat(pagar("38.35").saldoReserva()).isEqualByComparingTo("0");
        verify(contabilidad).registrarIngreso(any(Pago.class));
    }

    /** RF-21: con la reserva bloqueada, dos pagos simultáneos no superan el total. */
    @Test
    void bloqueaLaReservaAntesDeSumarLosPagosYGuarda() {
        PagoResponse r = service.registrar(reservaId,
                new PagoRequest(FormaPago.TRANSFERENCIA, new BigDecimal("5.5"), " TR-1 "), actor);

        ArgumentCaptor<Pago> captor = ArgumentCaptor.forClass(Pago.class);
        InOrder orden = inOrder(reservas, pagos, contabilidad, bitacora);
        orden.verify(reservas).buscarConBloqueo(reservaId);
        orden.verify(pagos).sumarPorReserva(reservaId);
        orden.verify(pagos).save(captor.capture());
        orden.verify(contabilidad).registrarIngreso(captor.getValue());
        orden.verify(bitacora).registrar(actor, AccionBitacora.CREAR, "Pago", r.id().toString());
        assertThat(captor.getValue()).extracting(Pago::getReserva, Pago::getFormaPago, Pago::getValor,
                        Pago::getReferencia)
                .containsExactly(reserva, FormaPago.TRANSFERENCIA, new BigDecimal("5.50"), "TR-1");
        assertThat(captor.getValue().getFecha()).isEqualTo("2026-12-28T10:00:00-05:00");
    }

    /** RF-23, RF-25: sin asiento no hay pago; el error llega para deshacer la transacción. */
    @Test
    void siFallaElAsientoNoSeConfirmaLaReservaNiQuedaBitacora() {
        ReglaNegocioException error = new ReglaNegocioException("No hay regla contable", "formaPago");
        doThrow(error).when(contabilidad).registrarIngreso(any(Pago.class));
        assertThatExceptionOfType(ReglaNegocioException.class).isThrownBy(() -> pagar("38.35")).isSameAs(error);
        assertThat(reserva.getEstado()).isEqualTo(EstadoReserva.PENDIENTE);
        verifyNoInteractions(bitacora, notificaciones);
    }
}
