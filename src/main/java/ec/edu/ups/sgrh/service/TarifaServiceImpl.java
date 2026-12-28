package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.Tarifa;
import ec.edu.ups.sgrh.model.TipoHabitacion;
import ec.edu.ups.sgrh.repository.TarifaRepository;
import ec.edu.ups.sgrh.repository.TipoHabitacionRepository;
import ec.edu.ups.sgrh.request.TarifaRequest;
import ec.edu.ups.sgrh.response.TarifaResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TarifaServiceImpl implements TarifaService {

    static final String ENTIDAD = "Tarifa";

    private final TarifaRepository tarifaRepository;
    private final TipoHabitacionRepository tipoHabitacionRepository;
    private final RegistroBitacoraService bitacora;

    public TarifaServiceImpl(TarifaRepository tarifaRepository,
                             TipoHabitacionRepository tipoHabitacionRepository,
                             RegistroBitacoraService bitacora) {
        this.tarifaRepository = tarifaRepository;
        this.tipoHabitacionRepository = tipoHabitacionRepository;
        this.bitacora = bitacora;
    }

    @Override
    @Transactional
    public TarifaResponse crear(TarifaRequest request, UUID actorId) {
        return guardar(new Tarifa(), request, AccionBitacora.CREAR, actorId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TarifaResponse> listar(UUID tipoId, Pageable pageable) {
        Pageable pagina = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by("tipo.nombre", "fechaInicio"));
        return tarifaRepository.buscar(tipoId, pagina).map(TarifaServiceImpl::aResponse).getContent();
    }

    @Override
    @Transactional(readOnly = true)
    public TarifaResponse obtener(UUID id) {
        return aResponse(buscar(id));
    }

    @Override
    @Transactional
    public TarifaResponse actualizar(UUID id, TarifaRequest request, UUID actorId) {
        return guardar(buscar(id), request, AccionBitacora.MODIFICAR, actorId);
    }

    private TarifaResponse guardar(Tarifa tarifa, TarifaRequest request, String accion, UUID actorId) {
        // Todo se valida antes de tocar la entidad, que puede estar gestionada por JPA.
        if (request.fechaFin().isBefore(request.fechaInicio())) {
            throw new ReglaNegocioException("La fecha de fin no puede ser anterior a la de inicio", "fechaFin");
        }
        TipoHabitacion tipo = buscarTipo(request.tipoId());
        verificarSinSuperposicion(tarifa.getId(), request);
        tarifa.setTipo(tipo);
        tarifa.setTemporada(request.temporada().strip());
        tarifa.setFechaInicio(request.fechaInicio());
        tarifa.setFechaFin(request.fechaFin());
        tarifa.setPrecioNoche(request.precioNoche().setScale(2));
        Tarifa guardada = tarifaRepository.save(tarifa);
        bitacora.registrar(actorId, accion, ENTIDAD, guardada.getId().toString());
        return aResponse(guardada);
    }

    /** Consulta informativa: la garantía es la restricción ex_tarifa_fechas, que también da 409. */
    private void verificarSinSuperposicion(UUID id, TarifaRequest request) {
        boolean superpuesta = tarifaRepository
                .buscarSuperpuestas(request.tipoId(), request.fechaInicio(), request.fechaFin()).stream()
                .anyMatch(otra -> !otra.equals(id));
        if (superpuesta) {
            throw new ConflictoException("Ya existe una tarifa de ese tipo de habitación en esas fechas",
                    "fechaInicio");
        }
    }

    private Tarifa buscar(UUID id) {
        return tarifaRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("La tarifa no existe"));
    }

    private TipoHabitacion buscarTipo(UUID tipoId) {
        return tipoHabitacionRepository.findById(tipoId)
                .orElseThrow(() -> new ReglaNegocioException("El tipo de habitación no existe", "tipoId"));
    }

    private static TarifaResponse aResponse(Tarifa t) {
        return new TarifaResponse(t.getId(), t.getTipo().getId(), t.getTemporada(), t.getFechaInicio(),
                t.getFechaFin(), t.getPrecioNoche());
    }
}
