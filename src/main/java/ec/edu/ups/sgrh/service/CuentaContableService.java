package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.CuentaContableActualizarRequest;
import ec.edu.ups.sgrh.request.CuentaContableCrearRequest;
import ec.edu.ups.sgrh.response.CuentaContableResponse;
import org.springframework.data.domain.Pageable;

import java.util.List;
import java.util.UUID;

/**
 * Plan de cuentas (RF-03). Todo cambio queda en la bitácora (RNF-06) a nombre de {@code actorId}.
 */
public interface CuentaContableService {

    CuentaContableResponse crear(CuentaContableCrearRequest request, UUID actorId);

    /** Lista el plan ordenado por código; con {@code soloRaices}, solo las cuentas sin padre. */
    List<CuentaContableResponse> listar(boolean soloRaices, Pageable pageable);

    /** Lista las subcuentas directas de una cuenta. */
    List<CuentaContableResponse> listarSubcuentas(String codigo, Pageable pageable);

    CuentaContableResponse obtener(String codigo);

    CuentaContableResponse actualizar(String codigo, CuentaContableActualizarRequest request, UUID actorId);

    CuentaContableResponse cambiarActivo(String codigo, boolean activo, UUID actorId);

    /** Elimina una cuenta sin subcuentas, reglas contables ni movimientos. */
    void eliminar(String codigo, UUID actorId);
}
