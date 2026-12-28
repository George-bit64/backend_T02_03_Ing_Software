package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.EstadoHabitacion;
import ec.edu.ups.sgrh.model.Habitacion;
import ec.edu.ups.sgrh.model.TipoHabitacion;
import ec.edu.ups.sgrh.repository.HabitacionRepository;
import ec.edu.ups.sgrh.repository.TipoHabitacionRepository;
import ec.edu.ups.sgrh.request.HabitacionRequest;
import ec.edu.ups.sgrh.response.HabitacionResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class HabitacionServiceImpl implements HabitacionService {

    static final String ENTIDAD = "Habitacion";

    private final HabitacionRepository habitacionRepository;
    private final TipoHabitacionRepository tipoHabitacionRepository;
    private final RegistroBitacoraService bitacora;

    public HabitacionServiceImpl(HabitacionRepository habitacionRepository,
                                 TipoHabitacionRepository tipoHabitacionRepository,
                                 RegistroBitacoraService bitacora) {
        this.habitacionRepository = habitacionRepository;
        this.tipoHabitacionRepository = tipoHabitacionRepository;
        this.bitacora = bitacora;
    }

    @Override
    @Transactional
    public HabitacionResponse crear(HabitacionRequest request, UUID actorId) {
        // Consulta informativa: ante altas simultáneas, la garantía es uk_habitacion_numero (409).
        if (habitacionRepository.existsByNumero(request.numero().strip())) {
            throw duplicado();
        }
        Habitacion habitacion = new Habitacion();
        habitacion.setEstado(EstadoHabitacion.DISPONIBLE);
        return guardar(habitacion, request, AccionBitacora.CREAR, actorId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<HabitacionResponse> listar(UUID tipoId, String estado, Pageable pageable) {
        Pageable pagina = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("piso", "numero"));
        EstadoHabitacion filtro = estado == null ? null : EstadoHabitacion.valueOf(estado);
        return habitacionRepository.buscar(tipoId, filtro, pagina).map(HabitacionServiceImpl::aResponse).getContent();
    }

    @Override
    @Transactional(readOnly = true)
    public HabitacionResponse obtener(UUID id) {
        return aResponse(buscar(id));
    }

    @Override
    @Transactional
    public HabitacionResponse actualizar(UUID id, HabitacionRequest request, UUID actorId) {
        Habitacion habitacion = buscar(id);
        if (habitacionRepository.existsByNumeroAndIdNot(request.numero().strip(), id)) {
            throw duplicado();
        }
        return guardar(habitacion, request, AccionBitacora.MODIFICAR, actorId);
    }

    @Override
    @Transactional
    public HabitacionResponse cambiarMantenimiento(UUID id, boolean mantenimiento, UUID actorId) {
        Habitacion habitacion = habitacionRepository.buscarConBloqueo(id)
                .orElseThrow(HabitacionServiceImpl::inexistente);
        EstadoHabitacion origen = mantenimiento ? EstadoHabitacion.DISPONIBLE : EstadoHabitacion.MANTENIMIENTO;
        if (habitacion.getEstado() != origen) {
            throw new ConflictoException(mantenimiento
                    ? "Solo una habitación DISPONIBLE puede pasar a MANTENIMIENTO"
                    : "La habitación no está en MANTENIMIENTO");
        }
        habitacion.setEstado(mantenimiento ? EstadoHabitacion.MANTENIMIENTO : EstadoHabitacion.DISPONIBLE);
        Habitacion guardada = habitacionRepository.save(habitacion);
        bitacora.registrar(actorId, mantenimiento ? AccionBitacora.INICIAR_MANTENIMIENTO
                : AccionBitacora.TERMINAR_MANTENIMIENTO, ENTIDAD, id.toString());
        return aResponse(guardada);
    }

    @Override
    @Transactional
    public HabitacionResponse terminarLimpieza(UUID id, UUID actorId) {
        Habitacion habitacion = habitacionRepository.buscarConBloqueo(id)
                .orElseThrow(HabitacionServiceImpl::inexistente);
        if (habitacion.getEstado() != EstadoHabitacion.EN_LIMPIEZA) {
            throw new ConflictoException("La habitación no está EN_LIMPIEZA");
        }
        habitacion.setEstado(EstadoHabitacion.DISPONIBLE);
        Habitacion guardada = habitacionRepository.save(habitacion);
        bitacora.registrar(actorId, AccionBitacora.TERMINAR_LIMPIEZA, ENTIDAD, id.toString());
        return aResponse(guardada);
    }

    /** No toca el estado: solo cambia por sus propias operaciones. */
    private HabitacionResponse guardar(Habitacion habitacion, HabitacionRequest request, String accion,
                                       UUID actorId) {
        habitacion.setTipo(buscarTipo(request.tipoId()));
        habitacion.setNumero(request.numero().strip());
        habitacion.setPiso(request.piso());
        Habitacion guardada = habitacionRepository.save(habitacion);
        bitacora.registrar(actorId, accion, ENTIDAD, guardada.getId().toString());
        return aResponse(guardada);
    }

    private Habitacion buscar(UUID id) {
        return habitacionRepository.findById(id).orElseThrow(HabitacionServiceImpl::inexistente);
    }

    private TipoHabitacion buscarTipo(UUID tipoId) {
        return tipoHabitacionRepository.findById(tipoId)
                .orElseThrow(() -> new ReglaNegocioException("El tipo de habitación no existe", "tipoId"));
    }

    private static RecursoNoEncontradoException inexistente() {
        return new RecursoNoEncontradoException("La habitación no existe");
    }

    private static ConflictoException duplicado() {
        return new ConflictoException("Ya existe una habitación con ese número", "numero");
    }

    private static HabitacionResponse aResponse(Habitacion h) {
        return new HabitacionResponse(h.getId(), h.getTipo().getId(), h.getNumero(), h.getPiso(),
                h.getEstado().name());
    }
}
