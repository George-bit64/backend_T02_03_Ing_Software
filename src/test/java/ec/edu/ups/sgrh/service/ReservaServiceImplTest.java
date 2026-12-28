package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.CanalReserva;
import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.EstadoHabitacion;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.FormaPago;
import ec.edu.ups.sgrh.model.Habitacion;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.Tarifa;
import ec.edu.ups.sgrh.model.TipoHabitacion;
import ec.edu.ups.sgrh.repository.ClienteRepository;
import ec.edu.ups.sgrh.repository.HabitacionRepository;
import ec.edu.ups.sgrh.repository.PagoRepository;
import ec.edu.ups.sgrh.repository.ParametroHotelRepository;
import ec.edu.ups.sgrh.repository.ReservaHabitacionRepository;
import ec.edu.ups.sgrh.repository.ReservaRepository;
import ec.edu.ups.sgrh.repository.TarifaRepository;
import ec.edu.ups.sgrh.repository.TipoHabitacionRepository;
import ec.edu.ups.sgrh.repository.UsuarioRepository;
import ec.edu.ups.sgrh.request.PagoRequest;
import ec.edu.ups.sgrh.request.ReservaRequest;
import ec.edu.ups.sgrh.response.PagoResponse;
import ec.edu.ups.sgrh.response.ReservaResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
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
    private RegistroBitacoraService bitacora;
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
        ClienteRepository clientes = mock(ClienteRepository.class);
        service = new ReservaServiceImpl(repo, asignadas, habitaciones, mock(TipoHabitacionRepository.class), tarifas,
                clientes, mock(UsuarioRepository.class), parametros, pagos, pagoService, bitacora, RELOJ);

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
        when(habitaciones.bloquearEnOrden(List.of(h1.getId()))).thenReturn(List.of(h1));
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
        when(habitaciones.bloquearEnOrden(List.of(h1.getId()))).thenThrow(new CannotAcquireLockException("40P01"));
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
}
