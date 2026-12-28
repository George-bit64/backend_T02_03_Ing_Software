package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.CuentaContable;
import ec.edu.ups.sgrh.repository.CuentaContableRepository;
import ec.edu.ups.sgrh.repository.LineaAsientoRepository;
import ec.edu.ups.sgrh.repository.ReglaContableRepository;
import ec.edu.ups.sgrh.request.CuentaContableActualizarRequest;
import ec.edu.ups.sgrh.request.CuentaContableCrearRequest;
import ec.edu.ups.sgrh.response.CuentaContableResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;
import java.util.stream.Stream;

@Service
public class CuentaContableServiceImpl implements CuentaContableService {

    static final String ENTIDAD = "CuentaContable";

    private final CuentaContableRepository cuentaContableRepository;
    private final ReglaContableRepository reglaContableRepository;
    private final LineaAsientoRepository lineaAsientoRepository;
    private final RegistroBitacoraService bitacora;

    public CuentaContableServiceImpl(CuentaContableRepository cuentaContableRepository,
                                     ReglaContableRepository reglaContableRepository,
                                     LineaAsientoRepository lineaAsientoRepository,
                                     RegistroBitacoraService bitacora) {
        this.cuentaContableRepository = cuentaContableRepository;
        this.reglaContableRepository = reglaContableRepository;
        this.lineaAsientoRepository = lineaAsientoRepository;
        this.bitacora = bitacora;
    }

    @Override
    @Transactional
    public CuentaContableResponse crear(CuentaContableCrearRequest request, UUID actorId) {
        String codigo = request.codigo();
        if (cuentaContableRepository.existsById(codigo)) {
            throw new ConflictoException("Ya existe una cuenta con ese código", "codigo");
        }
        String codigoPadre = request.cuentaPadreCodigo();
        CuentaContable padre = padre(bloquear(codigoPadre), codigoPadre);
        verificarPadre(codigo, padre);
        CuentaContable cuenta = new CuentaContable();
        cuenta.setCodigo(codigo);
        cuenta.setCuentaPadre(padre);
        cuenta.setNombre(request.nombre().trim());
        cuenta.setTipo(request.tipo());
        cuenta.setEsMovimiento(request.esMovimiento());
        cuenta.setActivo(true);
        CuentaContable guardada = cuentaContableRepository.save(cuenta);
        bitacora.registrar(actorId, AccionBitacora.CREAR, ENTIDAD, codigo);
        return aResponse(guardada);
    }

    @Override
    @Transactional(readOnly = true)
    public List<CuentaContableResponse> listar(boolean soloRaices, Pageable pageable) {
        Pageable pagina = porCodigo(pageable);
        Page<CuentaContable> cuentas = soloRaices
                ? cuentaContableRepository.findByCuentaPadreIsNull(pagina)
                : cuentaContableRepository.findAll(pagina);
        return cuentas.map(CuentaContableServiceImpl::aResponse).getContent();
    }

    @Override
    @Transactional(readOnly = true)
    public List<CuentaContableResponse> listarSubcuentas(String codigo, Pageable pageable) {
        buscar(codigo);
        return cuentaContableRepository.findByCuentaPadreCodigo(codigo, porCodigo(pageable))
                .map(CuentaContableServiceImpl::aResponse).getContent();
    }

    @Override
    @Transactional(readOnly = true)
    public CuentaContableResponse obtener(String codigo) {
        return aResponse(buscar(codigo));
    }

    @Override
    @Transactional
    public CuentaContableResponse actualizar(String codigo, CuentaContableActualizarRequest request, UUID actorId) {
        String codigoPadre = request.cuentaPadreCodigo();
        Map<String, CuentaContable> cuentas = bloquear(codigo, codigoPadre);
        CuentaContable cuenta = existente(cuentas.get(codigo));
        CuentaContable padre = padre(cuentas, codigoPadre);
        verificarSinCiclo(codigo, padre);
        verificarPadre(codigo, padre);
        if (request.esMovimiento() && cuentaContableRepository.existsByCuentaPadreCodigo(codigo)) {
            throw new ConflictoException("Una cuenta con subcuentas no puede ser de movimiento", "esMovimiento");
        }
        if (cuenta.getTipo() != request.tipo() && lineaAsientoRepository.existsByCuentaCodigo(codigo)) {
            throw new ConflictoException("Una cuenta con movimientos no puede cambiar de tipo", "tipo");
        }
        if (cuenta.isEsMovimiento() && !request.esMovimiento()) {
            verificarSinMovimientos(codigo, "Una cuenta con movimientos debe seguir siendo de movimiento");
            verificarSinReglas(codigo, "Una cuenta usada en reglas contables debe seguir siendo de movimiento");
        }
        cuenta.setCuentaPadre(padre);
        cuenta.setNombre(request.nombre().trim());
        cuenta.setTipo(request.tipo());
        cuenta.setEsMovimiento(request.esMovimiento());
        CuentaContable guardada = cuentaContableRepository.save(cuenta);
        bitacora.registrar(actorId, AccionBitacora.MODIFICAR, ENTIDAD, codigo);
        return aResponse(guardada);
    }

