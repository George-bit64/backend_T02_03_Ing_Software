package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.ParametroHotel;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

public interface ParametroHotelRepository extends JpaRepository<ParametroHotel, UUID> {

    /** Versión vigente en un instante: la más reciente con {@code vigenteDesde <= instante}. */
    Optional<ParametroHotel> findFirstByVigenteDesdeLessThanEqualOrderByVigenteDesdeDesc(OffsetDateTime instante);

    Page<ParametroHotel> findAllByOrderByVigenteDesdeDesc(Pageable pageable);
}
