package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.repository.ParametroHotelRepository;
import ec.edu.ups.sgrh.repository.UsuarioRepository;
import ec.edu.ups.sgrh.request.ParametroHotelRequest;
import ec.edu.ups.sgrh.response.ParametroHotelResponse;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.UUID;

@Service
public class ParametroHotelServiceImpl implements ParametroHotelService {

    static final String ENTIDAD = "ParametroHotel";
    /** Porcentaje de anticipo por defecto (RN-04, P-02). */
    static final BigDecimal ANTICIPO_POR_DEFECTO = new BigDecimal("30.00");

    private final ParametroHotelRepository parametroHotelRepository;
    private final UsuarioRepository usuarioRepository;
    private final RegistroBitacoraService bitacora;
    private final Clock clock;

    public ParametroHotelServiceImpl(ParametroHotelRepository parametroHotelRepository,
                                     UsuarioRepository usuarioRepository,
                                     RegistroBitacoraService bitacora, Clock clock) {
        this.parametroHotelRepository = parametroHotelRepository;
        this.usuarioRepository = usuarioRepository;
        this.bitacora = bitacora;
        this.clock = clock;
    }

    @Override
    @Transactional
    public ParametroHotelResponse crearVersion(ParametroHotelRequest request, UUID actorId) {
        ParametroHotel parametro = new ParametroHotel();
        parametro.setUsuario(usuarioRepository.getReferenceById(actorId));
        parametro.setVigenteDesde(OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS));
        parametro.setNombreHotel(request.nombreHotel().trim());
        parametro.setRuc(request.ruc().trim());
        parametro.setPorcentajeIva(dosDecimales(request.porcentajeIva()));
        parametro.setHoraCheckIn(request.horaCheckIn());
        parametro.setHoraCheckOut(request.horaCheckOut());
        parametro.setHorasSinPenalidad(request.horasSinPenalidad());
        parametro.setPorcentajePenalidad(dosDecimales(request.porcentajePenalidad()));
        parametro.setPorcentajeAnticipo(request.porcentajeAnticipo() == null
                ? ANTICIPO_POR_DEFECTO : dosDecimales(request.porcentajeAnticipo()));
        parametro.setMaxConsumidorFinal(dosDecimales(request.maxConsumidorFinal()));
        ParametroHotel guardado = parametroHotelRepository.save(parametro);
        bitacora.registrar(actorId, AccionBitacora.CREAR, ENTIDAD, guardado.getId().toString());
        return aResponse(guardado, actorId);
    }

    @Override
    @Transactional(readOnly = true)
    public ParametroHotelResponse obtenerVigente() {
        return parametroHotelRepository
                .findFirstByVigenteDesdeLessThanEqualOrderByVigenteDesdeDesc(OffsetDateTime.now(clock))
                .map(p -> aResponse(p, p.getUsuario().getId()))
                .orElseThrow(() -> new RecursoNoEncontradoException("No hay parámetros del hotel configurados"));
    }

    @Override
    @Transactional(readOnly = true)
    public List<ParametroHotelResponse> listarHistorial(Pageable pageable) {
        Pageable pagina = PageRequest.of(pageable.getPageNumber(), pageable.getPageSize());
        return parametroHotelRepository.findAllByOrderByVigenteDesdeDesc(pagina)
                .map(p -> aResponse(p, p.getUsuario().getId()))
                .getContent();
    }

    private static BigDecimal dosDecimales(BigDecimal valor) {
        return valor.setScale(2, RoundingMode.HALF_UP);
    }

    private static ParametroHotelResponse aResponse(ParametroHotel p, UUID usuarioId) {
        return new ParametroHotelResponse(p.getId(), usuarioId, p.getVigenteDesde(), p.getNombreHotel(),
                p.getRuc(), p.getPorcentajeIva(), p.getHoraCheckIn(), p.getHoraCheckOut(),
                p.getHorasSinPenalidad(), p.getPorcentajePenalidad(), p.getPorcentajeAnticipo(),
                p.getMaxConsumidorFinal());
    }
}
