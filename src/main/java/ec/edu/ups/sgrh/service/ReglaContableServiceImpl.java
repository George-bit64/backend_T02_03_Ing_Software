package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.CuentaContable;
import ec.edu.ups.sgrh.model.OperacionContable;
import ec.edu.ups.sgrh.model.ReglaContable;
import ec.edu.ups.sgrh.repository.CuentaContableRepository;
import ec.edu.ups.sgrh.repository.ReglaContableRepository;
import ec.edu.ups.sgrh.request.ReglaContableRequest;
import ec.edu.ups.sgrh.response.ReglaContableResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

@Service
public class ReglaContableServiceImpl implements ReglaContableService {

    static final String ENTIDAD = "ReglaContable";

    private final ReglaContableRepository reglaContableRepository;
    private final CuentaContableRepository cuentaContableRepository;
    private final RegistroBitacoraService bitacora;

    public ReglaContableServiceImpl(ReglaContableRepository reglaContableRepository,
                                    CuentaContableRepository cuentaContableRepository,
                                    RegistroBitacoraService bitacora) {
        this.reglaContableRepository = reglaContableRepository;
        this.cuentaContableRepository = cuentaContableRepository;
        this.bitacora = bitacora;
    }

    @Override
    @Transactional
    public ReglaContableResponse crear(ReglaContableRequest request, UUID actorId) {
        return guardar(new ReglaContable(), request, AccionBitacora.CREAR, actorId);
    }

    @Override
    @Transactional(readOnly = true)
    public List<ReglaContableResponse> listar(Pageable pageable) {
        Pageable pagina = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(),
                Sort.by("operacion", "formaPago", "id"));
        return reglaContableRepository.findAll(pagina).map(ReglaContableServiceImpl::aResponse).getContent();
    }

    @Override
    @Transactional(readOnly = true)
    public ReglaContableResponse obtener(UUID id) {
        return aResponse(buscar(id));
    }

    @Override
    @Transactional
    public ReglaContableResponse actualizar(UUID id, ReglaContableRequest request, UUID actorId) {
        return guardar(buscar(id), request, AccionBitacora.MODIFICAR, actorId);
    }

    private ReglaContableResponse guardar(ReglaContable regla, ReglaContableRequest request, String accion,
                                          UUID actorId) {
        if (request.cuentaDebeCodigo().equals(request.cuentaHaberCodigo())) {
            throw new ReglaNegocioException("La cuenta del haber debe ser distinta a la del debe",
                    "cuentaHaberCodigo");
        }
        // Se bloquean las dos a la vez: hasta guardar la regla, nadie puede desactivarlas ni cambiarlas (A-08).
        Map<String, CuentaContable> cuentas = cuentaContableRepository
                .bloquearEnOrden(List.of(request.cuentaDebeCodigo(), request.cuentaHaberCodigo())).stream()
                .collect(Collectors.toMap(CuentaContable::getCodigo, Function.identity()));
        // Las dos cuentas se validan antes de tocar la entidad, que puede estar gestionada por JPA.
        CuentaContable debe = validarCuenta(cuentas.get(request.cuentaDebeCodigo()), "del debe", "cuentaDebeCodigo");
        CuentaContable haber = validarCuenta(cuentas.get(request.cuentaHaberCodigo()), "del haber", "cuentaHaberCodigo");
        regla.setOperacion(OperacionContable.valueOf(request.operacion()));
        regla.setFormaPago(request.formaPago());
        regla.setCuentaDebe(debe);
        regla.setCuentaHaber(haber);
        ReglaContable guardada = reglaContableRepository.save(regla);
        bitacora.registrar(actorId, accion, ENTIDAD, guardada.getId().toString());
        return aResponse(guardada);
    }

    private ReglaContable buscar(UUID id) {
        return reglaContableRepository.findById(id)
                .orElseThrow(() -> new RecursoNoEncontradoException("La regla contable no existe"));
    }

    /** La cuenta de una regla debe existir, estar activa y ser de movimiento. */
    private static CuentaContable validarCuenta(CuentaContable cuenta, String lado, String campo) {
        if (cuenta == null) {
            throw new ReglaNegocioException("La cuenta " + lado + " no existe", campo);
        }
        if (!cuenta.isEsMovimiento()) {
            throw new ReglaNegocioException("La cuenta " + lado + " debe ser de movimiento", campo);
        }
        if (!cuenta.isActivo()) {
            throw new ReglaNegocioException("La cuenta " + lado + " está inactiva", campo);
        }
        return cuenta;
    }

    private static ReglaContableResponse aResponse(ReglaContable r) {
        return new ReglaContableResponse(r.getId(), r.getOperacion().name(),
                r.getFormaPago() == null ? null : r.getFormaPago().name(),
                r.getCuentaDebe().getCodigo(), r.getCuentaHaber().getCodigo());
    }
}
