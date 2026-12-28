package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.EstadoHabitacion;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.Habitacion;
import ec.edu.ups.sgrh.model.Huesped;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.ReservaHabitacion;
import ec.edu.ups.sgrh.model.TipoIdentificacion;
import ec.edu.ups.sgrh.repository.HabitacionRepository;
import ec.edu.ups.sgrh.repository.HuespedRepository;
import ec.edu.ups.sgrh.repository.PagoRepository;
import ec.edu.ups.sgrh.repository.ReservaHabitacionRepository;
import ec.edu.ups.sgrh.repository.ReservaRepository;
import ec.edu.ups.sgrh.repository.UsuarioRepository;
import ec.edu.ups.sgrh.request.CheckInHabitacionRequest;
import ec.edu.ups.sgrh.request.CheckInRequest;
import ec.edu.ups.sgrh.request.HuespedRequest;
import ec.edu.ups.sgrh.response.ReservaResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static ec.edu.ups.sgrh.config.ClockConfig.ZONA_HOTEL;

@Service
public class EstadiaServiceImpl implements EstadiaService {

    static final String ENTIDAD_HUESPED = "Huesped";
    private static final String CAMPO_HABITACIONES = "habitaciones";

    private final ReservaRepository reservaRepository;
    private final ReservaHabitacionRepository reservaHabitacionRepository;
    private final HabitacionRepository habitacionRepository;
    private final HuespedRepository huespedRepository;
    private final PagoRepository pagoRepository;
    private final UsuarioRepository usuarioRepository;
    private final ReservaService reservaService;
    private final RegistroBitacoraService bitacora;
    private final Clock clock;

    public EstadiaServiceImpl(ReservaRepository reservaRepository,
                              ReservaHabitacionRepository reservaHabitacionRepository,
                              HabitacionRepository habitacionRepository,
                              HuespedRepository huespedRepository,
                              PagoRepository pagoRepository,
                              UsuarioRepository usuarioRepository,
                              ReservaService reservaService, RegistroBitacoraService bitacora, Clock clock) {
        this.reservaRepository = reservaRepository;
        this.reservaHabitacionRepository = reservaHabitacionRepository;
        this.habitacionRepository = habitacionRepository;
        this.huespedRepository = huespedRepository;
        this.pagoRepository = pagoRepository;
        this.usuarioRepository = usuarioRepository;
        this.reservaService = reservaService;
        this.bitacora = bitacora;
        this.clock = clock;
    }

    /** Un huésped ya validado y la habitación que se le asigna. */
    private record Asignacion(ReservaHabitacion habitacion, Clave clave, HuespedRequest datos) {
    }

    /** Lo que identifica a un huésped (UK compuesta de HUESPED). */
    private record Clave(TipoIdentificacion tipo, String identificacion) {
    }

    @Override
    @Transactional
    public ReservaResponse registrarCheckIn(UUID reservaId, CheckInRequest request, UUID actorId) {
        Reserva reserva = bloquear(reservaId, EstadoReserva.CONFIRMADA, "check-in");
        OffsetDateTime ahora = OffsetDateTime.now(clock);
        verificarVentanaDeCheckIn(reserva, ahora);
        List<ReservaHabitacion> asignadas = bloquearHabitaciones(reservaId);
        List<Asignacion> asignaciones = validarHuespedes(request, asignadas);
        for (ReservaHabitacion rh : asignadas) {
            if (rh.getHabitacion().getEstado() != EstadoHabitacion.DISPONIBLE) {
                throw new ConflictoException("La habitación " + rh.getHabitacion().getNumero() + " está "
                        + rh.getHabitacion().getEstado() + " y debe estar DISPONIBLE");
            }
        }
        Map<Clave, Huesped> huespedes = guardarHuespedes(asignaciones, actorId);
        asignaciones.forEach(a -> a.habitacion().agregarHuesped(huespedes.get(a.clave()),
                Boolean.TRUE.equals(a.datos().titular())));
        asignadas.forEach(rh -> rh.getHabitacion().setEstado(EstadoHabitacion.OCUPADA));
        reserva.setEstado(EstadoReserva.EN_CURSO);
        reserva.setCheckIn(ahora);
        bitacora.registrar(actorId, AccionBitacora.CHECK_IN, ReservaServiceImpl.ENTIDAD, reservaId.toString());
        return reservaService.obtener(reservaId);
    }

