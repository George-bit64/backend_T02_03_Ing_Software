package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.config.JwtConfig;
import ec.edu.ups.sgrh.exception.AccesoNoAutorizadoException;
import ec.edu.ups.sgrh.model.Perfil;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.UsuarioRepository;
import ec.edu.ups.sgrh.request.LoginRequest;
import ec.edu.ups.sgrh.response.LoginResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

@Service
public class AuthServiceImpl implements AuthService {

    private final UsuarioRepository usuarioRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtEncoder jwtEncoder;
    private final Clock clock;
    private final Duration expiracion;
    private final RegistroBitacoraService bitacora;
    /**
     * Hash ficticio con el mismo costo que los reales: si el usuario no existe, se compara contra
     * él para que el tiempo de respuesta no revele qué usuarios existen.
     */
    private final String hashFicticio;

    public AuthServiceImpl(UsuarioRepository usuarioRepository, PasswordEncoder passwordEncoder,
                           JwtEncoder jwtEncoder, Clock clock,
                           @Value("${sgrh.jwt.expiracion:8h}") Duration expiracion,
                           RegistroBitacoraService bitacora) {
        this.usuarioRepository = usuarioRepository;
        this.passwordEncoder = passwordEncoder;
        this.jwtEncoder = jwtEncoder;
        this.clock = clock;
        this.expiracion = expiracion;
        this.bitacora = bitacora;
        this.hashFicticio = passwordEncoder.encode(UUID.randomUUID().toString());
    }

    /**
     * El intento fallido se guarda aunque se lance la excepción ({@code noRollbackFor}); si no,
     * el rollback borraría el contador y el bloqueo nunca se alcanzaría.
     */
    @Override
    @Transactional(noRollbackFor = AccesoNoAutorizadoException.class)
    public LoginResponse login(LoginRequest request) {
        Optional<Usuario> encontrado = usuarioRepository.findByUsuario(request.usuario().trim());
        if (encontrado.isEmpty()) {
            passwordEncoder.matches(request.clave(), hashFicticio);
            throw new AccesoNoAutorizadoException();
        }
        Usuario usuario = encontrado.get();
        // BCrypt se ejecuta siempre, también para inactivos y bloqueados, por la misma razón de tiempo.
        boolean claveCorrecta = passwordEncoder.matches(request.clave(), usuario.getClaveHash());
        if (!usuario.isActivo() || usuario.isBloqueado()) {
            throw new AccesoNoAutorizadoException();
        }
        if (!claveCorrecta) {
            registrarIntentoFallido(usuario.getId());
            throw new AccesoNoAutorizadoException();
        }
        if (usuario.getIntentosFallidos() > 0) {
            usuario.setIntentosFallidos(0);
            usuarioRepository.save(usuario);
        }
        return emitirToken(usuario);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Perfil> perfilActual(UUID usuarioId) {
        return usuarioRepository.findById(usuarioId).filter(Usuario::isActivo).map(Usuario::getPerfil);
    }

    /**
     * Suma el intento de forma atómica. Si con él la cuenta queda bloqueada, lo registra en la
     * bitácora como BLOQUEAR a nombre del usuario sistema (RNF-06, P-10), en la misma transacción.
     */
    private void registrarIntentoFallido(UUID id) {
        int filas = usuarioRepository.incrementarIntentosFallidos(id, Usuario.MAX_INTENTOS_FALLIDOS);
        if (filas == 1 && usuarioRepository.findById(id).map(Usuario::isBloqueado).orElse(false)) {
            bitacora.registrar(Usuario.ID_SISTEMA, AccionBitacora.BLOQUEAR, UsuarioServiceImpl.ENTIDAD, id.toString());
        }
    }

    private LoginResponse emitirToken(Usuario usuario) {
        Instant ahora = clock.instant();
        Instant expira = ahora.plus(expiracion);
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer(JwtConfig.EMISOR)
                .subject(usuario.getId().toString())
                .issuedAt(ahora)
                .expiresAt(expira)
                .claim(JwtConfig.CLAIM_USUARIO, usuario.getUsuario())
                .claim(JwtConfig.CLAIM_PERFIL, usuario.getPerfil().name())
                .build();
        JwsHeader cabecera = JwsHeader.with(MacAlgorithm.HS256).build();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(cabecera, claims)).getTokenValue();
        return new LoginResponse(token, "Bearer", expira, usuario.getUsuario(), usuario.getPerfil().name());
    }
}
