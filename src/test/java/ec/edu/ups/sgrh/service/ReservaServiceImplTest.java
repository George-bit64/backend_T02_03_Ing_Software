package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.CanalReserva;
import ec.edu.ups.sgrh.model.Cancelacion;
import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.EstadoHabitacion;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.FormaPago;
import ec.edu.ups.sgrh.model.Habitacion;
import ec.edu.ups.sgrh.model.NotificacionCorreo;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.Tarifa;
import ec.edu.ups.sgrh.model.TipoHabitacion;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.CancelacionRepository;
import ec.edu.ups.sgrh.repository.ClienteRepository;
import ec.edu.ups.sgrh.repository.HabitacionRepository;
import ec.edu.ups.sgrh.repository.NotificacionCorreoRepository;
import ec.edu.ups.sgrh.repository.PagoRepository;
import ec.edu.ups.sgrh.repository.ParametroHotelRepository;
import ec.edu.ups.sgrh.repository.ReservaHabitacionRepository;
import ec.edu.ups.sgrh.repository.ReservaRepository;
import ec.edu.ups.sgrh.repository.TarifaRepository;
import ec.edu.ups.sgrh.repository.TipoHabitacionRepository;
import ec.edu.ups.sgrh.repository.UsuarioRepository;
import ec.edu.ups.sgrh.request.CancelacionRequest;
import ec.edu.ups.sgrh.request.PagoRequest;
import ec.edu.ups.sgrh.request.ReservaActualizarRequest;
import ec.edu.ups.sgrh.request.ReservaRequest;
import ec.edu.ups.sgrh.response.CancelacionResponse;
import ec.edu.ups.sgrh.response.PagoResponse;
import ec.edu.ups.sgrh.response.ReservaResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.dao.CannotAcquireLockException;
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
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

class ReservaServiceImplTest {

    /** 29/12 en UTC, pero todavía 28/12 en el hotel. */
    private static final Clock RELOJ =
            Clock.fixed(Instant.parse("2026-12-29T03:00:00Z"), ZoneId.of("America/Guayaquil"));
    private static final LocalDate HOY = LocalDate.of(2026, 12, 28);

    private final UUID actor = UUID.randomUUID();
    private final UUID clienteId = UUID.randomUUID();

    private ReservaRepository repo;
    private ReservaHabitacionRepository asignadas;
    private HabitacionRepository habitaciones;
    private TarifaRepository tarifas;
    private ParametroHotelRepository parametros;
    private PagoRepository pagos;
    private PagoService pagoService;
    private final CancelacionRepository cancelaciones = mock(CancelacionRepository.class);
    private RegistroBitacoraService bitacora;
    private final NotificacionCorreoRepository notificaciones = mock(NotificacionCorreoRepository.class);
    private ReservaServiceImpl service;
    private Habitacion h1;
    private Habitacion h2;
    private final ParametroHotel parametro = new ParametroHotel();

    @BeforeEach
    void preparar() {
        repo = mock(ReservaRepository.class);
        asignadas = mock(ReservaHabitacionRepository.class);
        habitaciones = mock(HabitacionRepository.class);
        tarifas = mock(TarifaRepository.class);
        parametros = mock(ParametroHotelRepository.class);
        pagos = mock(PagoRepository.class);
        pagoService = mock(PagoService.class);
        bitacora = mock(RegistroBitacoraService.class);
        when(notificaciones.save(any())).thenAnswer(inv -> {
            NotificacionCorreo n = inv.getArgument(0);
            n.setId(UUID.randomUUID());
            return n;
        });
        ConfirmacionReservaService confirmacion = new ConfirmacionReservaServiceImpl(notificaciones, bitacora);
        ClienteRepository clientes = mock(ClienteRepository.class);
        service = new ReservaServiceImpl(repo, asignadas, habitaciones, mock(TipoHabitacionRepository.class), tarifas,
                clientes, mock(UsuarioRepository.class), parametros, pagos, pagoService, confirmacion, cancelaciones,
                bitacora, mock(PlatformTransactionManager.class), RELOJ);

        Cliente cliente = new Cliente();
        cliente.setId(clienteId);
        when(clientes.findById(clienteId)).thenReturn(Optional.of(cliente));
        parametro.setPorcentajeIva(new BigDecimal("15.00"));
        when(parametros.findFirstByVigenteDesdeLessThanEqualOrderByVigenteDesdeDesc(any()))
                .thenReturn(Optional.of(parametro));
        TipoHabitacion doble = new TipoHabitacion();
        doble.setId(UUID.randomUUID());
        doble.setNombre("Doble");
        doble.setCapacidadMaxima(2);
        h1 = habitacion("101", doble);
        h2 = habitacion("102", doble);
        when(habitaciones.bloquearEnOrden(anyCollection())).thenReturn(List.of(h1, h2));
        when(habitaciones.bloquearEnOrden(Set.of(h1.getId()))).thenReturn(List.of(h1));
        Tarifa tarifa = new Tarifa();
        tarifa.setTipo(doble);
        tarifa.setFechaInicio(LocalDate.of(2026, 1, 1));
        tarifa.setFechaFin(LocalDate.of(2027, 12, 31));
        tarifa.setPrecioNoche(new BigDecimal("50.00"));
        when(tarifas.buscarParaEstadia(anyCollection(), any(), any())).thenReturn(List.of(tarifa));
        when(repo.saveAndFlush(any(Reserva.class))).thenAnswer(inv -> {
            Reserva r = inv.getArgument(0);
            r.setId(UUID.randomUUID());
            return r;
        });
    }

