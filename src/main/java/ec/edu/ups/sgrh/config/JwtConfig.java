package ec.edu.ups.sgrh.config;

import ec.edu.ups.sgrh.service.AuthService;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.dao.DataAccessException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.security.oauth2.jwt.NimbusJwtEncoder;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.transaction.TransactionException;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

/**
 * JWT sin estado (P-01, A-03): HS256 con la clave de {@code SGRH_JWT_SECRET}, de al menos
 * 32 caracteres (256 bits). Si falta o es corta, la aplicación no arranca.
 * En cada petición se comprueba en la base que el usuario sigue activo, y la autoridad
 * {@code ROLE_<PERFIL>} sale de su perfil actual; el claim {@code perfil} es solo informativo (A-05).
 */
@Configuration
public class JwtConfig {

    public static final String CLAIM_PERFIL = "perfil";
    public static final String CLAIM_USUARIO = "usuario";
    public static final String EMISOR = "sgrh";
    static final int LONGITUD_MINIMA_SECRETO = 32;

    @Bean
    public SecretKey claveJwt(@Value("${sgrh.jwt.secreto:}") String secreto) {
        if (secreto == null || secreto.getBytes(StandardCharsets.UTF_8).length < LONGITUD_MINIMA_SECRETO) {
            throw new IllegalStateException(
                    "La variable de entorno SGRH_JWT_SECRET es obligatoria y debe tener al menos "
                            + LONGITUD_MINIMA_SECRETO + " caracteres (256 bits)");
        }
        return new SecretKeySpec(secreto.getBytes(StandardCharsets.UTF_8), "HmacSHA256");
    }

    @Bean
    public JwtDecoder jwtDecoder(SecretKey claveJwt) {
        return NimbusJwtDecoder.withSecretKey(claveJwt).macAlgorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    public JwtEncoder jwtEncoder(SecretKey claveJwt) {
        return NimbusJwtEncoder.withSecretKey(claveJwt).algorithm(MacAlgorithm.HS256).build();
    }

    @Bean
    public JwtAuthenticationConverter jwtAuthenticationConverter(AuthService authService) {
        JwtAuthenticationConverter convertidor = new JwtAuthenticationConverter();
        convertidor.setJwtGrantedAuthoritiesConverter(jwt -> autoridades(jwt, authService));
        return convertidor;
    }

    private static Collection<GrantedAuthority> autoridades(Jwt jwt, AuthService authService) {
        try {
            return authService.perfilActual(UUID.fromString(jwt.getSubject()))
                    .<Collection<GrantedAuthority>>map(p -> List.of(new SimpleGrantedAuthority("ROLE_" + p.name())))
                    .orElseThrow(() -> new InvalidBearerTokenException("El usuario no existe o está inactivo"));
        } catch (DataAccessException | TransactionException e) {
            throw new UsuarioNoVerificableException(e);
        }
    }
}
