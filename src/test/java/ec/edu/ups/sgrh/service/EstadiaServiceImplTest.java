package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.Alojamiento;
import ec.edu.ups.sgrh.model.EstadoHabitacion;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.Habitacion;
import ec.edu.ups.sgrh.model.Huesped;
import ec.edu.ups.sgrh.model.NocheReserva;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.ReservaHabitacion;
import ec.edu.ups.sgrh.model.TipoHabitacion;
import ec.edu.ups.sgrh.model.TipoIdentificacion;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.HabitacionRepository;
import ec.edu.ups.sgrh.repository.HuespedRepository;
import ec.edu.ups.sgrh.repository.PagoRepository;
import ec.edu.ups.sgrh.repository.ReservaHabitacionRepository;
import ec.edu.ups.sgrh.repository.ReservaRepository;
import ec.edu.ups.sgrh.repository.UsuarioRepository;
import ec.edu.ups.sgrh.request.CheckInHabitacionRequest;
import ec.edu.ups.sgrh.request.CheckInRequest;
import ec.edu.ups.sgrh.request.HuespedRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.InOrder;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static ec.edu.ups.sgrh.config.ClockConfig.ZONA_HOTEL;
import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

/** Reserva de dos habitaciones dobles, con un total de 115.00. */
class EstadiaServiceImplTest {

    /** 29/12 en UTC, pero todavía 28/12 en el hotel. */
    private static final Clock RELOJ =
            Clock.fixed(Instant.parse("2026-12-29T03:00:00Z"), ZoneId.of("America/Guayaquil"));
    private static final LocalDate HOY = LocalDate.of(2026, 12, 28);

    private final UUID actor = UUID.randomUUID();
    private final UUID reservaId = UUID.randomUUID();
    private final Reserva reserva = new Reserva();
    private final Usuario usuario = new Usuario();

    private final ReservaRepository reservas = mock(ReservaRepository.class);
    private final ReservaHabitacionRepository asignadas = mock(ReservaHabitacionRepository.class);
    private final HabitacionRepository habitaciones = mock(HabitacionRepository.class);
    private final HuespedRepository huespedes = mock(HuespedRepository.class);
    private final PagoRepository pagos = mock(PagoRepository.class);
    private final UsuarioRepository usuarios = mock(UsuarioRepository.class);
    private final RegistroBitacoraService bitacora = mock(RegistroBitacoraService.class);
    private EstadiaServiceImpl service = conReloj(RELOJ);

    private ReservaHabitacion rh1;
    private ReservaHabitacion rh2;

    private EstadiaServiceImpl conReloj(Clock reloj) {
        return new EstadiaServiceImpl(reservas, asignadas, habitaciones, huespedes, pagos, usuarios,
                mock(ReservaService.class), bitacora, reloj);
    }

    @BeforeEach
    void preparar() {
        ParametroHotel parametro = new ParametroHotel();
        parametro.setPorcentajeIva(new BigDecimal("15.00"));
        parametro.setHoraCheckOut(LocalTime.of(12, 0));
        reserva.setId(reservaId);
        reserva.setParametro(parametro);
        reserva.setEstado(EstadoReserva.CONFIRMADA);
        reserva.setFechaLlegada(HOY);
        reserva.setFechaSalida(HOY.plusDays(1));
        rh1 = asignar("101");
        rh2 = asignar("102");
        when(reservas.buscarConBloqueo(reservaId)).thenReturn(Optional.of(reserva));
        when(asignadas.buscarPorReservas(List.of(reservaId))).thenReturn(List.of(rh1, rh2));
        when(usuarios.getReferenceById(actor)).thenReturn(usuario);
        when(huespedes.save(any(Huesped.class))).thenAnswer(inv -> {
            Huesped h = inv.getArgument(0);
            h.setId(h.getId() == null ? UUID.randomUUID() : h.getId());
            return h;
        });
    }

    private ReservaHabitacion asignar(String numero) {
        TipoHabitacion doble = new TipoHabitacion();
        doble.setCapacidadMaxima(2);
        Habitacion h = new Habitacion();
        h.setId(UUID.randomUUID());
        h.setNumero(numero);
        h.setTipo(doble);
        h.setEstado(EstadoHabitacion.DISPONIBLE);
        ReservaHabitacion rh = reserva.agregarHabitacion(h);
        rh.agregarNoche(HOY, new BigDecimal("50.00"));
        return rh;
    }