    private static Habitacion habitacion(String numero, TipoHabitacion tipo) {
        Habitacion h = new Habitacion();
        h.setId(UUID.randomUUID());
        h.setNumero(numero);
        h.setTipo(tipo);
        h.setEstado(EstadoHabitacion.DISPONIBLE);
        return h;
    }

    private ReservaRequest request(List<UUID> ids, LocalDate llegada, LocalDate salida, int adultos, int ninos) {
        return new ReservaRequest(clienteId, ids, llegada, salida, adultos, ninos, CanalReserva.TELEFONO, null, null);
    }

    private ReservaRequest valida() {
        return request(List.of(h1.getId()), HOY, HOY.plusDays(2), 1, 1);
    }

    private void rechaza(ReservaRequest request, String campo) {
        assertEquals(campo,
                assertThrows(ReglaNegocioException.class, () -> service.crear(request, actor)).getCampo());
        verify(repo, never()).saveAndFlush(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void crearQuedaPendienteConUnaNochePorFechaYBitacora() {
        ReservaResponse r = service.crear(request(List.of(h2.getId(), h1.getId()), HOY, HOY.plusDays(2), 3, 1), actor);

        assertEquals("PENDIENTE", r.estado());
        assertTrue(r.codigo().matches("RES-[2-9A-HJKMNP-Z]{8}"), r.codigo());
        assertEquals("", r.observaciones());
        assertEquals(List.of("101", "102"), r.habitaciones().stream().map(h -> h.numero()).toList());
        assertEquals(List.of(HOY, HOY.plusDays(1)),
                r.habitaciones().getFirst().noches().stream().map(n -> n.fecha()).toList());
        assertEquals(new BigDecimal("100.00"), r.habitaciones().getFirst().subtotal());
        assertEquals(new BigDecimal("200.00"), r.subtotal());
        assertEquals(new BigDecimal("30.00"), r.iva());
        assertEquals(new BigDecimal("230.00"), r.total());
        assertEquals(r.total(), r.saldo());
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "Reserva", r.id().toString());

        ArgumentCaptor<Reserva> captor = ArgumentCaptor.forClass(Reserva.class);
        verify(repo).saveAndFlush(captor.capture());
        assertSame(parametro, captor.getValue().getParametro());
        assertTrue(captor.getValue().getHabitaciones().stream().allMatch(rh -> rh.isActiva()
                && rh.getFechaLlegada().equals(HOY) && rh.getFechaSalida().equals(HOY.plusDays(2))));
    }

    @Test
    void siElCodigoYaExisteGeneraOtro() {
        when(repo.existsByCodigo(anyString())).thenReturn(true, false);
        service.crear(valida(), actor);
        verify(repo, times(2)).existsByCodigo(anyString());
    }

    @Test
    void datosInvalidosIncumplenRegla() {
        List<UUID> una = List.of(h1.getId());
        rechaza(request(una, HOY.minusDays(1), HOY.plusDays(1), 1, 0), "fechaLlegada");
        rechaza(request(una, HOY, HOY, 1, 0), "fechaSalida");
        rechaza(request(una, HOY, HOY.plusDays(1), 0, 1), "adultos");
        rechaza(request(List.of(h1.getId(), h1.getId()), HOY, HOY.plusDays(1), 1, 0), "habitacionIds");
        rechaza(request(List.of(h1.getId(), h2.getId(), UUID.randomUUID()), HOY, HOY.plusDays(1), 1, 0),
                "habitacionIds");
        rechaza(new ReservaRequest(UUID.randomUUID(), una, HOY, HOY.plusDays(1), 1, 0, CanalReserva.CORREO, "", null),
                "clienteId");
        rechaza(request(una, HOY, HOY.plusDays(1), 2, 1), null);
        rechaza(request(una, HOY, HOY.plusDays(1), Integer.MAX_VALUE, Integer.MAX_VALUE), null);
        rechaza(request(una, LocalDate.of(2027, 12, 31), LocalDate.of(2028, 1, 2), 1, 0), "habitacionIds");
        when(parametros.findFirstByVigenteDesdeLessThanEqualOrderByVigenteDesdeDesc(any()))
                .thenReturn(Optional.empty());
        rechaza(valida(), null);
    }

    private void noDisponible() {
        ConflictoException ex = assertThrows(ConflictoException.class, () -> service.crear(valida(), actor));
        assertEquals("Habitación no disponible", ex.getMessage());
        assertEquals("habitacionIds", ex.getCampo());
        verifyNoInteractions(bitacora);
    }

    @Test
    void enMantenimientoOYaReservadaNoEstaDisponible() {
        when(asignadas.existeSuperpuesta(List.of(h1.getId()), HOY, HOY.plusDays(2))).thenReturn(true);
        noDisponible();
        when(asignadas.existeSuperpuesta(List.of(h1.getId()), HOY, HOY.plusDays(2))).thenReturn(false);
        h1.setEstado(EstadoHabitacion.MANTENIMIENTO);
        noDisponible();
    }

    @ParameterizedTest
    @EnumSource(value = EstadoHabitacion.class, names = {"OCUPADA", "EN_LIMPIEZA"})
    void ocupadaOEnLimpiezaSiSePuedeReservar(EstadoHabitacion estado) {
        h1.setEstado(estado);
        assertEquals("PENDIENTE", service.crear(valida(), actor).estado());
    }

    @Test
    void unInterbloqueoAlBloquearOAlGuardarEsNoDisponible() {
        when(repo.saveAndFlush(any())).thenThrow(new CannotAcquireLockException("40P01"));
        noDisponible();
        when(habitaciones.bloquearEnOrden(Set.of(h1.getId()))).thenThrow(new CannotAcquireLockException("40P01"));
        noDisponible();
    }

    @Test
    void listarSinFiltrosNoLimitaFechasYRechazaRangoInvertido() {
        PageRequest pagina = PageRequest.of(0, 5, Sort.by("fechaLlegada", "codigo"));
        when(repo.buscar(LocalDate.of(1900, 1, 1), LocalDate.of(9999, 12, 31), null, pagina))
                .thenReturn(new PageImpl<>(List.of()));
        when(repo.buscar(HOY, HOY, EstadoReserva.PENDIENTE, pagina)).thenReturn(new PageImpl<>(List.of()));

        assertTrue(service.listar(null, null, null, PageRequest.of(0, 5, Sort.by("otro"))).isEmpty());
        assertTrue(service.listar(HOY, HOY, "PENDIENTE", PageRequest.of(0, 5)).isEmpty());
        assertEquals("hasta", assertThrows(ReglaNegocioException.class,
                () -> service.listar(HOY, HOY.minusDays(1), null, PageRequest.of(0, 5))).getCampo());
        assertThrows(RecursoNoEncontradoException.class, () -> service.obtener(UUID.randomUUID()));
    }

    @Test
    void ningunToStringMuestraLasObservaciones() {
        ReservaRequest request = new ReservaRequest(clienteId, List.of(h1.getId()), HOY, HOY.plusDays(1), 1, 0,
                CanalReserva.WHATSAPP, "Dato privado", null);
        ReservaResponse response = service.crear(request, actor);
        assertEquals("Dato privado", response.observaciones());
        ArgumentCaptor<Reserva> captor = ArgumentCaptor.forClass(Reserva.class);
        verify(repo).saveAndFlush(captor.capture());
        for (Object o : List.of(request, response, captor.getValue())) {
            assertFalse(o.toString().contains("privado"));
        }
    }

    private ReservaRequest conAnticipo(PagoRequest anticipo) {
        return new ReservaRequest(clienteId, List.of(h1.getId()), HOY, HOY.plusDays(2), 1, 0,
                CanalReserva.TELEFONO, null, anticipo);
    }

    @Test
    void elAnticipoSeRestaDelSaldo() {
        PagoRequest anticipo = new PagoRequest(FormaPago.EFECTIVO, new BigDecimal("40.00"), null);
        when(pagoService.registrar(any(), any(), any())).thenReturn(new PagoResponse(null, null, actor, "EFECTIVO",
                new BigDecimal("40.00"), null, "", "CONFIRMADA", null, null));
        ReservaResponse r = service.crear(conAnticipo(anticipo), actor);
        verify(pagoService).registrar(r.id(), anticipo, actor);
        assertEquals(new BigDecimal("115.00"), r.total());
        assertEquals(new BigDecimal("75.00"), r.saldo());
    }

    @Test
    void losErroresDelAnticipoConservanSuMensaje() {
        PagoRequest anticipo = new PagoRequest(FormaPago.EFECTIVO, BigDecimal.ONE, null);
        when(pagoService.registrar(any(), any(), any()))
                .thenThrow(new ReglaNegocioException("mensaje", "valor"))
                .thenThrow(new ReglaNegocioException("mensaje"))
                .thenThrow(new CannotAcquireLockException("40P01"));
        for (String campo : List.of("anticipo.valor", "anticipo")) {
            ReglaNegocioException ex = assertThrows(ReglaNegocioException.class,
                    () -> service.crear(conAnticipo(anticipo), actor));
            assertEquals("mensaje", ex.getMessage());
            assertEquals(campo, ex.getCampo());
        }
        // Un interbloqueo del pago no es "Habitación no disponible".
        assertThrows(CannotAcquireLockException.class, () -> service.crear(conAnticipo(anticipo), actor));
    }

    // ---------- Modificar y cancelar ----------

    /** Reserva de h1 por dos noches: total 115.00 y anticipo mínimo 34.50. */
    private Reserva existente(EstadoReserva estado, String pagado) {
        parametro.setPorcentajeAnticipo(new BigDecimal("30.00"));
        parametro.setPorcentajePenalidad(new BigDecimal("50.00"));
        parametro.setHorasSinPenalidad(48);
        parametro.setHoraCheckIn(LocalTime.of(22, 0));
        Reserva r = new Reserva();
        r.setId(UUID.randomUUID());
        r.setCodigo("RES-ABCD2345");
        r.setCliente(new Cliente());
        r.setCanal(CanalReserva.TELEFONO);
        r.setObservaciones("");
        r.setParametro(parametro);
        r.setEstado(estado);
        r.setFechaLlegada(HOY.plusDays(2));
        r.setFechaSalida(HOY.plusDays(4));
        r.agregarHabitacion(h1).agregarNoche(HOY.plusDays(2), new BigDecimal("50.00"));
        when(repo.buscarConBloqueo(r.getId())).thenReturn(Optional.of(r));
        when(asignadas.buscarHabitacionIds(r.getId())).thenReturn(List.of(h1.getId()));
        when(pagos.sumarPorReserva(r.getId())).thenReturn(new BigDecimal(pagado));
        return r;
    }

    private ReservaActualizarRequest cambio(int noches) {
        return new ReservaActualizarRequest(List.of(h1.getId()), HOY, HOY.plusDays(noches), 2, 0);
    }

    @Test
    void modificarRecalculaTodasLasNoches() {
        Reserva r = existente(EstadoReserva.CONFIRMADA, "60.00");
        ReservaResponse res = service.modificar(r.getId(), cambio(3), actor);
        assertEquals(new BigDecimal("172.50"), res.total());
        assertEquals(new BigDecimal("112.50"), res.saldo());
        assertEquals(List.of(HOY, HOY.plusDays(1), HOY.plusDays(2)),
                res.habitaciones().getFirst().noches().stream().map(n -> n.fecha()).toList());
        assertNull(res.aviso());
        verify(bitacora).registrar(actor, AccionBitacora.MODIFICAR, "Reserva", r.getId().toString());
    }

    @Test
    void modificarBajoElAnticipoAvisaYNoCambiaElEstado() {
        Reserva r = existente(EstadoReserva.CONFIRMADA, "34.50");
        ReservaResponse res = service.modificar(r.getId(), cambio(3), actor);
        assertEquals("CONFIRMADA", res.estado());
        assertTrue(res.aviso().contains("51.75"), res.aviso());
        verifyNoInteractions(notificaciones);
    }

    @Test
    void modificarConfirmaUnaPendienteQueYaAlcanzaElAnticipo() {
        Reserva r = existente(EstadoReserva.PENDIENTE, "20.00");
        ReservaResponse res = service.modificar(r.getId(), cambio(1), actor);
        assertEquals("CONFIRMADA", res.estado());
        assertNull(res.aviso());
        verify(bitacora).registrar(actor, AccionBitacora.CONFIRMAR, "Reserva", r.getId().toString());
        verify(notificaciones).save(any());
    }

    @Test
    void sinPagosNoSeConfirmaAunqueElAnticipoSeaCero() {
        Reserva r = existente(EstadoReserva.PENDIENTE, "0");
        parametro.setPorcentajeAnticipo(BigDecimal.ZERO);
        assertEquals("PENDIENTE", service.modificar(r.getId(), cambio(1), actor).estado());
    }

    @Test
    void modificarRechazaTotalMenorQueLoPagadoYHabitacionOcupada() {
        Reserva r = existente(EstadoReserva.CONFIRMADA, "57.51");
        assertThrows(ReglaNegocioException.class, () -> service.modificar(r.getId(), cambio(1), actor));
        verifyNoInteractions(bitacora);

        Reserva otra = existente(EstadoReserva.CONFIRMADA, "0");
        when(asignadas.existeSuperpuestaEnOtra(otra.getId(), List.of(h1.getId()), HOY, HOY.plusDays(1)))
                .thenReturn(true);
        assertEquals("Habitación no disponible", assertThrows(ConflictoException.class,
                () -> service.modificar(otra.getId(), cambio(1), actor)).getMessage());
        verifyNoInteractions(bitacora);
    }

    @ParameterizedTest
    @CsvSource({
            // El check-in es dentro de 48 horas exactas: sin penalidad. Un minuto antes, con penalidad.
            "22:00, false, 0.00,  CANCELAR",
            "21:59, false, 17.26, CANCELAR",
            "21:59, true,  0.00,  CANCELAR_SIN_PENALIDAD"
    })
    void penalidadEnElLimiteDeHoras(LocalTime horaCheckIn, boolean sinPenalidad, BigDecimal penalidad,
                                    String accion) {
        Reserva r = existente(EstadoReserva.CONFIRMADA, "34.51");
        parametro.setHoraCheckIn(horaCheckIn);
        CancelacionRequest request = new CancelacionRequest(" Dato privado ", sinPenalidad);
        CancelacionResponse res = service.cancelar(r.getId(), request, actor);

        assertEquals(penalidad, res.valorPenalidad());
        assertEquals("Dato privado", res.motivo());
        assertEquals("CANCELADA", res.estado());
        assertEquals(EstadoReserva.CANCELADA, r.getEstado());
        assertFalse(r.getHabitaciones().getFirst().isActiva());
        verify(bitacora).registrar(actor, accion, "Reserva", r.getId().toString());
        ArgumentCaptor<Cancelacion> captor = ArgumentCaptor.forClass(Cancelacion.class);
        verify(cancelaciones).save(captor.capture());
        assertEquals(penalidad, captor.getValue().getValorPenalidad());
        for (Object o : List.of(request, res, captor.getValue())) {
            assertFalse(o.toString().contains("privado"));
        }
    }

    @ParameterizedTest
    @EnumSource(value = EstadoReserva.class, names = {"PENDIENTE", "CONFIRMADA"}, mode = EnumSource.Mode.EXCLUDE)
    void enOtrosEstadosNoSeModificaNiSeCancela(EstadoReserva estado) {
        Reserva r = existente(estado, "0");
        assertThrows(ConflictoException.class, () -> service.modificar(r.getId(), cambio(1), actor));
        assertThrows(ConflictoException.class,
                () -> service.cancelar(r.getId(), new CancelacionRequest("x", null), actor));
        assertEquals(estado, r.getEstado());
        verifyNoInteractions(bitacora, cancelaciones);
        assertThrows(RecursoNoEncontradoException.class,
                () -> service.modificar(UUID.randomUUID(), cambio(1), actor));
    }

    /** Entre la búsqueda y el bloqueo, otra transacción cambió la reserva. */
    @Test
    void elNoShowVuelveAComprobarEstadoYPlazoConLaReservaBloqueada() {
        parametro.setHoraCheckOut(LocalTime.of(12, 0));
        Reserva vencida = confirmada(HOY.minusDays(1));
        Reserva movida = confirmada(HOY.plusDays(1));
        Reserva iniciada = confirmada(HOY.minusDays(1));
        iniciada.setEstado(EstadoReserva.EN_CURSO);
        when(repo.buscarConLlegadaAnterior(EstadoReserva.CONFIRMADA, HOY)).thenReturn(List.of(vencida));
        for (Reserva actual : List.of(movida, iniciada)) {
            EstadoReserva antes = actual.getEstado();
            when(repo.buscarConBloqueo(vencida.getId())).thenReturn(Optional.of(actual));
            service.marcarNoShow();
            assertEquals(antes, actual.getEstado());
        }
        verifyNoInteractions(bitacora);
        when(repo.buscarConBloqueo(vencida.getId())).thenReturn(Optional.of(vencida));
        service.marcarNoShow();
        assertEquals(EstadoReserva.NO_SHOW, vencida.getEstado());
    }

    private Reserva confirmada(LocalDate llegada) {
        Reserva r = new Reserva();
        r.setId(UUID.randomUUID());
        r.setParametro(parametro);
        r.setEstado(EstadoReserva.CONFIRMADA);
        r.setFechaLlegada(llegada);
        r.setFechaSalida(llegada.plusDays(1));
        return r;
    }

    // ---------- Consultas, bloqueos y tarea del No-show ----------

    private record Pagado(UUID getReservaId, BigDecimal getValor) implements PagoRepository.TotalPagado {
    }

    @Test
    void obtenerCalculaElTotalYElSaldoYOrdenaLasHabitaciones() {
        Reserva r = existente(EstadoReserva.CONFIRMADA, "40.00");
        r.agregarHabitacion(h2).agregarNoche(HOY.plusDays(2), new BigDecimal("80.00"));
        when(repo.buscarConParametros(r.getId())).thenReturn(Optional.of(r));
        when(asignadas.buscarPorReservas(List.of(r.getId()))).thenReturn(r.getHabitaciones().reversed());

        ReservaResponse res = service.obtener(r.getId());

        assertThat(res).extracting(ReservaResponse::codigo, ReservaResponse::estado, ReservaResponse::subtotal,
                        ReservaResponse::iva, ReservaResponse::total, ReservaResponse::saldo, ReservaResponse::aviso)
                .containsExactly("RES-ABCD2345", "CONFIRMADA", new BigDecimal("130.00"), new BigDecimal("19.50"),
                        new BigDecimal("149.50"), new BigDecimal("109.50"), null);
        assertThat(res.habitaciones()).extracting(h -> h.numero(), h -> h.subtotal())
                .containsExactly(tuple("101", new BigDecimal("50.00")), tuple("102", new BigDecimal("80.00")));
    }

    /** Las habitaciones y los pagos se piden una vez para toda la página: cada uno va a su reserva. */
    @Test
    void listarAsignaACadaReservaSusHabitacionesYSusPagos() {
        Reserva conPago = existente(EstadoReserva.CONFIRMADA, "0");
        Reserva sinPago = existente(EstadoReserva.PENDIENTE, "0");
        sinPago.agregarHabitacion(h2).agregarNoche(HOY.plusDays(2), new BigDecimal("80.00"));
        List<UUID> ids = List.of(conPago.getId(), sinPago.getId());
        PageRequest pagina = PageRequest.of(0, 5, Sort.by("fechaLlegada", "codigo"));
        when(repo.buscar(HOY, LocalDate.of(9999, 12, 31), null, pagina))
                .thenReturn(new PageImpl<>(List.of(conPago, sinPago)));
        when(asignadas.buscarPorReservas(ids)).thenReturn(List.of(sinPago.getHabitaciones().getLast(),
                conPago.getHabitaciones().getFirst(), sinPago.getHabitaciones().getFirst()));
        when(pagos.sumarPorReservas(ids)).thenReturn(List.of(new Pagado(conPago.getId(), new BigDecimal("20.00"))));

        assertThat(service.listar(HOY, null, null, PageRequest.of(0, 5)))
                .extracting(ReservaResponse::id, res -> res.habitaciones().size(), ReservaResponse::total,
                        ReservaResponse::saldo)
                .containsExactly(
                        tuple(conPago.getId(), 1, new BigDecimal("57.50"), new BigDecimal("37.50")),
                        tuple(sinPago.getId(), 2, new BigDecimal("149.50"), new BigDecimal("149.50")));
    }

    /** RF-12: la disponibilidad se consulta con las habitaciones ya bloqueadas. */
    @Test
    void crearBloqueaLasHabitacionesAntesDeConsultarYGuardar() {
        service.crear(valida(), actor);
        InOrder orden = inOrder(habitaciones, asignadas, repo, bitacora);
        orden.verify(habitaciones).bloquearEnOrden(Set.of(h1.getId()));
        orden.verify(asignadas).existeSuperpuesta(List.of(h1.getId()), HOY, HOY.plusDays(2));
        orden.verify(repo).saveAndFlush(any(Reserva.class));
        orden.verify(bitacora).registrar(eq(actor), eq(AccionBitacora.CREAR), eq("Reserva"), anyString());
    }

    /** La reserva se bloquea antes que sus habitaciones, igual que en los pagos y el check-in. */
    @Test
    void cancelarBloqueaLaReservaLuegoSusHabitacionesYDespuesGuarda() {
        Reserva r = existente(EstadoReserva.CONFIRMADA, "0");
        service.cancelar(r.getId(), new CancelacionRequest("Motivo", null), actor);
        InOrder orden = inOrder(repo, habitaciones, pagos, cancelaciones);
        orden.verify(repo).buscarConBloqueo(r.getId());
        orden.verify(habitaciones).bloquearEnOrden(List.of(h1.getId()));
        orden.verify(pagos).sumarPorReserva(r.getId());
        orden.verify(cancelaciones).save(any(Cancelacion.class));
    }

    /** En la hora exacta todavía se admite el check-in: ni siquiera se bloquea la reserva. */
    @ParameterizedTest
    @CsvSource({"22:00, CONFIRMADA", "21:59, NO_SHOW"})
    void elNoShowSoloSeMarcaPasadaLaHoraLimite(LocalTime horaCheckOut, EstadoReserva esperado) {
        parametro.setHoraCheckOut(horaCheckOut);
        Reserva r = confirmada(HOY.minusDays(1));
        r.agregarHabitacion(h1);
        when(repo.buscarConLlegadaAnterior(EstadoReserva.CONFIRMADA, HOY)).thenReturn(List.of(r));
        when(repo.buscarConBloqueo(r.getId())).thenReturn(Optional.of(r));

        service.marcarNoShow();

        boolean vencida = esperado == EstadoReserva.NO_SHOW;
        assertThat(r.getEstado()).isEqualTo(esperado);
        assertThat(r.getHabitaciones().getFirst().isActiva()).isEqualTo(!vencida);
        verify(repo, vencida ? times(1) : never()).buscarConBloqueo(r.getId());
        verify(bitacora, vencida ? times(1) : never()).registrar(Usuario.ID_SISTEMA, AccionBitacora.NO_SHOW,
                "Reserva", r.getId().toString());
        // No genera penalidad ni toca el estado físico de la habitación.
        verifyNoInteractions(cancelaciones);
        assertThat(h1.getEstado()).isEqualTo(EstadoHabitacion.DISPONIBLE);
    }

    @Test
    void unaReservaConErrorNoDetieneElNoShowDeLasDemas() {
        parametro.setHoraCheckOut(LocalTime.of(12, 0));
        Reserva conError = confirmada(HOY.minusDays(2));
        Reserva siguiente = confirmada(HOY.minusDays(1));
        when(repo.buscarConLlegadaAnterior(EstadoReserva.CONFIRMADA, HOY)).thenReturn(List.of(conError, siguiente));
        when(repo.buscarConBloqueo(conError.getId())).thenThrow(new CannotAcquireLockException("55P03"));
        when(repo.buscarConBloqueo(siguiente.getId())).thenReturn(Optional.of(siguiente));

        service.marcarNoShow();

        assertThat(conError.getEstado()).isEqualTo(EstadoReserva.CONFIRMADA);
        assertThat(siguiente.getEstado()).isEqualTo(EstadoReserva.NO_SHOW);
        verify(bitacora).registrar(Usuario.ID_SISTEMA, AccionBitacora.NO_SHOW, "Reserva",
                siguiente.getId().toString());
        verifyNoMoreInteractions(bitacora);
    }
}
