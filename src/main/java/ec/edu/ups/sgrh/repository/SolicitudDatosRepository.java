package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.SolicitudDatos;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;
import java.util.UUID;

public interface SolicitudDatosRepository extends JpaRepository<SolicitudDatos, UUID> {

    Page<SolicitudDatos> findByClienteId(UUID clienteId, Pageable pageable);

    /** Busca la solicitud solo si pertenece al cliente indicado. */
    Optional<SolicitudDatos> findByIdAndClienteId(UUID id, UUID clienteId);
}
