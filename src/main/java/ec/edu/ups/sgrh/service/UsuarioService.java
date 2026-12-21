package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.UsuarioActualizarRequest;
import ec.edu.ups.sgrh.request.UsuarioCrearRequest;
import ec.edu.ups.sgrh.response.UsuarioResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/**
 * Gestión de usuarios (RF-01). Solo la usa el Administrador. Toda modificación queda en la
 * bitácora (RNF-06) a nombre de {@code actorId}.
 */
public interface UsuarioService {

    UsuarioResponse crear(UsuarioCrearRequest request, UUID actorId);

    List<UsuarioResponse> listar(Pageable pageable);

    UsuarioResponse obtener(UUID id);

    UsuarioResponse actualizar(UUID id, UsuarioActualizarRequest request, UUID actorId);

    UsuarioResponse cambiarActivo(UUID id, boolean activo, UUID actorId);

    /** Reinicia los intentos fallidos de una cuenta bloqueada (RNF-04). */
    UsuarioResponse desbloquear(UUID id, UUID actorId);
}
