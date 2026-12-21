package ec.edu.ups.sgrh.service;

import java.util.UUID;

/**
 * Bitácora de operaciones (RNF-06): usuario, fecha, hora y acción de toda creación,
 * modificación, cancelación o anulación. Se llama dentro de la transacción de la operación,
 * así que si la operación falla tampoco queda el registro.
 */
public interface RegistroBitacoraService {

    void registrar(UUID usuarioId, String accion, String entidad, String idEntidad);
}
