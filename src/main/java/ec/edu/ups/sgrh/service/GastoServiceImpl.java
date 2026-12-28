package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.MensajesError;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.CuentaContable;
import ec.edu.ups.sgrh.model.Gasto;
import ec.edu.ups.sgrh.model.TipoCuenta;
import ec.edu.ups.sgrh.repository.CuentaContableRepository;
import ec.edu.ups.sgrh.repository.GastoRepository;
import ec.edu.ups.sgrh.request.GastoRequest;
import ec.edu.ups.sgrh.response.GastoResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

@Service
public class GastoServiceImpl implements GastoService {

    static final String ENTIDAD = "Gasto";
    private static final String CAMPO_CUENTA = "cuentaCodigo";
    /** Límites que equivalen a no filtrar por fecha. */
    private static final LocalDate SIN_DESDE = LocalDate.of(1, 1, 1);
    private static final LocalDate SIN_HASTA = LocalDate.of(9999, 12, 31);

    private final GastoRepository gastoRepository;
    private final CuentaContableRepository cuentaContableRepository;
    private final ContabilidadService contabilidad;
    private final RegistroBitacoraService bitacora;
    private final Clock clock;

    public GastoServiceImpl(GastoRepository gastoRepository, CuentaContableRepository cuentaContableRepository,
                            ContabilidadService contabilidad, RegistroBitacoraService bitacora, Clock clock) {
        this.gastoRepository = gastoRepository;
        this.cuentaContableRepository = cuentaContableRepository;
        this.contabilidad = contabilidad;
        this.bitacora = bitacora;
        this.clock = clock;
    }

    @Override
    @Transactional
    public GastoResponse registrar(GastoRequest request, UUID actorId) {
        // El reloj está en la zona del hotel.
        if (request.fecha().isAfter(LocalDate.now(clock))) {
            throw new ReglaNegocioException("La fecha no puede ser posterior a hoy", "fecha");
        }
        if (request.valor().signum() <= 0) {
            throw new ReglaNegocioException("El valor debe ser mayor que cero", "valor");
        }
        contabilidad.bloquearCuentasGasto(request.cuentaCodigo(), request.formaPago());
        CuentaContable cuenta = buscarCuenta(request.cuentaCodigo());
        String proveedor = request.proveedor().strip();
        String comprobante = request.numeroComprobante().strip();
        // Consulta informativa: la garantía es el índice uk_gasto_comprobante.
        if (gastoRepository.existeComprobante(proveedor, comprobante)) {
            throw new ConflictoException(MensajesError.COMPROBANTE_REPETIDO, "numeroComprobante");
        }
        Gasto gasto = new Gasto();
        gasto.setCuenta(cuenta);
        gasto.setFecha(request.fecha());
        gasto.setProveedor(proveedor);
        gasto.setConcepto(request.concepto().strip());
        gasto.setValor(request.valor().setScale(2));
        gasto.setNumeroComprobante(comprobante);
        gasto.setFormaPago(request.formaPago());
        Gasto guardado = gastoRepository.save(gasto);
        contabilidad.registrarGasto(guardado);
        bitacora.registrar(actorId, AccionBitacora.CREAR, ENTIDAD, guardado.getId().toString());
        return aResponse(guardado);
    }

    @Override
    @Transactional(readOnly = true)
    public List<GastoResponse> listar(LocalDate desde, LocalDate hasta, Pageable pageable) {
        if (desde != null && hasta != null && hasta.isBefore(desde)) {
            throw new ReglaNegocioException("La fecha hasta no puede ser anterior a la fecha desde", "hasta");
        }
        Pageable pagina = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("fecha", "id"));
        return gastoRepository.findByFechaBetween(desde == null ? SIN_DESDE : desde,
                hasta == null ? SIN_HASTA : hasta, pagina).map(GastoServiceImpl::aResponse).getContent();
    }

    @Override
    @Transactional(readOnly = true)
    public GastoResponse obtener(UUID id) {
        return aResponse(gastoRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("El gasto no existe")));
    }

    /** RF-24: solo una cuenta activa, de tipo GASTO y de movimiento. */
    private CuentaContable buscarCuenta(String codigo) {
        CuentaContable cuenta = cuentaContableRepository.findById(codigo)
                .orElseThrow(() -> new ReglaNegocioException("La cuenta contable no existe", CAMPO_CUENTA));
        if (cuenta.getTipo() != TipoCuenta.GASTO) {
            throw new ReglaNegocioException("La cuenta contable debe ser de tipo GASTO", CAMPO_CUENTA);
        }
        if (!cuenta.isEsMovimiento()) {
            throw new ReglaNegocioException("La cuenta contable debe ser de movimiento", CAMPO_CUENTA);
        }
        if (!cuenta.isActivo()) {
            throw new ReglaNegocioException("La cuenta contable está inactiva", CAMPO_CUENTA);
        }
        return cuenta;
    }

    private static GastoResponse aResponse(Gasto g) {
        return new GastoResponse(g.getId(), g.getFecha(), g.getProveedor(), g.getConcepto(),
                g.getCuenta().getCodigo(), g.getValor(), g.getNumeroComprobante(), g.getFormaPago().name());
    }
}