    @Override
    @Transactional
    public ReservaResponse registrarCheckOut(UUID reservaId, boolean autorizarSaldo, UUID actorId) {
        Reserva reserva = bloquear(reservaId, EstadoReserva.EN_CURSO, "check-out");
        List<ReservaHabitacion> asignadas = bloquearHabitaciones(reservaId);
        BigDecimal saldo = CalculadoraEstadia
                .importesDe(asignadas, reserva.getParametro().getPorcentajeIva()).total()
                .subtract(pagoRepository.sumarPorReserva(reservaId));
        if (saldo.signum() != 0) {
            if (!autorizarSaldo) {
                throw new ConflictoException("La reserva tiene un saldo pendiente de " + saldo
                        + "; debe pagarse o autorizarlo el Gerente");
            }
            reserva.setAutorizadoPor(usuarioRepository.getReferenceById(actorId));
        }
        for (ReservaHabitacion rh : asignadas) {
            rh.getHabitacion().setEstado(EstadoHabitacion.EN_LIMPIEZA);
            rh.setActiva(false);
        }
        reserva.setEstado(EstadoReserva.FINALIZADA);
        reserva.setCheckOut(OffsetDateTime.now(clock));
        bitacora.registrar(actorId, AccionBitacora.CHECK_OUT, ReservaServiceImpl.ENTIDAD, reservaId.toString());
        return reservaService.obtener(reservaId);
    }

    /** Desde las 00:00 de la llegada hasta el límite, ambos incluidos: admite a quien llega de madrugada. */
    private static void verificarVentanaDeCheckIn(Reserva reserva, OffsetDateTime ahora) {
        LocalDate llegada = reserva.getFechaLlegada();
        if (ahora.isBefore(llegada.atStartOfDay(ZONA_HOTEL).toOffsetDateTime())) {
            throw new ConflictoException("El check-in se puede hacer desde el " + llegada + " a las 00:00");
        }
        OffsetDateTime limite = CalculadoraEstadia.limiteCheckIn(reserva);
        if (ahora.isAfter(limite)) {
            throw new ConflictoException("El check-in se podía hacer hasta el " + limite.toLocalDate() + " a las "
                    + limite.toLocalTime());
        }
    }

    private Reserva bloquear(UUID reservaId, EstadoReserva requerido, String operacion) {
        Reserva reserva = reservaRepository.buscarConBloqueo(reservaId)
                .orElseThrow(() -> new RecursoNoEncontradoException("La reserva no existe"));
        if (reserva.getEstado() != requerido) {
            throw new ConflictoException("La reserva está " + reserva.getEstado() + "; el " + operacion
                    + " exige que esté " + requerido);
        }
        return reserva;
    }

    /** Primero bloquea y después lee, para trabajar con el estado actual de cada habitación. */
    private List<ReservaHabitacion> bloquearHabitaciones(UUID reservaId) {
        habitacionRepository.bloquearEnOrden(reservaHabitacionRepository.buscarHabitacionIds(reservaId));
        return reservaHabitacionRepository.buscarPorReservas(List.of(reservaId));
    }

