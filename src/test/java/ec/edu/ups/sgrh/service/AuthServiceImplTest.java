package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.config.JwtConfig;
import ec.edu.ups.sgrh.exception.AccesoNoAutorizadoException;
import ec.edu.ups.sgrh.model.Perfil;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.UsuarioRepository;
import ec.edu.ups.sgrh.request.LoginRequest;
import ec.edu.ups.sgrh.response.LoginResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

import javax.crypto.SecretKey;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.temporal.ChronoUnit;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AuthServiceImplTest {

    private static final String CLAVE = "ClaveSegura2026";
    private static final PasswordEncoder BCRYPT = new BCryptPasswordEncoder(4);

    private final Instant ahora = Instant.now().truncatedTo(ChronoUnit.SECONDS);
    private UsuarioRepository repo;
    private RegistroBitacoraService bitacora;
    private PasswordEncoder encoder;
    private JwtDecoder decoder;
    private AuthServiceImpl service;
    private Usuario usuario;

    @BeforeEach
    void preparar() {
        JwtConfig config = new JwtConfig();
        SecretKey clave = config.claveJwt("clave-de-prueba-de-al-menos-32-caracteres!!");
        decoder = config.jwtDecoder(clave);
        repo = mock(UsuarioRepository.class);
        bitacora = mock(RegistroBitacoraService.class);
        encoder = spy(BCRYPT);
        service = new AuthServiceImpl(repo, encoder, config.jwtEncoder(clave),
                Clock.fixed(ahora, ZoneId.of("America/Guayaquil")), Duration.ofHours(8), bitacora);

        usuario = new Usuario();
        usuario.setId(UUID.randomUUID());
        usuario.setUsuario("mlopez");
        usuario.setClaveHash(BCRYPT.encode(CLAVE));
        usuario.setPerfil(Perfil.RECEPCIONISTA);
        usuario.setActivo(true);
        when(repo.findByUsuario("mlopez")).thenReturn(Optional.of(usuario));
        when(repo.findById(usuario.getId())).thenReturn(Optional.of(usuario));
        // Simula el UPDATE atómico de la base de datos.
        doAnswer(inv -> {
            if (usuario.getIntentosFallidos() < (int) inv.getArgument(1)) {
                usuario.setIntentosFallidos(usuario.getIntentosFallidos() + 1);
                return 1;
            }
            return 0;
        }).when(repo).incrementarIntentosFallidos(any(UUID.class), anyInt());
    }

    @Test
    void loginCorrectoEmiteJwtHs256DeOchoHorasConPerfil() {
        LoginResponse r = service.login(new LoginRequest("mlopez", CLAVE));

        assertEquals("Bearer", r.tipo());
        assertEquals(ahora.plus(Duration.ofHours(8)), r.expiraEn());
        Jwt jwt = decoder.decode(r.token());
        assertEquals("HS256", jwt.getHeaders().get("alg"));
        assertEquals(usuario.getId().toString(), jwt.getSubject());
        assertEquals("RECEPCIONISTA", jwt.getClaimAsString(JwtConfig.CLAIM_PERFIL));
        assertEquals(ahora.plus(Duration.ofHours(8)), jwt.getExpiresAt());
    }

    @Test
    void usuarioInexistenteDevuelveAccesoNoAutorizado() {
        AccesoNoAutorizadoException ex = assertThrows(AccesoNoAutorizadoException.class,
                () -> service.login(new LoginRequest("nadie", CLAVE)));
        assertEquals("Acceso no autorizado", ex.getMessage());
    }

    @Test
    void claveIncorrectaSumaUnIntentoFallido() {
        assertThrows(AccesoNoAutorizadoException.class,
                () -> service.login(new LoginRequest("mlopez", "otraClave123")));
        verify(repo).incrementarIntentosFallidos(usuario.getId(), Usuario.MAX_INTENTOS_FALLIDOS);
        assertEquals(1, usuario.getIntentosFallidos());
    }

    @Test
    void cincoIntentosFallidosBloqueanLaCuentaAunqueLuegoLaClaveSeaCorrecta() {
        for (int i = 0; i < 5; i++) {
            assertThrows(AccesoNoAutorizadoException.class,
                    () -> service.login(new LoginRequest("mlopez", "otraClave123")));
        }
        assertEquals(5, usuario.getIntentosFallidos());
        assertEquals(true, usuario.isBloqueado());

        assertThrows(AccesoNoAutorizadoException.class, () -> service.login(new LoginRequest("mlopez", CLAVE)));
        verify(repo, times(5)).incrementarIntentosFallidos(any(UUID.class), anyInt());
    }

    @Test
    void elQuintoIntentoFallidoRegistraBloquearANombreDeSistema() {
        for (int i = 1; i <= 4; i++) {
            assertThrows(AccesoNoAutorizadoException.class,
                    () -> service.login(new LoginRequest("mlopez", "otraClave123")));
        }
        verify(bitacora, never()).registrar(any(), anyString(), anyString(), anyString());

        assertThrows(AccesoNoAutorizadoException.class,
                () -> service.login(new LoginRequest("mlopez", "otraClave123")));
        verify(bitacora, times(1)).registrar(Usuario.ID_SISTEMA, AccionBitacora.BLOQUEAR, "Usuario",
                usuario.getId().toString());

        // Ya bloqueada: más intentos no vuelven a registrar el bloqueo.
        assertThrows(AccesoNoAutorizadoException.class,
                () -> service.login(new LoginRequest("mlopez", "otraClave123")));
        verify(bitacora, times(1)).registrar(any(), anyString(), anyString(), anyString());
    }

    @Test
    void usuarioInexistenteEjecutaBcryptContraUnHashFicticio() {
        assertThrows(AccesoNoAutorizadoException.class, () -> service.login(new LoginRequest("nadie", CLAVE)));
        verify(encoder).matches(eq(CLAVE), anyString());
        verify(repo, never()).incrementarIntentosFallidos(any(UUID.class), anyInt());
    }

    @Test
    void usuarioInactivoNoIniciaSesionConClaveCorrecta() {
        usuario.setActivo(false);
        assertThrows(AccesoNoAutorizadoException.class, () -> service.login(new LoginRequest("mlopez", CLAVE)));
        verify(repo, never()).incrementarIntentosFallidos(any(UUID.class), anyInt());
    }

    @Test
    void loginCorrectoReiniciaIntentosFallidosPrevios() {
        usuario.setIntentosFallidos(3);
        service.login(new LoginRequest("mlopez", CLAVE));
        assertEquals(0, usuario.getIntentosFallidos());
        verify(repo).save(usuario);
    }

    /** A-05: es lo que se consulta en cada petición con token. */
    @Test
    void elPerfilActualSoloExisteSiElUsuarioEstaActivo() {
        assertThat(service.perfilActual(usuario.getId())).contains(Perfil.RECEPCIONISTA);
        usuario.setPerfil(Perfil.CONTADOR);
        assertThat(service.perfilActual(usuario.getId())).contains(Perfil.CONTADOR);
        usuario.setActivo(false);
        assertThat(service.perfilActual(usuario.getId())).isEmpty();
        assertThat(service.perfilActual(UUID.randomUUID())).isEmpty();
    }

    /** El bloqueo impide iniciar sesión, pero no cierra las sesiones abiertas. */
    @Test
    void unaCuentaBloqueadaConservaSuPerfilActual() {
        usuario.setIntentosFallidos(Usuario.MAX_INTENTOS_FALLIDOS);
        assertThat(service.perfilActual(usuario.getId())).contains(Perfil.RECEPCIONISTA);
    }

    /** Otra petición bloqueó la cuenta primero: el UPDATE no afecta filas y no se repite la bitácora. */
    @Test
    void siElIntentoNoSeSumaNoSeRegistraOtroBloqueo() {
        doReturn(0).when(repo).incrementarIntentosFallidos(any(UUID.class), anyInt());
        assertThatExceptionOfType(AccesoNoAutorizadoException.class)
                .isThrownBy(() -> service.login(new LoginRequest("mlopez", "otraClave123")));
        verifyNoInteractions(bitacora);
    }
}
