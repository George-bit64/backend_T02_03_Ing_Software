package ec.edu.ups.sgrh.config;

import ec.edu.ups.sgrh.exception.GlobalExceptionHandler;
import ec.edu.ups.sgrh.exception.MensajesError;
import ec.edu.ups.sgrh.service.AuthService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.reset;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@WebMvcTest(controllers = SeguridadYErroresWebTest.ControladorPrueba.class)
@TestPropertySource(properties = "sgrh.jwt.secreto=clave-de-prueba-de-al-menos-32-caracteres!!")
@Import({SecurityConfig.class, JwtConfig.class, RestAuthenticationEntryPoint.class, RestAccessDeniedHandler.class,
        GlobalExceptionHandler.class, SeguridadYErroresWebTest.ControladorPrueba.class})
class SeguridadYErroresWebTest {

    record DatoPrueba(@NotBlank(message = "El nombre es obligatorio") String nombre) {
    }

    @RestController
    static class ControladorPrueba {

        @GetMapping("/api/v1/pruebas")
        String listar() {
            return "ok";
        }

        @GetMapping("/api/v1/pruebas/admin")
        @PreAuthorize("hasRole('ADMINISTRADOR')")
        String soloAdministrador() {
            return "ok";
        }

        @PostMapping("/api/v1/pruebas")
        String crear(@Valid @RequestBody DatoPrueba dato) {
            return dato.nombre();
        }

        @GetMapping("/api/v1/pruebas/cabecera")
        String conCabecera(@RequestHeader("X-Prueba") String valor) {
            return valor;
        }

        @GetMapping("/api/v1/pruebas/estado")
        String conEstado() {
            throw new ResponseStatusException(HttpStatus.GONE, "detalle interno");
        }

        @GetMapping("/api/v1/pruebas/falla")
        String fallar() {
            throw new IllegalStateException("detalle interno");
        }
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtEncoder jwtEncoder;

    @MockitoBean
    private AuthService authService;

    /** Si no se puede consultar al usuario, el fallo es del servidor: no se informa como token inválido. */
    @Test
    void baseDeDatosCaidaDevuelve500YNo401() throws Exception {
        UUID id = UUID.randomUUID();
        String token = jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().subject(id.toString()).build())).getTokenValue();
        for (RuntimeException fallo : List.of(new DataAccessResourceFailureException("detalle interno"),
                new CannotCreateTransactionException("detalle interno"))) {
            when(authService.perfilActual(id)).thenThrow(fallo);
            mvc.perform(get("/api/v1/pruebas").header("Authorization", "Bearer " + token))
                    .andExpect(status().isInternalServerError())
                    .andExpect(jsonPath("$.data").isEmpty())
                    .andExpect(jsonPath("$.errors[0].codigo").value(500))
                    .andExpect(jsonPath("$.errors[0].mensaje").value(MensajesError.ERROR_INTERNO));
            reset(authService);
        }
    }

    @Test
    void sinAutenticarDevuelve401ConResponseRest() throws Exception {
        mvc.perform(get("/api/v1/pruebas"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.errors[0].codigo").value(401))
                .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
    }

    @Test
    @WithMockUser(roles = "RECEPCIONISTA")
    void perfilSinPermisoDevuelve403ConResponseRest() throws Exception {
        mvc.perform(get("/api/v1/pruebas/admin"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errors[0].codigo").value(403))
                .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
    }

    @Test
    @WithMockUser
    void validacionDevuelve400PorCampo() throws Exception {
        mvc.perform(post("/api/v1/pruebas").contentType(MediaType.APPLICATION_JSON).content("{\"nombre\":\"\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("nombre"))
                .andExpect(jsonPath("$.errors[0].mensaje").value("El nombre es obligatorio"));
    }

    @Test
    @WithMockUser
    void cuerpoMalFormadoDevuelve400() throws Exception {
        mvc.perform(post("/api/v1/pruebas").contentType(MediaType.APPLICATION_JSON).content("{no-json"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].codigo").value(400));
    }

    @Test
    @WithMockUser
    void errorNoControladoDevuelve500Generico() throws Exception {
        mvc.perform(get("/api/v1/pruebas/falla"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.errors[0].codigo").value(500))
                .andExpect(jsonPath("$.errors[0].mensaje").value(
                        MensajesError.ERROR_INTERNO));
    }

    /**
     * En @WebMvcTest no se carga springdoc ni existe el endpoint de login, así que el estado
     * exacto esperado en las rutas públicas es 404 con ResponseRest: la petición pasa la
     * seguridad (no es 401) y la resuelve GlobalExceptionHandler. Que Swagger responda 200 se
     * comprobará con @SpringBootTest y Testcontainers.
     */
    @Test
    void rutasPublicasPasanLaSeguridadYResponden404() throws Exception {
        for (String ruta : new String[]{"/api/v1/auth/login", "/v3/api-docs", "/swagger-ui.html"}) {
            mvc.perform(get(ruta))
                    .andExpect(status().isNotFound())
                    .andExpect(jsonPath("$.data").isEmpty())
                    .andExpect(jsonPath("$.errors[0].codigo").value(404))
                    .andExpect(jsonPath("$.errors[0].mensaje").value(MensajesError.RECURSO_NO_ENCONTRADO));
        }
    }

    @Test
    @WithMockUser
    void cabeceraObligatoriaFaltanteDevuelve400() throws Exception {
        mvc.perform(get("/api/v1/pruebas/cabecera"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.errors[0].codigo").value(400))
                .andExpect(jsonPath("$.errors[0].campo").value("X-Prueba"))
                .andExpect(jsonPath("$.errors[0].mensaje").value(MensajesError.CABECERA_OBLIGATORIA));
    }

    @Test
    @WithMockUser
    void responseStatusExceptionConservaSuCodigo() throws Exception {
        mvc.perform(get("/api/v1/pruebas/estado"))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.errors[0].codigo").value(410))
                .andExpect(jsonPath("$.errors[0].mensaje").value(MensajesError.SOLICITUD_INVALIDA));
    }
}
