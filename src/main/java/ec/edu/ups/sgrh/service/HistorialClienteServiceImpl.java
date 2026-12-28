package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.model.EstadoFactura;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.repository.ClienteRepository;
import ec.edu.ups.sgrh.repository.ReservaHabitacionRepository;
import ec.edu.ups.sgrh.repository.ReservaRepository;
import ec.edu.ups.sgrh.response.HistorialClienteResponse;
import ec.edu.ups.sgrh.response.HistorialReservaResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class HistorialClienteServiceImpl implements HistorialClienteService {

    private final ClienteRepository clienteRepository;
    private final ReservaRepository reservaRepository;
    private final ReservaHabitacionRepository reservaHabitacionRepository;

    public HistorialClienteServiceImpl(ClienteRepository clienteRepository, ReservaRepository reservaRepository,
                                       ReservaHabitacionRepository reservaHabitacionRepository) {
        this.clienteRepository = clienteRepository;
        this.reservaRepository = reservaRepository;
        this.reservaHabitacionRepository = reservaHabitacionRepository;
    }

    @Override
    @Transactional(readOnly = true)
    public HistorialClienteResponse obtener(UUID clienteId, Pageable pageable) {
        if (!clienteRepository.existsById(clienteId)) {
            throw new RecursoNoEncontradoException("El cliente no existe");
        }
        // El orden es fijo: se ignora el que venga en la petición.
        var pagina = reservaRepository.buscarHistorial(clienteId, EstadoFactura.AUTORIZADA,
                PageRequest.of(pageable.getPageNumber(), pageable.getPageSize()));
        Map<UUID, List<String>> numeros = numerosPorReserva(pagina);
        var totales = reservaRepository.sumarHistorial(clienteId, EstadoReserva.NO_SHOW, EstadoFactura.AUTORIZADA);
        return new HistorialClienteResponse(pagina.stream().map(r -> new HistorialReservaResponse(r.getCodigo(),
                r.getFechaLlegada(), r.getFechaSalida(), numeros.getOrDefault(r.getId(), List.of()),
                r.getEstado().name(), conCentavos(r.getFacturado()))).toList(),
                totales.getReservas(), totales.getEnEstado(), conCentavos(totales.getFacturado()));
    }

    private Map<UUID, List<String>> numerosPorReserva(List<ReservaRepository.ReservaFacturada> pagina) {
        if (pagina.isEmpty()) {
            return Map.of();
        }
        return reservaHabitacionRepository
                .buscarNumeros(pagina.stream().map(ReservaRepository.ReservaFacturada::getId).toList()).stream()
                .collect(Collectors.groupingBy(ReservaHabitacionRepository.NumeroAsignado::getReservaId,
                        Collectors.mapping(ReservaHabitacionRepository.NumeroAsignado::getNumero,
                                Collectors.toList())));
    }

    /** Sin facturas la base devuelve 0; se muestra 0.00. No redondea: los totales ya tienen 2 decimales. */
    private static BigDecimal conCentavos(BigDecimal valor) {
        return valor.setScale(2);
    }
}
