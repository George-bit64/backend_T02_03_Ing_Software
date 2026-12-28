package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.EstadoSolicitud;
import ec.edu.ups.sgrh.model.SolicitudDatos;
import ec.edu.ups.sgrh.repository.ClienteRepository;
import ec.edu.ups.sgrh.repository.SolicitudDatosRepository;
import ec.edu.ups.sgrh.request.SolicitudDatosRequest;
import ec.edu.ups.sgrh.response.SolicitudDatosResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class SolicitudDatosServiceImpl implements SolicitudDatosService {

    static final String ENTIDAD = "SolicitudDatos";

    private final SolicitudDatosRepository solicitudDatosRepository;
    private final ClienteRepository clienteRepository;
    private final RegistroBitacoraService bitacora;
    private final Clock clock;

    public SolicitudDatosServiceImpl(SolicitudDatosRepository solicitudDatosRepository,
                                     ClienteRepository clienteRepository, RegistroBitacoraService bitacora,
                                     Clock clock) {
        this.solicitudDatosRepository = solicitudDatosRepository;
        this.clienteRepository = clienteRepository;
        this.bitacora = bitacora;
        this.clock = clock;
    }

    @Override
    @Transactional
    public SolicitudDatosResponse registrar(UUID clienteId, SolicitudDatosRequest request, UUID actorId) {
        Cliente cliente = clienteRepository.findById(clienteId)
                .orElseThrow(SolicitudDatosServiceImpl::clienteInexistente);
        SolicitudDatos solicitud = new SolicitudDatos();
        solicitud.setCliente(cliente);
        solicitud.setTipo(request.tipo());
        solicitud.setFecha(LocalDate.now(clock));
        solicitud.setEstado(EstadoSolicitud.PENDIENTE);
        SolicitudDatos guardada = solicitudDatosRepository.save(solicitud);
        bitacora.registrar(actorId, AccionBitacora.CREAR, ENTIDAD, guardada.getId().toString());
        return aResponse(guardada, clienteId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<SolicitudDatosResponse> listar(UUID clienteId, Pageable pageable) {
        if (!clienteRepository.existsById(clienteId)) {
            throw clienteInexistente();
        }
        Pageable pagina = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by(Sort.Order.desc("fecha"), Sort.Order.asc("id")));
        return solicitudDatosRepository.findByClienteId(clienteId, pagina)
                .map(s -> aResponse(s, clienteId)).getContent();
    }

    @Override
    @Transactional
    public SolicitudDatosResponse atender(UUID clienteId, UUID id, UUID actorId) {
        SolicitudDatos solicitud = solicitudDatosRepository.findByIdAndClienteId(id, clienteId)
                .orElseThrow(() -> new RecursoNoEncontradoException("La solicitud no existe para ese cliente"));
        if (solicitud.getEstado() == EstadoSolicitud.ATENDIDA) {
            throw new ConflictoException("La solicitud ya fue atendida");
        }
        solicitud.setEstado(EstadoSolicitud.ATENDIDA);
        SolicitudDatos guardada = solicitudDatosRepository.save(solicitud);
        bitacora.registrar(actorId, AccionBitacora.MODIFICAR, ENTIDAD, id.toString());
        return aResponse(guardada, clienteId);
    }

    private static RecursoNoEncontradoException clienteInexistente() {
        return new RecursoNoEncontradoException("El cliente no existe");
    }

    private static SolicitudDatosResponse aResponse(SolicitudDatos s, UUID clienteId) {
        return new SolicitudDatosResponse(s.getId(), clienteId, s.getTipo().name(), s.getFecha(),
                s.getEstado().name());
    }
}
