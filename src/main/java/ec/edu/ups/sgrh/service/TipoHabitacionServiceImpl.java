package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.model.TipoHabitacion;
import ec.edu.ups.sgrh.repository.TipoHabitacionRepository;
import ec.edu.ups.sgrh.request.TipoHabitacionRequest;
import ec.edu.ups.sgrh.response.TipoHabitacionResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class TipoHabitacionServiceImpl implements TipoHabitacionService {

    static final String ENTIDAD = "TipoHabitacion";

    private final TipoHabitacionRepository tipoHabitacionRepository;
    private final RegistroBitacoraService bitacora;

    public TipoHabitacionServiceImpl(TipoHabitacionRepository tipoHabitacionRepository,
                                     RegistroBitacoraService bitacora) {
        this.tipoHabitacionRepository = tipoHabitacionRepository;
        this.bitacora = bitacora;
    }

    @Override
    @Transactional
    public TipoHabitacionResponse crear(TipoHabitacionRequest request, UUID actorId) {
        // Consulta informativa: ante altas simultáneas, la garantía es uk_tipo_habitacion_nombre (409).
        if (tipoHabitacionRepository.existsByNombreIgnoreCase(request.nombre().strip())) {
            throw duplicado();
        }
        return guardar(new TipoHabitacion(), request, AccionBitacora.CREAR, actorId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TipoHabitacionResponse> listar(Pageable pageable) {
        Pageable pagina = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("nombre"));
        return tipoHabitacionRepository.findAll(pagina).map(TipoHabitacionServiceImpl::aResponse).getContent();
    }

    @Override
    @Transactional(readOnly = true)
    public TipoHabitacionResponse obtener(UUID id) {
        return aResponse(buscar(id));
    }

    @Override
    @Transactional
    public TipoHabitacionResponse actualizar(UUID id, TipoHabitacionRequest request, UUID actorId) {
        TipoHabitacion tipo = buscar(id);
        if (tipoHabitacionRepository.existsByNombreIgnoreCaseAndIdNot(request.nombre().strip(), id)) {
            throw duplicado();
        }
        return guardar(tipo, request, AccionBitacora.MODIFICAR, actorId);
    }

    private TipoHabitacionResponse guardar(TipoHabitacion tipo, TipoHabitacionRequest request, String accion,
                                           UUID actorId) {
        tipo.setNombre(request.nombre().strip());
        tipo.setCapacidadMaxima(request.capacidadMaxima());
        tipo.setDescripcion(request.descripcion().strip());
        TipoHabitacion guardado = tipoHabitacionRepository.save(tipo);
        bitacora.registrar(actorId, accion, ENTIDAD, guardado.getId().toString());
        return aResponse(guardado);
    }

    private TipoHabitacion buscar(UUID id) {
        return tipoHabitacionRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("El tipo de habitación no existe"));
    }

    private static ConflictoException duplicado() {
        return new ConflictoException("Ya existe un tipo de habitación con ese nombre", "nombre");
    }

    private static TipoHabitacionResponse aResponse(TipoHabitacion t) {
        return new TipoHabitacionResponse(t.getId(), t.getNombre(), t.getCapacidadMaxima(), t.getDescripcion());
    }
}
