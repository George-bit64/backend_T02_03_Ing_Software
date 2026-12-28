package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.GastoRequest;
import ec.edu.ups.sgrh.response.GastoResponse;
import org.springframework.data.domain.Pageable;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Gastos operativos (RF-24, RF-25). Un gasto no se edita ni se elimina.
 */
public interface GastoService {

    /** Guarda el gasto y su asiento contable, o no guarda nada. */
    GastoResponse registrar(GastoRequest request, UUID actorId);

    /** Ambas fechas son opcionales y se incluyen en el rango. */
    List<GastoResponse> listar(LocalDate desde, LocalDate hasta, Pageable pageable);

    GastoResponse obtener(UUID id);
}