    private static HuespedRequest huesped(String pasaporte, Boolean titular) {
        return new HuespedRequest(TipoIdentificacion.PASAPORTE, pasaporte, " Ana Privada ", "Ecuatoriana", titular);
    }

    private static CheckInHabitacionRequest en(ReservaHabitacion rh, HuespedRequest... huespedes) {
        return new CheckInHabitacionRequest(rh.getHabitacion().getId(), List.of(huespedes));
    }

    private void checkIn(CheckInHabitacionRequest... pedidas) {
        service.registrarCheckIn(reservaId, new CheckInRequest(List.of(pedidas)), actor);
    }

    @Test
    void checkInRegistraHuespedesYOcupaTodasLasHabitaciones() {
        Huesped conocido = new Huesped();
        conocido.setId(UUID.randomUUID());
        conocido.setTipoIdentificacion(TipoIdentificacion.PASAPORTE);
        conocido.setIdentificacion("AB1");
        conocido.setNombres("Anterior");
        conocido.setNacionalidad("x");
        when(huespedes.findByIdentificacionIn(anyCollection())).thenReturn(List.of(conocido));

        checkIn(en(rh1, huesped("ab1", true), huesped("AB2", null)), en(rh2, huesped("AB3", false)));

        assertEquals(EstadoReserva.EN_CURSO, reserva.getEstado());
        assertThat(reserva.getCheckIn()).hasToString("2026-12-28T22:00-05:00");
        for (ReservaHabitacion rh : List.of(rh1, rh2)) {
            assertEquals(EstadoHabitacion.OCUPADA, rh.getHabitacion().getEstado());
            assertTrue(rh.isActiva());
        }
        assertEquals(List.of(true, false), rh1.getAlojamientos().stream().map(Alojamiento::isEsTitular).toList());
        assertSame(conocido, rh1.getAlojamientos().getFirst().getHuesped());
        assertEquals("Ana Privada", conocido.getNombres());
        assertFalse(conocido.toString().contains("Privada"));
        assertFalse(huesped("AB1", true).toString().contains("Privada"));
        verify(bitacora).registrar(actor, AccionBitacora.MODIFICAR, "Huesped", conocido.getId().toString());
        verify(bitacora).registrar(actor, AccionBitacora.CHECK_IN, "Reserva", reservaId.toString());
        InOrder orden = inOrder(reservas, habitaciones, asignadas);
        orden.verify(reservas).buscarConBloqueo(reservaId);
        orden.verify(habitaciones).bloquearEnOrden(anyCollection());
        orden.verify(asignadas).buscarPorReservas(List.of(reservaId));
    }

    private void rechaza(String campo, CheckInHabitacionRequest... pedidas) {
        assertEquals(campo, assertThrows(ReglaNegocioException.class, () -> checkIn(pedidas)).getCampo());
        assertEquals(EstadoReserva.CONFIRMADA, reserva.getEstado());
        verifyNoInteractions(bitacora, huespedes);
    }

    @Test
    void checkInConHuespedesInvalidos() {
        HuespedRequest titular = huesped("AB1", true);
        rechaza("habitaciones", en(rh1, huesped("AB1", null)));
        rechaza("habitaciones", en(rh1, titular), en(rh2, huesped("AB2", true)));
        rechaza("habitaciones[0].huespedes", en(rh1, titular, huesped("AB2", null), huesped("AB3", null)));
        rechaza("habitaciones[1].huespedes[0].identificacion", en(rh1, titular), en(rh2, huesped("ab1", null)));
        rechaza("habitaciones[1].habitacionId", en(rh1, titular), en(rh1, huesped("AB2", null)));
        rechaza("habitaciones[0].habitacionId",
                new CheckInHabitacionRequest(UUID.randomUUID(), List.of(titular)));
        rechaza("habitaciones[0].huespedes[0].identificacion", en(rh1,
                new HuespedRequest(TipoIdentificacion.CEDULA, "0102030401", "x", "x", true)));
        rechaza("habitaciones[0].huespedes[0].tipoIdentificacion", en(rh1,
                new HuespedRequest(TipoIdentificacion.RUC, "0102030400001", "x", "x", true)));
    }

