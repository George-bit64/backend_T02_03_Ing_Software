package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.response.HistorialClienteResponse;
import org.springframework.data.domain.Pageable;

import java.util.UUID;

/**
 * Historial de reservas de un cliente (RF-07), de solo lectura.
 */
public interface HistorialClienteService {

    /**
     * Página de sus reservas, en cualquier estado y de la llegada más reciente a la más antigua, con los
     * totales de todo el historial. El valor facturado solo cuenta facturas AUTORIZADA.
     */
    HistorialClienteResponse obtener(UUID clienteId, Pageable pageable);
}
