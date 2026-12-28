package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.repository.ClienteRepository;
import ec.edu.ups.sgrh.request.ClienteRequest;
import ec.edu.ups.sgrh.response.ClienteResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class ClienteServiceImpl implements ClienteService {

    static final String ENTIDAD = "Cliente";

    private final ClienteRepository clienteRepository;
    private final RegistroBitacoraService bitacora;

    public ClienteServiceImpl(ClienteRepository clienteRepository, RegistroBitacoraService bitacora) {
        this.clienteRepository = clienteRepository;
        this.bitacora = bitacora;
    }

    @Override
    @Transactional
    public ClienteResponse crear(ClienteRequest request, UUID actorId) {
        String identificacion = identificacionValida(request);
        // Consulta informativa: ante altas simultáneas, la garantía es uk_cliente_identificacion (409).
        if (clienteRepository.existsByIdentificacion(identificacion)) {
            throw duplicado();
        }
        return guardar(new Cliente(), request, identificacion, AccionBitacora.CREAR, actorId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ClienteResponse> listar(String busqueda, Pageable pageable) {
        Pageable pagina = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by("nombresRazonSocial", "id"));
        Page<Cliente> clientes;
        if (busqueda == null || busqueda.isBlank()) {
            clientes = clienteRepository.findAll(pagina);
        } else {
            String texto = busqueda.strip();
            clientes = clienteRepository
                    .findByIdentificacionContainingIgnoreCaseOrNombresRazonSocialContainingIgnoreCase(
                            texto, texto, pagina);
        }
        return clientes.map(ClienteServiceImpl::aResponse).getContent();
    }

    @Override
    @Transactional(readOnly = true)
    public ClienteResponse obtener(UUID id) {
        return aResponse(buscar(id));
    }

    @Override
    @Transactional
    public ClienteResponse actualizar(UUID id, ClienteRequest request, UUID actorId) {
        Cliente cliente = buscar(id);
        String identificacion = identificacionValida(request);
        if (clienteRepository.existsByIdentificacionAndIdNot(identificacion, id)) {
            throw duplicado();
        }
        return guardar(cliente, request, identificacion, AccionBitacora.MODIFICAR, actorId);
    }

    private ClienteResponse guardar(Cliente cliente, ClienteRequest request, String identificacion, String accion,
                                    UUID actorId) {
        cliente.setTipoIdentificacion(request.tipoIdentificacion());
        cliente.setIdentificacion(identificacion);
        cliente.setNombresRazonSocial(request.nombresRazonSocial().strip());
        cliente.setNacionalidad(request.nacionalidad().strip());
        cliente.setTelefono(request.telefono().strip());
        cliente.setCorreo(request.correo().strip());
        cliente.setDireccion(request.direccion().strip());
        cliente.setConsentimiento(request.consentimiento());
        Cliente guardado = clienteRepository.save(cliente);
        bitacora.registrar(actorId, accion, ENTIDAD, guardado.getId().toString());
        return aResponse(guardado);
    }

    private Cliente buscar(UUID id) {
        return clienteRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("El cliente no existe"));
    }

    private static String identificacionValida(ClienteRequest request) {
        String identificacion = ValidadorIdentificacion.normalizar(request.tipoIdentificacion(),
                request.identificacion());
        if (!ValidadorIdentificacion.esValida(request.tipoIdentificacion(), identificacion)) {
            String mensaje = switch (request.tipoIdentificacion()) {
                case CEDULA -> "La cédula no es válida";
                case RUC -> "El RUC no es válido";
                case PASAPORTE -> "El pasaporte solo admite letras y números";
            };
            throw new ReglaNegocioException(mensaje, "identificacion");
        }
        return identificacion;
    }

    private static ConflictoException duplicado() {
        return new ConflictoException("Ya existe un cliente con esa identificación", "identificacion");
    }

    private static ClienteResponse aResponse(Cliente c) {
        return new ClienteResponse(c.getId(), c.getTipoIdentificacion().name(), c.getIdentificacion(),
                c.getNombresRazonSocial(), c.getNacionalidad(), c.getTelefono(), c.getCorreo(), c.getDireccion(),
                c.isConsentimiento());
    }
}
