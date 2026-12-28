package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.Habitacion;
import ec.edu.ups.sgrh.model.Tarifa;
import ec.edu.ups.sgrh.repository.HabitacionRepository;
import ec.edu.ups.sgrh.repository.ParametroHotelRepository;
import ec.edu.ups.sgrh.repository.TarifaRepository;
import ec.edu.ups.sgrh.response.DisponibilidadResponse;
import ec.edu.ups.sgrh.response.NochePrecioResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.SortedMap;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class DisponibilidadServiceImpl implements DisponibilidadService {

    private final HabitacionRepository habitacionRepository;
    private final TarifaRepository tarifaRepository;
    private final ParametroHotelRepository parametroHotelRepository;
    private final Clock clock;

    public DisponibilidadServiceImpl(HabitacionRepository habitacionRepository, TarifaRepository tarifaRepository,
                                     ParametroHotelRepository parametroHotelRepository, Clock clock) {
        this.habitacionRepository = habitacionRepository;
        this.tarifaRepository = tarifaRepository;
        this.parametroHotelRepository = parametroHotelRepository;
        this.clock = clock;
    }

    @Override
    @Transactional(readOnly = true)
    public List<DisponibilidadResponse> consultar(LocalDate llegada, LocalDate salida, int huespedes,
                                                  Pageable pageable) {
        CalculadoraEstadia.validarFechas(llegada, salida, LocalDate.now(clock), "llegada", "salida");
        BigDecimal porcentajeIva = parametroHotelRepository
                .findFirstByVigenteDesdeLessThanEqualOrderByVigenteDesdeDesc(OffsetDateTime.now(clock))
                .orElseThrow(() -> new ReglaNegocioException("No hay parámetros del hotel configurados"))
                .getPorcentajeIva();
        List<Habitacion> libres = habitacionRepository.buscarLibres(llegada, salida);
        Map<UUID, SortedMap<LocalDate, BigDecimal>> precios = preciosPorTipo(libres, llegada, salida);
        List<Habitacion> disponibles = libres.stream()
                .filter(h -> precios.containsKey(h.getTipo().getId())).toList();
        long capacidad = disponibles.stream().mapToLong(h -> h.getTipo().getCapacidadMaxima()).sum();
        if (capacidad < huespedes) {
            return List.of();
        }
        // Se pagina en memoria: el hotel tiene hasta 80 habitaciones y la capacidad se suma sobre todas.
        return disponibles.stream().skip(pageable.getOffset()).limit(pageable.getPageSize())
                .map(h -> aResponse(h, precios.get(h.getTipo().getId()), porcentajeIva)).toList();
    }

    /** Solo incluye los tipos con tarifa para todas las noches. */
    private Map<UUID, SortedMap<LocalDate, BigDecimal>> preciosPorTipo(List<Habitacion> habitaciones,
                                                                       LocalDate llegada, LocalDate salida) {
        Set<UUID> tipoIds = habitaciones.stream().map(h -> h.getTipo().getId()).collect(Collectors.toSet());
        Map<UUID, List<Tarifa>> tarifas = tarifaRepository.buscarParaEstadia(tipoIds, llegada, salida).stream()
                .collect(Collectors.groupingBy(t -> t.getTipo().getId()));
        Map<UUID, SortedMap<LocalDate, BigDecimal>> precios = new HashMap<>();
        tarifas.forEach((tipoId, delTipo) -> {
            var noches = CalculadoraEstadia.preciosPorNoche(delTipo, llegada, salida);
            if (CalculadoraEstadia.estaCompleta(noches, salida)) {
                precios.put(tipoId, noches);
            }
        });
        return precios;
    }

    private static DisponibilidadResponse aResponse(Habitacion h, SortedMap<LocalDate, BigDecimal> precios,
                                                    BigDecimal porcentajeIva) {
        var importes = CalculadoraEstadia.importes(precios.values(), porcentajeIva);
        List<NochePrecioResponse> noches = precios.entrySet().stream()
                .map(n -> new NochePrecioResponse(n.getKey(), n.getValue())).toList();
        return new DisponibilidadResponse(h.getId(), h.getNumero(), h.getPiso(), h.getTipo().getNombre(),
                h.getTipo().getCapacidadMaxima(), noches, importes.subtotal(), porcentajeIva, importes.iva(),
                importes.total());
    }
}