    /** Llegada el 28/12, de una sola noche, con check-out a las 12:00; la hora es la del hotel. */
    @ParameterizedTest
    @ValueSource(strings = {"2026-12-28T00:00:00", "2026-12-28T23:59:59", "2026-12-29T02:30:00",
            "2026-12-29T12:00:00"})
    void checkInDentroDeLaVentana(LocalDateTime hora) {
        service = conReloj(relojEn(hora));
        checkIn(en(rh1, huesped("AB1", true)));
        assertEquals(EstadoReserva.EN_CURSO, reserva.getEstado());
        assertEquals(hora.atOffset(ZoneOffset.ofHours(-5)), reserva.getCheckIn());
        assertEquals(List.of(HOY, HOY.plusDays(1)), List.of(reserva.getFechaLlegada(), reserva.getFechaSalida()));
        assertEquals(List.of(HOY), rh1.getNoches().stream().map(NocheReserva::getFecha).toList());
    }

    @ParameterizedTest
    @CsvSource({
            "2026-12-27T10:00:00, desde el 2026-12-28 a las 00:00",
            "2026-12-27T23:59:59, desde el 2026-12-28 a las 00:00",
            "2026-12-29T12:01:00, hasta el 2026-12-29 a las 12:00",
            "2026-12-30T02:00:00, hasta el 2026-12-29 a las 12:00"
    })
    void checkInFueraDeLaVentana(LocalDateTime hora, String plazo) {
        service = conReloj(relojEn(hora));
        assertTrue(assertThrows(ConflictoException.class, () -> checkIn(en(rh1, huesped("AB1", true))))
                .getMessage().endsWith(plazo));
        assertEquals(EstadoReserva.CONFIRMADA, reserva.getEstado());
        assertNull(reserva.getCheckIn());
        verifyNoInteractions(bitacora, huespedes);
    }

    /** El límite es el día siguiente a la llegada, no la fecha de salida, y usa la hora de la reserva. */
    @Test
    void elLimiteNoDependeDeLasNochesYUsaLosParametrosDeLaReserva() {
        reserva.setFechaSalida(HOY.plusDays(5));
        reserva.getParametro().setHoraCheckOut(LocalTime.of(10, 30));
        service = conReloj(relojEn(LocalDateTime.of(2026, 12, 29, 10, 31)));
        assertThrows(ConflictoException.class, () -> checkIn(en(rh1, huesped("AB1", true))));
        service = conReloj(relojEn(LocalDateTime.of(2026, 12, 29, 10, 30)));
        checkIn(en(rh1, huesped("AB1", true)));
        assertEquals(EstadoReserva.EN_CURSO, reserva.getEstado());
    }

    private static Clock relojEn(LocalDateTime hora) {
        return Clock.fixed(hora.atZone(ZONA_HOTEL).toInstant(), ZONA_HOTEL);
    }

    @ParameterizedTest
    @EnumSource(value = EstadoHabitacion.class, names = "DISPONIBLE", mode = EnumSource.Mode.EXCLUDE)
    void checkInExigeTodasLasHabitacionesDisponibles(EstadoHabitacion estado) {
        rh2.getHabitacion().setEstado(estado);
        assertThrows(ConflictoException.class, () -> checkIn(en(rh1, huesped("AB1", true))));
        assertEquals(EstadoHabitacion.DISPONIBLE, rh1.getHabitacion().getEstado());
        verifyNoInteractions(bitacora, huespedes);
    }

    @ParameterizedTest
    @EnumSource(EstadoReserva.class)
    void cadaOperacionExigeSuEstado(EstadoReserva estado) {
        reserva.setEstado(estado);
        if (estado != EstadoReserva.CONFIRMADA) {
            assertThrows(ConflictoException.class, () -> checkIn(en(rh1, huesped("AB1", true))));
        }
        if (estado != EstadoReserva.EN_CURSO) {
            assertThrows(ConflictoException.class, () -> service.registrarCheckOut(reservaId, true, actor));
        }
        assertEquals(estado, reserva.getEstado());
        assertThrows(RecursoNoEncontradoException.class,
                () -> service.registrarCheckOut(UUID.randomUUID(), false, actor));
    }