    @Override
    @Transactional
    public CuentaContableResponse cambiarActivo(String codigo, boolean activo, UUID actorId) {
        CuentaContable cuenta = existente(bloquear(codigo).get(codigo));
        if (!activo) {
            verificarSinReglas(codigo, "No se puede desactivar una cuenta usada en reglas contables");
        }
        cuenta.setActivo(activo);
        CuentaContable guardada = cuentaContableRepository.save(cuenta);
        bitacora.registrar(actorId, activo ? AccionBitacora.ACTIVAR : AccionBitacora.DESACTIVAR, ENTIDAD, codigo);
        return aResponse(guardada);
    }

    /**
     * RF-03: no se elimina una cuenta en uso. Un gasto siempre tiene su línea de asiento en la misma
     * cuenta, así que cuenta como movimiento.
     * La garantía final son las claves foráneas hacia cuenta_contable, sin borrado en cascada;
     * su violación se traduce a 409 en GlobalExceptionHandler.
     */
    @Override
    @Transactional
    public void eliminar(String codigo, UUID actorId) {
        CuentaContable cuenta = existente(bloquear(codigo).get(codigo));
        if (cuentaContableRepository.existsByCuentaPadreCodigo(codigo)) {
            throw new ConflictoException("No se puede eliminar una cuenta con subcuentas");
        }
        verificarSinMovimientos(codigo, "No se puede eliminar una cuenta con movimientos");
        verificarSinReglas(codigo, "No se puede eliminar una cuenta usada en reglas contables");
        cuentaContableRepository.delete(cuenta);
        bitacora.registrar(actorId, AccionBitacora.ELIMINAR, ENTIDAD, codigo);
    }

    private CuentaContable buscar(String codigo) {
        return existente(cuentaContableRepository.findById(codigo).orElse(null));
    }

    /**
     * Bloquea a la vez todas las cuentas de la operación, antes de validar, para que otra operación no las
     * cambie entre la validación y el guardado (A-08). Los códigos nulos se ignoran.
     */
    private Map<String, CuentaContable> bloquear(String... codigos) {
        List<String> presentes = Stream.of(codigos).filter(Objects::nonNull).distinct().toList();
        return presentes.isEmpty() ? Map.of() : cuentaContableRepository.bloquearEnOrden(presentes).stream()
                .collect(Collectors.toMap(CuentaContable::getCodigo, Function.identity()));
    }

    private static CuentaContable existente(CuentaContable cuenta) {
        if (cuenta == null) {
            throw new RecursoNoEncontradoException("La cuenta contable no existe");
        }
        return cuenta;
    }

    private static CuentaContable padre(Map<String, CuentaContable> cuentas, String codigo) {
        if (codigo != null && !cuentas.containsKey(codigo)) {
            throw new ReglaNegocioException("La cuenta padre no existe", "cuentaPadreCodigo");
        }
        return codigo == null ? null : cuentas.get(codigo);
    }

    /**
     * Una cuenta de movimiento no puede tener subcuentas, y el código de la subcuenta debe
     * empezar por el de su padre seguido de un punto.
     */
    private static void verificarPadre(String codigo, CuentaContable padre) {
        if (padre == null) {
            return;
        }
        if (padre.isEsMovimiento()) {
            throw new ReglaNegocioException("Una cuenta de movimiento no puede tener subcuentas",
                    "cuentaPadreCodigo");
        }
        if (!codigo.startsWith(padre.getCodigo() + ".")) {
            throw new ReglaNegocioException(
                    "El código de la subcuenta debe empezar por el código de la cuenta padre y un punto",
                    "cuentaPadreCodigo");
        }
    }

    /**
     * La cuenta no puede quedar debajo de sí misma ni de una de sus subcuentas. El recorrido se
     * corta si un código se repite, para no quedar en bucle ante un ciclo ya guardado.
     */
    private static void verificarSinCiclo(String codigo, CuentaContable padre) {
        Set<String> visitados = new HashSet<>();
        for (CuentaContable c = padre; c != null && visitados.add(c.getCodigo()); c = c.getCuentaPadre()) {
            if (codigo.equals(c.getCodigo())) {
                throw new ReglaNegocioException(
                        "La cuenta padre no puede ser la misma cuenta ni una de sus subcuentas", "cuentaPadreCodigo");
            }
        }
    }

    private void verificarSinMovimientos(String codigo, String mensaje) {
        if (lineaAsientoRepository.existsByCuentaCodigo(codigo)) {
            throw new ConflictoException(mensaje);
        }
    }

    private void verificarSinReglas(String codigo, String mensaje) {
        if (reglaContableRepository.existsByCuentaDebeCodigoOrCuentaHaberCodigo(codigo, codigo)) {
            throw new ConflictoException(mensaje);
        }
    }

    /** Orden fijo por código, que refleja la jerarquía del plan. */
    private static Pageable porCodigo(Pageable pageable) {
        return PageRequest.of(pageable.getPageNumber(), pageable.getPageSize(), Sort.by("codigo"));
    }

    private static CuentaContableResponse aResponse(CuentaContable c) {
        return new CuentaContableResponse(c.getCodigo(),
                c.getCuentaPadre() == null ? null : c.getCuentaPadre().getCodigo(),
                c.getNombre(), c.getTipo().name(), c.isEsMovimiento(), c.isActivo());
    }
}
