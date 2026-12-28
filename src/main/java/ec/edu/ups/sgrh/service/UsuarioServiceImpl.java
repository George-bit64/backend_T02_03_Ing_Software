package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.Perfil;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.UsuarioRepository;
import ec.edu.ups.sgrh.request.UsuarioActualizarRequest;
import ec.edu.ups.sgrh.request.UsuarioCrearRequest;
import ec.edu.ups.sgrh.response.UsuarioResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.UUID;

@Service
public class UsuarioServiceImpl implements UsuarioService {

    static final String ENTIDAD = "Usuario";
    /** Longitud mínima de la contraseña (RNF-04). */
    static final int LONGITUD_MINIMA_CLAVE = 8;

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final RegistroBitacoraService bitacora;

    public UsuarioServiceImpl(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder,
                              RegistroBitacoraService bitacora) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.bitacora = bitacora;
    }

    @Override
    @Transactional
    public UsuarioResponse crear(UsuarioCrearRequest request, UUID actorId) {
        validarClave(request.clave());
        String cedula = request.cedula().trim();
        String nombreUsuario = request.usuario().trim();
        if (usuarioRepository.existsByCedula(cedula)) {
            throw new ConflictoException("Ya existe un usuario con esa cédula", "cedula");
        }
        if (usuarioRepository.existsByUsuario(nombreUsuario)) {
            throw new ConflictoException("El nombre de usuario ya está en uso", "usuario");
        }
        Usuario usuario = new Usuario();
        usuario.setNombres(request.nombres().trim());
        usuario.setCedula(cedula);
        usuario.setCorreo(request.correo().trim());
        usuario.setUsuario(nombreUsuario);
        usuario.setClaveHash(passwordEncoder.encode(request.clave()));
        usuario.setPerfil(request.perfil());
        usuario.setActivo(true);
        usuario.setIntentosFallidos(0);
        Usuario guardado = usuarioRepository.save(usuario);
        bitacora.registrar(actorId, AccionBitacora.CREAR, ENTIDAD, guardado.getId().toString());
        return aResponse(guardado);
    }

    @Override
    @Transactional(readOnly = true)
    public List<UsuarioResponse> listar(Pageable pageable) {
        // Orden fijo por nombre de usuario: no se acepta el orden del cliente para no permitir
        // ordenar por columnas internas como clave_hash.
        Pageable pagina = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("usuario"));
        return usuarioRepository.findAll(pagina).map(UsuarioServiceImpl::aResponse).getContent();
    }

    @Override
    @Transactional(readOnly = true)
    public UsuarioResponse obtener(UUID id) {
        return aResponse(buscar(id));
    }

    @Override
    @Transactional
    public UsuarioResponse actualizar(UUID id, UsuarioActualizarRequest request, UUID actorId) {
        boolean dejaDeSerAdministrador = request.perfil() != Perfil.ADMINISTRADOR;
        if (dejaDeSerAdministrador) {
            bloquearAdministradores();
        }
        Usuario usuario = buscarModificable(id);
        if (dejaDeSerAdministrador) {
            verificarQueQuedeOtroAdministrador(usuario);
        }
        String cedula = request.cedula().trim();
        String nombreUsuario = request.usuario().trim();
        if (usuarioRepository.existsByCedulaAndIdNot(cedula, id)) {
            throw new ConflictoException("Ya existe un usuario con esa cédula", "cedula");
        }
        if (usuarioRepository.existsByUsuarioAndIdNot(nombreUsuario, id)) {
            throw new ConflictoException("El nombre de usuario ya está en uso", "usuario");
        }
        if (request.clave() != null) {
            validarClave(request.clave());
            usuario.setClaveHash(passwordEncoder.encode(request.clave()));
        }
        usuario.setNombres(request.nombres().trim());
        usuario.setCedula(cedula);
        usuario.setCorreo(request.correo().trim());
        usuario.setUsuario(nombreUsuario);
        usuario.setPerfil(request.perfil());
        Usuario guardado = usuarioRepository.save(usuario);
        bitacora.registrar(actorId, AccionBitacora.MODIFICAR, ENTIDAD, id.toString());
        return aResponse(guardado);
    }

    @Override
    @Transactional
    public UsuarioResponse cambiarActivo(UUID id, boolean activo, UUID actorId) {
        if (!activo) {
            bloquearAdministradores();
        }
        Usuario usuario = buscarModificable(id);
        if (!activo) {
            verificarQueQuedeOtroAdministrador(usuario);
        }
        usuario.setActivo(activo);
        Usuario guardado = usuarioRepository.save(usuario);
        bitacora.registrar(actorId, activo ? AccionBitacora.ACTIVAR : AccionBitacora.DESACTIVAR,
                ENTIDAD, id.toString());
        return aResponse(guardado);
    }

    @Override
    @Transactional
    public UsuarioResponse desbloquear(UUID id, UUID actorId) {
        Usuario usuario = buscarModificable(id);
        usuario.setIntentosFallidos(0);
        Usuario guardado = usuarioRepository.save(usuario);
        bitacora.registrar(actorId, AccionBitacora.DESBLOQUEAR, ENTIDAD, id.toString());
        return aResponse(guardado);
    }

    private Usuario buscar(UUID id) {
        return usuarioRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("El usuario no existe"));
    }

    /** Como {@link #buscar}, pero rechaza al usuario técnico sistema (P-10). */
    private Usuario buscarModificable(UUID id) {
        Usuario usuario = buscar(id);
        if (usuario.isSistema()) {
            throw new ConflictoException("El usuario técnico del sistema no se puede modificar");
        }
        return usuario;
    }

    /**
     * Debe llamarse antes de leer al usuario: así, dos administradores que se desactivan entre sí van uno
     * tras otro, y el segundo ya ve el cambio del primero (A-07).
     */
    private void bloquearAdministradores() {
        usuarioRepository.bloquearActivosPorPerfil(Perfil.ADMINISTRADOR);
    }

    /**
     * Si el usuario es un ADMINISTRADOR activo y deja de serlo (cambio de perfil o desactivación),
     * debe quedar al menos otro ADMINISTRADOR activo; si no, nadie podría gestionar usuarios.
     * También cubre el caso de que el último administrador se desactive a sí mismo.
     */
    private void verificarQueQuedeOtroAdministrador(Usuario usuario) {
        if (usuario.getPerfil() == Perfil.ADMINISTRADOR && usuario.isActivo()
                && usuarioRepository.countByPerfilAndActivoTrueAndIdNot(Perfil.ADMINISTRADOR, usuario.getId()) == 0) {
            throw new ConflictoException("Debe quedar al menos un Administrador activo");
        }
    }

    /** RNF-04: mínimo 8 caracteres. Se valida aquí además de en el request. */
    private static void validarClave(String clave) {
        if (clave == null || clave.length() < LONGITUD_MINIMA_CLAVE) {
            throw new ReglaNegocioException(
                    "La contraseña debe tener al menos " + LONGITUD_MINIMA_CLAVE + " caracteres", "clave");
        }
    }

    static UsuarioResponse aResponse(Usuario u) {
        return new UsuarioResponse(u.getId(), u.getNombres(), u.getCedula(), u.getCorreo(), u.getUsuario(),
                u.getPerfil().name(), u.isActivo(), u.getIntentosFallidos(), u.isBloqueado());
    }
}
