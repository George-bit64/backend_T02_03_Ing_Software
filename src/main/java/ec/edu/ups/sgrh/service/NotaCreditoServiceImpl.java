package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.integration.PasarelaSRI;
import ec.edu.ups.sgrh.integration.RespuestaSRI;
import ec.edu.ups.sgrh.model.EstadoFactura;
import ec.edu.ups.sgrh.model.EstadoNotaCredito;
import ec.edu.ups.sgrh.model.Factura;
import ec.edu.ups.sgrh.model.NotaCredito;
import ec.edu.ups.sgrh.repository.FacturaRepository;
import ec.edu.ups.sgrh.repository.NotaCreditoRepository;
import ec.edu.ups.sgrh.request.NotaCreditoRequest;
import ec.edu.ups.sgrh.response.NotaCreditoResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

/**
 * Emitir y reenviar usan dos transacciones seguidas, como las facturas (DA-02): la primera confirma
 * la nota y la segunda la bloquea, llama al SRI y guarda el resultado.
 */
@Service
public class NotaCreditoServiceImpl implements NotaCreditoService {

    static final String ENTIDAD = "NotaCredito";
    private static final Logger LOG = LoggerFactory.getLogger(NotaCreditoServiceImpl.class);

    private final NotaCreditoRepository notaRepository;
    private final FacturaRepository facturaRepository;
    private final RegistroBitacoraService bitacora;
    private final PasarelaSRI pasarelaSri;
    private final TransactionTemplate transaccion;
    private final Clock clock;

    public NotaCreditoServiceImpl(NotaCreditoRepository notaRepository, FacturaRepository facturaRepository,
                                  RegistroBitacoraService bitacora, PasarelaSRI pasarelaSri,
                                  PlatformTransactionManager transacciones, Clock clock) {
        this.notaRepository = notaRepository;
        this.facturaRepository = facturaRepository;
        this.bitacora = bitacora;
        this.pasarelaSri = pasarelaSri;
        this.transaccion = new TransactionTemplate(transacciones);
        this.clock = clock;
    }

    @Override
    public NotaCreditoResponse emitir(UUID facturaId, NotaCreditoRequest request, UUID actorId) {
        return enviar(transaccion.execute(estado -> crear(facturaId, request, actorId)), actorId);
    }

    @Override
    @Transactional(readOnly = true)
    public NotaCreditoResponse obtener(UUID facturaId) {
        return aResponse(notaRepository.buscarPorFactura(facturaId).orElseThrow(() -> inexistente(facturaId)), null);
    }

    @Override
    public NotaCreditoResponse reenviar(UUID facturaId, UUID actorId) {
        return enviar(transaccion.execute(estado -> reactivar(facturaId, actorId)), actorId);
    }

    // ---------- Primera transacción: guardar ----------

