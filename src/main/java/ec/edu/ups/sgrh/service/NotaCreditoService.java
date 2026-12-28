package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.NotaCreditoRequest;
import ec.edu.ups.sgrh.response.NotaCreditoResponse;

import java.util.UUID;

/**
 * Anulación de facturas con nota de crédito (RF-22, DA-02). Es el único paso de una factura a ANULADA.
 */
public interface NotaCreditoService {

    /**
     * Guarda la nota de una factura AUTORIZADA y después la envía al SRI. La factura solo pasa a ANULADA
     * si el SRI autoriza la nota; si la rechaza o no responde, la nota queda guardada para reenviarla.
     */
    NotaCreditoResponse emitir(UUID facturaId, NotaCreditoRequest request, UUID actorId);

    NotaCreditoResponse obtener(UUID facturaId);

    /** Envía otra vez la misma nota, si no está AUTORIZADA. No hay reintentos automáticos. */
    NotaCreditoResponse reenviar(UUID facturaId, UUID actorId);
}