    private void enCurso(String pagado) {
        reserva.setEstado(EstadoReserva.EN_CURSO);
        when(pagos.sumarPorReserva(reservaId)).thenReturn(new BigDecimal(pagado));
    }

    private void verificarFinalizada() {
        assertEquals(EstadoReserva.FINALIZADA, reserva.getEstado());
        assertThat(reserva.getCheckOut()).hasToString("2026-12-28T22:00-05:00");
        for (ReservaHabitacion rh : List.of(rh1, rh2)) {
            assertEquals(EstadoHabitacion.EN_LIMPIEZA, rh.getHabitacion().getEstado());
            assertFalse(rh.isActiva());
        }
        verify(bitacora).registrar(actor, AccionBitacora.CHECK_OUT, "Reserva", reservaId.toString());
    }

    @Test
    void checkOutConSaldoCeroNoRegistraAutorizacion() {
        enCurso("115.00");
        service.registrarCheckOut(reservaId, true, actor);
        verificarFinalizada();
        assertNull(reserva.getAutorizadoPor());
    }

    @Test
    void checkOutConSaldoExigeAutorizacion() {
        enCurso("114.99");
        assertTrue(assertThrows(ConflictoException.class, () -> service.registrarCheckOut(reservaId, false, actor))
                .getMessage().contains("0.01"));
        assertEquals(EstadoReserva.EN_CURSO, reserva.getEstado());
        verifyNoInteractions(bitacora);

        service.registrarCheckOut(reservaId, true, actor);
        verificarFinalizada();
        assertSame(usuario, reserva.getAutorizadoPor());
    }

    private Huesped conocido(String nombres, String nacionalidad) {
        Huesped h = new Huesped();
        h.setId(UUID.randomUUID());
        h.setTipoIdentificacion(TipoIdentificacion.PASAPORTE);
        h.setIdentificacion("AB1");
        h.setNombres(nombres);
        h.setNacionalidad(nacionalidad);
        when(huespedes.findByIdentificacionIn(List.of("AB1"))).thenReturn(List.of(h));
        return h;
    }

    @Test
    void unHuespedConocidoSinCambiosNoSeGuardaNiDejaBitacoraPropia() {
        Huesped h = conocido("Ana Privada", "Ecuatoriana");
        checkIn(en(rh1, huesped("AB1", true)));
        assertThat(rh1.getAlojamientos()).singleElement().extracting(Alojamiento::getHuesped).isSameAs(h);
        verify(huespedes, never()).save(any());
        verify(bitacora).registrar(actor, AccionBitacora.CHECK_IN, "Reserva", reservaId.toString());
        verifyNoMoreInteractions(bitacora);
    }

    @Test
    void siSoloCambiaLaNacionalidadTambienSeActualiza() {
        Huesped h = conocido("Ana Privada", "Peruana");
        checkIn(en(rh1, huesped("AB1", true)));
        assertThat(h.getNacionalidad()).isEqualTo("Ecuatoriana");
        verify(huespedes).save(h);
        verify(bitacora).registrar(actor, AccionBitacora.MODIFICAR, "Huesped", h.getId().toString());
    }

    /** Con la reserva bloqueada, un pago simultáneo no cambia el saldo mientras se cierra. */
    @Test
    void checkOutBloqueaLaReservaYSusHabitacionesAntesDeCalcularElSaldo() {
        enCurso("115.00");
        service.registrarCheckOut(reservaId, false, actor);
        InOrder orden = inOrder(reservas, habitaciones, pagos, bitacora);
        orden.verify(reservas).buscarConBloqueo(reservaId);
        orden.verify(habitaciones).bloquearEnOrden(anyCollection());
        orden.verify(pagos).sumarPorReserva(reservaId);
        orden.verify(bitacora).registrar(actor, AccionBitacora.CHECK_OUT, "Reserva", reservaId.toString());
    }
}
