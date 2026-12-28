package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.repository.HabitacionRepository;
import ec.edu.ups.sgrh.repository.HuespedRepository;
import ec.edu.ups.sgrh.repository.LineaAsientoRepository;
import ec.edu.ups.sgrh.repository.ReservaHabitacionRepository;
import ec.edu.ups.sgrh.request.AgrupacionOcupacion;
import ec.edu.ups.sgrh.response.HuespedRegistradoResponse;
import ec.edu.ups.sgrh.response.LibroDiarioResponse;
import ec.edu.ups.sgrh.response.LineaDiarioResponse;
import ec.edu.ups.sgrh.response.OcupacionPeriodoResponse;
import ec.edu.ups.sgrh.response.OcupacionResponse;
import ec.edu.ups.sgrh.response.RegistroHuespedesResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.YearMonth;
import java.time.temporal.ChronoUnit;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;

import static ec.edu.ups.sgrh.config.ClockConfig.ZONA_HOTEL;

@Service
@Transactional(readOnly = true)
public class ReporteServiceImpl implements ReporteService {

    static final int MAXIMO_DIAS = 366;
    private static final BigDecimal CERO = new BigDecimal("0.00");
    private static final BigDecimal CIEN = new BigDecimal("100");
    /** Estadías reales: una CONFIRMADA todavía no llega. */
    private static final Set<EstadoReserva> OCUPAN = EnumSet.of(EstadoReserva.EN_CURSO, EstadoReserva.FINALIZADA);

    private final LineaAsientoRepository lineaAsientoRepository;
    private final HuespedRepository huespedRepository;
    private final ReservaHabitacionRepository reservaHabitacionRepository;
    private final HabitacionRepository habitacionRepository;
    private final Clock clock;

    public ReporteServiceImpl(LineaAsientoRepository lineaAsientoRepository, HuespedRepository huespedRepository,
                              ReservaHabitacionRepository reservaHabitacionRepository,
                              HabitacionRepository habitacionRepository, Clock clock) {
        this.lineaAsientoRepository = lineaAsientoRepository;
        this.huespedRepository = huespedRepository;
        this.reservaHabitacionRepository = reservaHabitacionRepository;
        this.habitacionRepository = habitacionRepository;
        this.clock = clock;
    }

    @Override
    public LibroDiarioResponse libroDiario(LocalDate desde, LocalDate hasta) {
        validarRango(desde, hasta);
        List<LineaDiarioResponse> lineas = lineaAsientoRepository.buscarLibroDiario(desde, hasta).stream()
                .map(l -> new LineaDiarioResponse(l.getFecha(), l.getNumero(), l.getCuentaCodigo(),
                        l.getCuentaNombre(), l.getDetalle(), l.getDebe(), l.getHaber())).toList();
        return new LibroDiarioResponse(desde, hasta, lineas, sumar(lineas, LineaDiarioResponse::debe),
                sumar(lineas, LineaDiarioResponse::haber));
    }

    @Override
    public RegistroHuespedesResponse registroHuespedes(LocalDate desde, LocalDate hasta) {
        validarRango(desde, hasta);
        // El día es el del hotel: una entrada a las 23:00 ya es del día siguiente en UTC.
        List<HuespedRegistradoResponse> huespedes = huespedRepository
                .buscarRegistro(inicioDe(desde), inicioDe(hasta.plusDays(1))).stream()
                .map(h -> new HuespedRegistradoResponse(h.getTipoIdentificacion().name(), h.getIdentificacion(),
                        h.getNombres(), h.getNacionalidad(), h.getHabitacion(), enHotel(h.getEntrada()),
                        enHotel(h.getSalida()), h.getSalidaPrevista())).toList();
        return new RegistroHuespedesResponse(desde, hasta, huespedes, huespedes.size());
    }

    @Override
    public OcupacionResponse ocupacion(LocalDate desde, LocalDate hasta, AgrupacionOcupacion agrupacion) {
        validarRango(desde, hasta);
        if (hasta.isAfter(LocalDate.now(clock))) {
            throw new ReglaNegocioException("La fecha hasta no puede ser posterior a hoy", "hasta");
        }
        long habitaciones = habitacionRepository.count();
        Map<LocalDate, ReservaHabitacionRepository.OcupacionDiaria> porDia = reservaHabitacionRepository
                .sumarOcupacion(desde, hasta, OCUPAN, ZONA_HOTEL.getId()).stream()
                .collect(Collectors.toMap(ReservaHabitacionRepository.OcupacionDiaria::getFecha,
                        Function.identity()));
        Map<String, Suma> periodos = new LinkedHashMap<>();
        Suma total = Suma.VACIA;
        for (LocalDate dia = desde; !dia.isAfter(hasta); dia = dia.plusDays(1)) {
            var ocupadas = porDia.get(dia);
            Suma suma = ocupadas == null ? new Suma(0, habitaciones, CERO)
                    : new Suma(ocupadas.getNoches(), habitaciones, ocupadas.getIngreso());
            String periodo = agrupacion == AgrupacionOcupacion.MENSUAL ? YearMonth.from(dia).toString()
                    : dia.toString();
            periodos.merge(periodo, suma, Suma::mas);
            total = total.mas(suma);
        }
        return new OcupacionResponse(desde, hasta, agrupacion.name(), periodos.entrySet().stream()
                .map(p -> aResponse(p.getKey(), p.getValue())).toList(), aResponse(null, total));
    }

    /** Sumas de un periodo; los promedios se calculan al final, sobre ellas. */
    private record Suma(long ocupadas, long disponibles, BigDecimal ingreso) {

        static final Suma VACIA = new Suma(0, 0, CERO);

        Suma mas(Suma otra) {
            return new Suma(ocupadas + otra.ocupadas, disponibles + otra.disponibles, ingreso.add(otra.ingreso));
        }
    }

    private static OcupacionPeriodoResponse aResponse(String periodo, Suma s) {
        return new OcupacionPeriodoResponse(periodo, s.ocupadas(), s.disponibles(),
                CalculadoraEstadia.dividir(BigDecimal.valueOf(s.ocupadas()).multiply(CIEN), s.disponibles()),
                s.ingreso(), CalculadoraEstadia.dividir(s.ingreso(), s.ocupadas()),
                CalculadoraEstadia.dividir(s.ingreso(), s.disponibles()));
    }

    private static void validarRango(LocalDate desde, LocalDate hasta) {
        if (hasta.isBefore(desde)) {
            throw new ReglaNegocioException("La fecha hasta no puede ser anterior a la fecha desde", "hasta");
        }
        if (ChronoUnit.DAYS.between(desde, hasta) >= MAXIMO_DIAS) {
            throw new ReglaNegocioException("El rango no puede superar " + MAXIMO_DIAS + " días", "hasta");
        }
    }

    private static BigDecimal sumar(List<LineaDiarioResponse> lineas,
                                    Function<LineaDiarioResponse, BigDecimal> importe) {
        return lineas.stream().map(importe).reduce(CERO, BigDecimal::add);
    }

    private static OffsetDateTime inicioDe(LocalDate dia) {
        return dia.atStartOfDay(ZONA_HOTEL).toOffsetDateTime();
    }

    private static OffsetDateTime enHotel(OffsetDateTime instante) {
        return instante == null ? null : instante.atZoneSameInstant(ZONA_HOTEL).toOffsetDateTime();
    }
}
