package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.MensajesError;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.EstadoHabitacion;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.Habitacion;
import ec.edu.ups.sgrh.model.NocheReserva;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.ReservaHabitacion;
import ec.edu.ups.sgrh.model.Tarifa;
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
import ec.edu.ups.sgrh.response.NochePrecioResponse;
import ec.edu.ups.sgrh.response.ReservaHabitacionResponse;
import ec.edu.ups.sgrh.response.ReservaResponse;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class ReservaServiceImpl implements ReservaService {

    static final String ENTIDAD = "Reserva";
    private static final String CAMPO_HABITACIONES = "habitacionIds";
    private static final String PREFIJO_CODIGO = "RES-";
    /** Sin 0, O, 1, I ni L, que se confunden al dictarlos. */
    private static final String ALFABETO_CODIGO = "23456789ABCDEFGHJKMNPQRSTUVWXYZ";
    private static final int LONGITUD_CODIGO = 8;
    /** Límites que equivalen a no filtrar por fecha. */
    private static final LocalDate SIN_DESDE = LocalDate.of(1900, 1, 1);
    private static final LocalDate SIN_HASTA = LocalDate.of(9999, 12, 31);

    private final ReservaRepository reservaRepository;
    private final ReservaHabitacionRepository reservaHabitacionRepository;
    private final HabitacionRepository habitacionRepository;
    private final TipoHabitacionRepository tipoHabitacionRepository;
    private final TarifaRepository tarifaRepository;
    private final ClienteRepository clienteRepository;
    private final UsuarioRepository usuarioRepository;
    private final ParametroHotelRepository parametroHotelRepository;
    private final PagoRepository pagoRepository;
    private final PagoService pagoService;
    private final RegistroBitacoraService bitacora;
    private final Clock clock;
    private final SecureRandom aleatorio = new SecureRandom();

    public ReservaServiceImpl(ReservaRepository reservaRepository,
                              ReservaHabitacionRepository reservaHabitacionRepository,
                              HabitacionRepository habitacionRepository,
                              TipoHabitacionRepository tipoHabitacionRepository,
                              TarifaRepository tarifaRepository,
                              ClienteRepository clienteRepository,
                              UsuarioRepository usuarioRepository,
                              ParametroHotelRepository parametroHotelRepository,
                              PagoRepository pagoRepository, PagoService pagoService,
                              RegistroBitacoraService bitacora, Clock clock) {
        this.reservaRepository = reservaRepository;
        this.reservaHabitacionRepository = reservaHabitacionRepository;
        this.habitacionRepository = habitacionRepository;
        this.tipoHabitacionRepository = tipoHabitacionRepository;
        this.tarifaRepository = tarifaRepository;
        this.clienteRepository = clienteRepository;
        this.usuarioRepository = usuarioRepository;
        this.parametroHotelRepository = parametroHotelRepository;
        this.pagoRepository = pagoRepository;
        this.pagoService = pagoService;
        this.bitacora = bitacora;
        this.clock = clock;
    }

    @Override
    @Transactional
    public ReservaResponse crear(ReservaRequest request, UUID actorId) {
        validarDatos(request);
        Cliente cliente = clienteRepository.findById(request.clienteId())
                .orElseThrow(() -> new ReglaNegocioException("El cliente no existe", "clienteId"));
        ParametroHotel parametro = parametroHotelRepository
                .findFirstByVigenteDesdeLessThanEqualOrderByVigenteDesdeDesc(OffsetDateTime.now(clock))
                .orElseThrow(() -> new ReglaNegocioException("No hay parámetros del hotel configurados"));
        Reserva reserva = guardar(request, cliente, parametro, actorId);
        bitacora.registrar(actorId, AccionBitacora.CREAR, ENTIDAD, reserva.getId().toString());
        BigDecimal pagado = registrarAnticipo(reserva, request.anticipo(), actorId);
        return aResponse(reserva, reserva.getHabitaciones(), pagado);
    }

    /** Solo aquí un bloqueo no obtenido significa que la habitación no está disponible. */
    private Reserva guardar(ReservaRequest request, Cliente cliente, ParametroHotel parametro, UUID actorId) {
        try {
            return ocuparHabitaciones(request, cliente, parametro, actorId);
        } catch (PessimisticLockingFailureException ex) {
            // PostgreSQL puede resolver dos reservas simultáneas con un interbloqueo (40P01) en lugar
            // de 23P01. Aquí significa lo mismo: otra operación se quedó con la habitación.
            throw noDisponible();
        }
    }

    private Reserva ocuparHabitaciones(ReservaRequest request, Cliente cliente, ParametroHotel parametro,
                                       UUID actorId) {
        List<Habitacion> habitaciones = bloquearHabitaciones(request.habitacionIds());
        validarCapacidad(request, habitaciones);
        verificarDisponibles(request, habitaciones);

        Reserva reserva = new Reserva();
        reserva.setCliente(cliente);
        reserva.setUsuario(usuarioRepository.getReferenceById(actorId));
        reserva.setParametro(parametro);
        reserva.setCodigo(generarCodigo());
        reserva.setFechaLlegada(request.fechaLlegada());
        reserva.setFechaSalida(request.fechaSalida());
        reserva.setAdultos(request.adultos());
        reserva.setNinos(request.ninos());
        reserva.setCanal(request.canal());
        reserva.setEstado(EstadoReserva.PENDIENTE);
        reserva.setObservaciones(request.observaciones() == null ? "" : request.observaciones().strip());
        asignarHabitaciones(reserva, habitaciones);

        // Se escribe ya, para que un choque con ex_sin_solape o un interbloqueo ocurra aquí dentro.
        return reservaRepository.saveAndFlush(reserva);
    }

    /**
     * Registra el anticipo en la misma transacción: si falla, tampoco se crea la reserva. Puede
     * dejarla CONFIRMADA (RN-04).
     *
     * @return lo pagado, cero si no hay anticipo
     */
    private BigDecimal registrarAnticipo(Reserva reserva, PagoRequest anticipo, UUID actorId) {
        if (anticipo == null) {
            return BigDecimal.ZERO;
        }
        try {
            return pagoService.registrar(reserva.getId(), anticipo, actorId).valor();
        } catch (ReglaNegocioException ex) {
            // El campo se nombra como en esta petición: anticipo.valor, anticipo.formaPago.
            throw new ReglaNegocioException(ex.getMessage(),
                    ex.getCampo() == null ? "anticipo" : "anticipo." + ex.getCampo());
        }
    }

    @Override
    @Transactional(readOnly = true)
    public ReservaResponse obtener(UUID id) {
        Reserva reserva = reservaRepository.buscarConParametros(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("La reserva no existe"));
        return aResponse(reserva, reservaHabitacionRepository.buscarPorReservas(List.of(id)),
                pagoRepository.sumarPorReserva(id));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReservaResponse> listar(LocalDate desde, LocalDate hasta, String estado, Pageable pageable) {
        if (desde != null && hasta != null && hasta.isBefore(desde)) {
            throw new ReglaNegocioException("La fecha hasta no puede ser anterior a la fecha desde", "hasta");
        }
        Pageable pagina = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by("fechaLlegada", "codigo"));
        List<Reserva> reservas = reservaRepository.buscar(desde == null ? SIN_DESDE : desde,
                hasta == null ? SIN_HASTA : hasta, estado == null ? null : EstadoReserva.valueOf(estado),
                pagina).getContent();
        List<UUID> ids = reservas.stream().map(Reserva::getId).toList();
        // Una consulta para las habitaciones y noches de toda la página, y otra para sus pagos.
        Map<UUID, List<ReservaHabitacion>> habitaciones = reservaHabitacionRepository
                .buscarPorReservas(ids).stream()
                .collect(Collectors.groupingBy(rh -> rh.getReserva().getId()));
        Map<UUID, BigDecimal> pagado = pagoRepository.sumarPorReservas(ids).stream()
                .collect(Collectors.toMap(PagoRepository.TotalPagado::getReservaId,
                        PagoRepository.TotalPagado::getValor));
        return reservas.stream().map(r -> aResponse(r, habitaciones.getOrDefault(r.getId(), List.of()),
                pagado.getOrDefault(r.getId(), BigDecimal.ZERO))).toList();
    }

    /** Reglas que no dependen de la base de datos. */
    private void validarDatos(ReservaRequest request) {
        CalculadoraEstadia.validarFechas(request.fechaLlegada(), request.fechaSalida(), LocalDate.now(clock),
                "fechaLlegada", "fechaSalida");
        if (request.adultos() < 1) {
            throw new ReglaNegocioException("La reserva debe tener al menos un adulto", "adultos");
        }
        if (new HashSet<>(request.habitacionIds()).size() < request.habitacionIds().size()) {
            throw new ReglaNegocioException("No se puede repetir una habitación", CAMPO_HABITACIONES);
        }
    }

    /** Desde aquí, otra reserva de las mismas habitaciones espera a que esta termine (RF-12). */
    private List<Habitacion> bloquearHabitaciones(List<UUID> ids) {
        List<Habitacion> habitaciones = habitacionRepository.bloquearEnOrden(ids);
        if (habitaciones.size() < ids.size()) {
            throw new ReglaNegocioException("Una de las habitaciones no existe", CAMPO_HABITACIONES);
        }
        // Carga los tipos en una consulta, para no pedirlos uno por uno.
        tipoHabitacionRepository.findAllById(tipoIds(habitaciones));
        return habitaciones;
    }

    /** RN-03: los huéspedes no superan la suma de capacidades. */
    private static void validarCapacidad(ReservaRequest request, List<Habitacion> habitaciones) {
        long huespedes = (long) request.adultos() + request.ninos();
        long capacidad = habitaciones.stream().mapToLong(h -> h.getTipo().getCapacidadMaxima()).sum();
        if (huespedes > capacidad) {
            throw new ReglaNegocioException(
                    "Los huéspedes superan la capacidad de las habitaciones (" + capacidad + ")");
        }
    }

    /** Consulta informativa: la garantía es la restricción ex_sin_solape (DA-01). */
    private void verificarDisponibles(ReservaRequest request, List<Habitacion> habitaciones) {
        boolean enMantenimiento = habitaciones.stream()
                .anyMatch(h -> h.getEstado() == EstadoHabitacion.MANTENIMIENTO);
        if (enMantenimiento || reservaHabitacionRepository.existeSuperpuesta(request.habitacionIds(),
                request.fechaLlegada(), request.fechaSalida())) {
            throw noDisponible();
        }
    }

    /** Crea una noche por fecha y copia el precio de su tarifa (RN-01, RN-05). */
    private void asignarHabitaciones(Reserva reserva, List<Habitacion> habitaciones) {
        LocalDate llegada = reserva.getFechaLlegada();
        LocalDate salida = reserva.getFechaSalida();
        Map<UUID, List<Tarifa>> tarifas = tarifaRepository
                .buscarParaEstadia(tipoIds(habitaciones), llegada, salida).stream()
                .collect(Collectors.groupingBy(t -> t.getTipo().getId()));
        for (Habitacion habitacion : habitaciones) {
            SortedMap<LocalDate, BigDecimal> precios = CalculadoraEstadia.preciosPorNoche(
                    tarifas.getOrDefault(habitacion.getTipo().getId(), List.of()), llegada, salida);
            if (!CalculadoraEstadia.estaCompleta(precios, salida)) {
                throw new ReglaNegocioException("La habitación " + habitacion.getNumero()
                        + " no tiene tarifa para la noche del " + llegada.plusDays(precios.size()),
                        CAMPO_HABITACIONES);
            }
            ReservaHabitacion asignada = reserva.agregarHabitacion(habitacion);
            precios.forEach(asignada::agregarNoche);
        }
    }

    /** RES- y 8 caracteres al azar: no revela cuántas reservas hay. La garantía es uk_reserva_codigo. */
    private String generarCodigo() {
        String codigo;
        do {
            codigo = PREFIJO_CODIGO + aleatorio.ints(LONGITUD_CODIGO, 0, ALFABETO_CODIGO.length())
                    .mapToObj(i -> String.valueOf(ALFABETO_CODIGO.charAt(i))).collect(Collectors.joining());
        } while (reservaRepository.existsByCodigo(codigo));
        return codigo;
    }

    private static Set<UUID> tipoIds(List<Habitacion> habitaciones) {
        return habitaciones.stream().map(h -> h.getTipo().getId()).collect(Collectors.toSet());
    }

    private static ConflictoException noDisponible() {
        return new ConflictoException(MensajesError.HABITACION_NO_DISPONIBLE, CAMPO_HABITACIONES);
    }

    /** El total y el saldo se calculan aquí; no se guardan. */
    private static ReservaResponse aResponse(Reserva r, Collection<ReservaHabitacion> asignadas,
                                             BigDecimal pagado) {
        BigDecimal porcentajeIva = r.getParametro().getPorcentajeIva();
        List<ReservaHabitacionResponse> habitaciones = asignadas.stream()
                .sorted(Comparator.comparing(rh -> rh.getHabitacion().getNumero()))
                .map(rh -> aResponse(rh, porcentajeIva)).toList();
        var importes = CalculadoraEstadia.importes(asignadas.stream().flatMap(rh -> rh.getNoches().stream())
                .map(NocheReserva::getPrecio).toList(), porcentajeIva);
        return new ReservaResponse(r.getId(), r.getCodigo(), r.getEstado().name(), r.getCliente().getId(),
                r.getFechaLlegada(), r.getFechaSalida(), r.getAdultos(), r.getNinos(), r.getCanal().name(),
                r.getObservaciones(), habitaciones, importes.subtotal(), porcentajeIva, importes.iva(),
                importes.total(), importes.total().subtract(pagado));
    }

    private static ReservaHabitacionResponse aResponse(ReservaHabitacion rh, BigDecimal porcentajeIva) {
        Habitacion h = rh.getHabitacion();
        List<NochePrecioResponse> noches = rh.getNoches().stream()
                .sorted(Comparator.comparing(NocheReserva::getFecha))
                .map(n -> new NochePrecioResponse(n.getFecha(), n.getPrecio())).toList();
        BigDecimal subtotal = CalculadoraEstadia.importes(
                rh.getNoches().stream().map(NocheReserva::getPrecio).toList(), porcentajeIva).subtotal();
        return new ReservaHabitacionResponse(h.getId(), h.getNumero(), h.getTipo().getNombre(), noches, subtotal);
    }
}