    /** Habitaciones de la reserva sin repetir, capacidad, identificaciones y un solo titular. */
    private static List<Asignacion> validarHuespedes(CheckInRequest request, List<ReservaHabitacion> asignadas) {
        Map<UUID, ReservaHabitacion> pendientes = asignadas.stream()
                .collect(Collectors.toMap(rh -> rh.getHabitacion().getId(), Function.identity()));
        List<Asignacion> asignaciones = new ArrayList<>();
        Set<Clave> claves = new HashSet<>();
        for (int i = 0; i < request.habitaciones().size(); i++) {
            CheckInHabitacionRequest pedida = request.habitaciones().get(i);
            String campo = CAMPO_HABITACIONES + "[" + i + "]";
            ReservaHabitacion rh = pendientes.remove(pedida.habitacionId());
            if (rh == null) {
                throw new ReglaNegocioException("La habitación no es de la reserva o está repetida",
                        campo + ".habitacionId");
            }
            validarCapacidad(rh.getHabitacion(), pedida.huespedes().size(), campo);
            for (int k = 0; k < pedida.huespedes().size(); k++) {
                HuespedRequest datos = pedida.huespedes().get(k);
                Clave clave = validarIdentificacion(datos, campo + ".huespedes[" + k + "]");
                if (!claves.add(clave)) {
                    throw new ReglaNegocioException("El huésped está repetido",
                            campo + ".huespedes[" + k + "].identificacion");
                }
                asignaciones.add(new Asignacion(rh, clave, datos));
            }
        }
        if (asignaciones.stream().filter(a -> Boolean.TRUE.equals(a.datos().titular())).count() != 1) {
            throw new ReglaNegocioException("La reserva debe tener exactamente un huésped titular",
                    CAMPO_HABITACIONES);
        }
        return asignaciones;
    }

    private static void validarCapacidad(Habitacion habitacion, int huespedes, String campo) {
        int capacidad = habitacion.getTipo().getCapacidadMaxima();
        if (huespedes > capacidad) {
            throw new ReglaNegocioException("Los huéspedes superan la capacidad de la habitación "
                    + habitacion.getNumero() + " (" + capacidad + ")", campo + ".huespedes");
        }
    }

    private static Clave validarIdentificacion(HuespedRequest datos, String campo) {
        if (datos.tipoIdentificacion() == TipoIdentificacion.RUC) {
            throw new ReglaNegocioException("Un huésped se identifica con CEDULA o PASAPORTE",
                    campo + ".tipoIdentificacion");
        }
        return new Clave(datos.tipoIdentificacion(), ValidadorIdentificacion.validar(datos.tipoIdentificacion(),
                datos.identificacion(), campo + ".identificacion"));
    }

    /** Crea los huéspedes nuevos y actualiza los datos de los que ya existen. */
    private Map<Clave, Huesped> guardarHuespedes(List<Asignacion> asignaciones, UUID actorId) {
        Map<Clave, Huesped> huespedes = new HashMap<>();
        huespedRepository.findByIdentificacionIn(asignaciones.stream().map(a -> a.clave().identificacion()).toList())
                .forEach(h -> huespedes.put(new Clave(h.getTipoIdentificacion(), h.getIdentificacion()), h));
        for (Asignacion a : asignaciones) {
            Huesped huesped = huespedes.get(a.clave());
            boolean nuevo = huesped == null;
            if (nuevo) {
                huesped = new Huesped();
                huesped.setTipoIdentificacion(a.clave().tipo());
                huesped.setIdentificacion(a.clave().identificacion());
            }
            String nombres = a.datos().nombres().strip();
            String nacionalidad = a.datos().nacionalidad().strip();
            if (nuevo || !nombres.equals(huesped.getNombres()) || !nacionalidad.equals(huesped.getNacionalidad())) {
                huesped.setNombres(nombres);
                huesped.setNacionalidad(nacionalidad);
                huesped = huespedRepository.save(huesped);
                huespedes.put(a.clave(), huesped);
                bitacora.registrar(actorId, nuevo ? AccionBitacora.CREAR : AccionBitacora.MODIFICAR, ENTIDAD_HUESPED,
                        huesped.getId().toString());
            }
        }
        return huespedes;
    }
}
