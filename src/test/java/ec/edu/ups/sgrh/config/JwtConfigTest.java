package ec.edu.ups.sgrh.config;

import ec.edu.ups.sgrh.model.Perfil;
import ec.edu.ups.sgrh.service.AuthService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.oauth2.server.resource.InvalidBearerTokenException;
import org.springframework.transaction.CannotCreateTransactionException;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.assertj.core.api.Assertions.assertThatIllegalStateException;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Clave de firma (A-03) y autoridad según el perfil actual (A-05). */
class JwtConfigTest {

    private static final String SECRETO_DE_32 = "0123456789abcdef0123456789abcdef";

    private final JwtConfig config = new JwtConfig();
    private final AuthService authService = mock(AuthService.class);
    private final UUID usuarioId = UUID.randomUUID();

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "corta", "0123456789abcdef0123456789abcde"})
    void sinClaveOConMenosDe32CaracteresNoArranca(String secreto) {
        assertThatIllegalStateException().isThrownBy(() -> config.claveJwt(secreto))
                .withMessageContaining("SGRH_JWT_SECRET")
                .withMessageContaining("32 caracteres");
    }

    @Test
    void elErrorNoMuestraLaClaveRechazada() {
        assertThatIllegalStateException().isThrownBy(() -> config.claveJwt("secreto-corto"))
                .satisfies(ex -> assertThat(ex.getMessage()).doesNotContain("secreto-corto"));
    }

    @Test
    void con32CaracteresExactosCreaLaClaveHmac() {
        SecretKey clave = config.claveJwt(SECRETO_DE_32);
        assertThat(clave.getAlgorithm()).isEqualTo("HmacSHA256");
        assertThat(clave.getEncoded()).isEqualTo(SECRETO_DE_32.getBytes(StandardCharsets.UTF_8));
    }

    @Test
    void unTokenFirmadoConOtraClaveSeRechaza() {
        String token = config.jwtEncoder(config.claveJwt(SECRETO_DE_32)).encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().subject(usuarioId.toString()).build())).getTokenValue();

        assertThat(config.jwtDecoder(config.claveJwt(SECRETO_DE_32)).decode(token).getSubject())
                .isEqualTo(usuarioId.toString());
        var otraClave = config.jwtDecoder(config.claveJwt("x" + SECRETO_DE_32));
        assertThatExceptionOfType(BadJwtException.class).isThrownBy(() -> otraClave.decode(token));
    }

    private Jwt jwt() {
        return Jwt.withTokenValue("token").header("alg", "HS256").subject(usuarioId.toString())
                .claim(JwtConfig.CLAIM_PERFIL, "ADMINISTRADOR").build();
    }

    @Test
    void laAutoridadSaleDelPerfilActualYNoDelClaim() {
        when(authService.perfilActual(usuarioId)).thenReturn(Optional.of(Perfil.RECEPCIONISTA));

        var autenticado = config.jwtAuthenticationConverter(authService).convert(jwt());

        assertThat(autenticado.getName()).isEqualTo(usuarioId.toString());
        assertThat(autenticado.getAuthorities()).extracting(GrantedAuthority::getAuthority)
                .contains("ROLE_RECEPCIONISTA").doesNotContain("ROLE_ADMINISTRADOR");
        verify(authService).perfilActual(usuarioId);
    }

    @Test
    void unUsuarioInexistenteOInactivoInvalidaElToken() {
        when(authService.perfilActual(usuarioId)).thenReturn(Optional.empty());
        var convertidor = config.jwtAuthenticationConverter(authService);
        assertThatExceptionOfType(InvalidBearerTokenException.class).isThrownBy(() -> convertidor.convert(jwt()));
    }

    /** Un fallo de la base no es culpa del token: no debe responderse como credencial inválida. */
    @Test
    void siLaBaseNoRespondeElErrorEsDelServidor() {
        var convertidor = config.jwtAuthenticationConverter(authService);
        for (RuntimeException fallo : List.of(new DataAccessResourceFailureException("base caída"),
                new CannotCreateTransactionException("sin conexión"))) {
            when(authService.perfilActual(usuarioId)).thenThrow(fallo);
            assertThatExceptionOfType(UsuarioNoVerificableException.class)
                    .isThrownBy(() -> convertidor.convert(jwt())).withCause(fallo);
            reset(authService);
        }
    }
}