    /** Con la factura bloqueada: de dos peticiones simultáneas, la segunda ya encuentra la nota. */
    private NotaCreditoResponse crear(UUID facturaId, NotaCreditoRequest request, UUID actorId) {
        Factura factura = facturaRepository.buscarConBloqueo(facturaId)
                .orElseThrow(NotaCreditoServiceImpl::facturaInexistente);
        if (factura.getEstado() != EstadoFactura.AUTORIZADA) {
            throw new ConflictoException("La factura está " + factura.getEstado()
                    + "; solo se anula una factura AUTORIZADA");
        }
        if (notaRepository.existsByFacturaId(facturaId)) {
            throw new ConflictoException("La factura ya tiene una nota de crédito sin autorizar; reenvíela");
        }
        NotaCredito nota = new NotaCredito();
        nota.setFactura(factura);
        nota.setMotivo(request.motivo().strip());
        nota.setFechaEmision(OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS));
        nota.setEstado(EstadoNotaCredito.PENDIENTE_ENVIO);
        NotaCredito guardada = notaRepository.saveAndFlush(nota);
        bitacora.registrar(actorId, AccionBitacora.CREAR, ENTIDAD, guardada.getId().toString());
        return aResponse(guardada, null);
    }

    private NotaCreditoResponse reactivar(UUID facturaId, UUID actorId) {
        NotaCredito nota = notaRepository.buscarConBloqueo(facturaId).orElseThrow(() -> inexistente(facturaId));
        if (nota.getEstado() == EstadoNotaCredito.AUTORIZADA) {
            throw new ConflictoException("La nota de crédito ya está AUTORIZADA");
        }
        nota.setEstado(EstadoNotaCredito.PENDIENTE_ENVIO);
        bitacora.registrar(actorId, AccionBitacora.REENVIAR, ENTIDAD, nota.getId().toString());
        return aResponse(nota, null);
    }

    // ---------- Segunda transacción: enviar ----------

    /** La nota ya está guardada: un fallo aquí no llega a quien la emitió, que puede reenviarla. */
    private NotaCreditoResponse enviar(NotaCreditoResponse guardada, UUID actorId) {
        try {
            NotaCreditoResponse enviada = transaccion.execute(estado -> notaRepository
                    .tomarParaEnviar(guardada.id()).map(nota -> enviarBloqueada(nota, actorId)).orElse(null));
            // Nulo si otra petición se adelantó: se devuelve lo que haya guardado.
            return enviada != null ? enviada : notaRepository.buscarPorFactura(guardada.facturaId())
                    .map(nota -> aResponse(nota, null)).orElse(guardada);
        } catch (RuntimeException ex) {
            LOG.warn("No se registró el envío de la nota de crédito {}: {}", guardada.id(),
                    ex.getClass().getSimpleName());
            return guardada;
        }
    }

    private NotaCreditoResponse enviarBloqueada(NotaCredito nota, UUID actorId) {
        RespuestaSRI respuesta = llamarAlSri(nota);
        String id = nota.getId().toString();
        switch (respuesta.resultado()) {
            case AUTORIZADA -> {
                nota.setNumeroAutorizacion(respuesta.numeroAutorizacion());
                nota.setEstado(EstadoNotaCredito.AUTORIZADA);
                nota.getFactura().setEstado(EstadoFactura.ANULADA);
                bitacora.registrar(actorId, AccionBitacora.AUTORIZAR, ENTIDAD, id);
                bitacora.registrar(actorId, AccionBitacora.ANULAR, FacturaServiceImpl.ENTIDAD,
                        nota.getFactura().getId().toString());
            }
            case RECHAZADA -> {
                nota.setEstado(EstadoNotaCredito.RECHAZADA);
                bitacora.registrar(actorId, AccionBitacora.RECHAZAR, ENTIDAD, id);
            }
            case SIN_RESPUESTA -> nota.setEstado(EstadoNotaCredito.PENDIENTE_ENVIO);
        }
        return aResponse(nota, respuesta.motivo());
    }

    private RespuestaSRI llamarAlSri(NotaCredito nota) {
        // Fuera del try: un error al generar el XML no es una falta de respuesta del SRI.
        String xml = ComprobanteXml.generar(nota);
        try {
            return pasarelaSri.enviar(xml);
        } catch (RuntimeException ex) {
            // Sin el mensaje de la excepción: podría incluir el XML (RNF-07).
            LOG.warn("El SRI no respondió para la nota de crédito {}: {}", nota.getId(),
                    ex.getClass().getSimpleName());
            return RespuestaSRI.sinRespuesta();
        }
    }

    private RecursoNoEncontradoException inexistente(UUID facturaId) {
        return facturaRepository.existsById(facturaId)
                ? new RecursoNoEncontradoException("La factura no tiene nota de crédito") : facturaInexistente();
    }

    private static RecursoNoEncontradoException facturaInexistente() {
        return new RecursoNoEncontradoException("La factura no existe");
    }

    private static NotaCreditoResponse aResponse(NotaCredito n, String motivoRechazo) {
        return new NotaCreditoResponse(n.getId(), n.getFactura().getId(), n.getFactura().getEstado().name(),
                n.getMotivo(), n.getFechaEmision(), n.getEstado().name(), n.getNumeroAutorizacion(), motivoRechazo);
    }
}
