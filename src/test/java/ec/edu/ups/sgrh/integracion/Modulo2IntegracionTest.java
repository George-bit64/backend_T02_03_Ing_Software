package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import ec.edu.ups.sgrh.repository.RegistroBitacoraRepository;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integración del Módulo 2 contra PostgreSQL 16 real (Testcontainers): migración V1 con
 * ddl-auto=validate, login JWT, permisos por perfil, bloqueo, bitácora y versionado de parámetros.
 * Cierra también A-01: Swagger y /v3/api-docs responden sin token.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class Modulo2IntegracionTest {

    private static final String CLAVE_ADMIN = "AdminPrueba2026";
    private static final AtomicInteger SECUENCIA = new AtomicInteger(100);

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registro) {
        registro.add("SPRING_DATASOURCE_URL", POSTGRES::getJdbcUrl);
        registro.add("SPRING_DATASOURCE_USERNAME", POSTGRES::getUsername);
        registro.add("SPRING_DATASOURCE_PASSWORD", POSTGRES::getPassword);
        registro.add("SGRH_JWT_SECRET", () -> "clave-de-integracion-de-al-menos-32-caracteres");
        registro.add("SGRH_ADMIN_CLAVE_HASH", () -> new BCryptPasswordEncoder().encode(CLAVE_ADMIN));
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private JwtEncoder jwtEncoder;

    @Autowired
    private RegistroBitacoraRepository bitacoraRepository;

    private String login(String usuario, String clave) throws Exception {
        String cuerpo = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"" + usuario + "\",\"clave\":\"" + clave + "\"}"))
                .andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(cuerpo, "$.data[0].token");
    }

    private void loginRechazado(String usuario, String clave) throws Exception {
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"usuario\":\"" + usuario + "\",\"clave\":\"" + clave + "\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
    }

    /** Crea un usuario con datos únicos y devuelve [id, usuario]. */
    private String[] crearUsuario(String tokenAdmin, String perfil, String clave) throws Exception {
        int n = SECUENCIA.incrementAndGet();
        String usuario = "usuario" + n;
        String cedula = String.format("%010d", 1_000_000 + n);
        String cuerpo = mvc.perform(post("/api/v1/usuarios").header("Authorization", "Bearer " + tokenAdmin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombres":"Persona %d","cedula":"%s","correo":"u%d@hotel.ec",
                                 "usuario":"%s","clave":"%s","perfil":"%s"}""".formatted(n, cedula, n, usuario, clave, perfil)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].claveHash").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        return new String[]{JsonPath.read(cuerpo, "$.data[0].id"), usuario};
    }

    @Test
    void swaggerYApiDocsSonPublicos() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['/api/v1/auth/login']").exists());
        mvc.perform(get("/swagger-ui.html")).andExpect(status().is3xxRedirection());
    }

    @Test
    void sinTokenOTokenInvalidoDevuelve401() throws Exception {
        mvc.perform(get("/api/v1/usuarios"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
        mvc.perform(get("/api/v1/usuarios").header("Authorization", "Bearer token.no.valido"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
    }

    @Test
    void usuarioSistemaInactivoNoIniciaSesion() throws Exception {
        loginRechazado("sistema", "cualquierClave");
    }

    @Test
    void administradorGestionaUsuariosYRecepcionistaRecibe403() throws Exception {
        String admin = login("admin", CLAVE_ADMIN);
        String[] recep = crearUsuario(admin, "RECEPCIONISTA", "ClaveRecep2026");

        mvc.perform(get("/api/v1/usuarios").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.errors").isEmpty());

        String tokenRecep = login(recep[1], "ClaveRecep2026");
        mvc.perform(get("/api/v1/usuarios").header("Authorization", "Bearer " + tokenRecep))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errors[0].codigo").value(403))
                .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
        mvc.perform(get("/api/v1/parametros/vigente").header("Authorization", "Bearer " + tokenRecep))
                .andExpect(status().isForbidden());

        assertFalse(bitacoraRepository.findByEntidadAndIdEntidadOrderByFechaHoraAsc("Usuario", recep[0]).isEmpty());
    }

    @Test
    void claveCortaDevuelve400PorCampo() throws Exception {
        String admin = login("admin", CLAVE_ADMIN);
        mvc.perform(post("/api/v1/usuarios").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombres":"X","cedula":"0999999999","correo":"x@hotel.ec",
                                 "usuario":"corta","clave":"1234567","perfil":"CONTADOR"}"""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("clave"));
    }

    @Test
    void cincoIntentosFallidosBloqueanYSoloElAdministradorDesbloquea() throws Exception {
        String admin = login("admin", CLAVE_ADMIN);
        String[] u = crearUsuario(admin, "CONTADOR", "ClaveConta2026");

        for (int i = 0; i < 5; i++) {
            loginRechazado(u[1], "claveIncorrecta");
        }
        loginRechazado(u[1], "ClaveConta2026");
        mvc.perform(get("/api/v1/usuarios/" + u[0]).header("Authorization", "Bearer " + admin))
                .andExpect(jsonPath("$.data[0].bloqueado").value(true))
                .andExpect(jsonPath("$.data[0].intentosFallidos").value(5));

        mvc.perform(patch("/api/v1/usuarios/" + u[0] + "/desbloqueo").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].bloqueado").value(false));
        login(u[1], "ClaveConta2026");

        var acciones = bitacoraRepository.findByEntidadAndIdEntidadOrderByFechaHoraAsc("Usuario", u[0]).stream()
                .map(r -> r.getAccion()).toList();
        assertEquals(List.of("CREAR", "BLOQUEAR", "DESBLOQUEAR"), acciones);
        var bloqueo = bitacoraRepository.findByEntidadAndIdEntidadOrderByFechaHoraAsc("Usuario", u[0]).get(1);
        assertEquals("00000000-0000-0000-0000-000000000002", bloqueo.getUsuario().getId().toString());
    }

    @Test
    void elUnicoAdministradorNoSeDesactivaNiSeModificaAlUsuarioSistema() throws Exception {
        String admin = login("admin", CLAVE_ADMIN);
        String idAdmin = "00000000-0000-0000-0000-000000000001";
        mvc.perform(patch("/api/v1/usuarios/" + idAdmin + "/activacion").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"activo\":false}"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].codigo").value(409));
        mvc.perform(patch("/api/v1/usuarios/00000000-0000-0000-0000-000000000002/activacion")
                        .header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"activo\":true}"))
                .andExpect(status().isConflict());
        loginRechazado("sistema", "cualquierClave");
        login("admin", CLAVE_ADMIN);
    }

    @Test
    void usuarioDesactivadoNoIniciaSesion() throws Exception {
        String admin = login("admin", CLAVE_ADMIN);
        String[] u = crearUsuario(admin, "GERENTE", "ClaveGerente2026");
        mvc.perform(patch("/api/v1/usuarios/" + u[0] + "/activacion").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"activo\":false}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].activo").value(false));
        loginRechazado(u[1], "ClaveGerente2026");
    }

    // ---------- El token se comprueba contra la base en cada petición (A-05) ----------

    private ResultActions pedir(String ruta, String token) throws Exception {
        return mvc.perform(get(ruta).header("Authorization", "Bearer " + token));
    }

    private void activar(String admin, String id, boolean activo) throws Exception {
        mvc.perform(patch("/api/v1/usuarios/" + id + "/activacion").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"activo\":" + activo + "}"))
                .andExpect(status().isOk());
    }

    @Test
    void elTokenDejaDeValerAlDesactivarAlUsuario() throws Exception {
        String admin = login("admin", CLAVE_ADMIN);
        String[] u = crearUsuario(admin, "CONTADOR", "ClaveConta2026");
        String token = login(u[1], "ClaveConta2026");
        pedir("/api/v1/cuentas-contables", token).andExpect(status().isOk());

        activar(admin, u[0], false);
        for (String ruta : List.of("/api/v1/cuentas-contables", "/api/v1/usuarios", "/api/v1/no-existe")) {
            pedir(ruta, token).andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.data").isEmpty())
                    .andExpect(jsonPath("$.errors[0].codigo").value(401))
                    .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
        }
        activar(admin, u[0], true);
        pedir("/api/v1/cuentas-contables", token).andExpect(status().isOk());
    }

    /** El mismo token pierde los permisos del perfil anterior y gana los del nuevo. */
    @Test
    void losPermisosSonLosDelPerfilActual() throws Exception {
        String admin = login("admin", CLAVE_ADMIN);
        String[] u = crearUsuario(admin, "CONTADOR", "ClaveConta2026");
        String token = login(u[1], "ClaveConta2026");
        pedir("/api/v1/clientes", token).andExpect(status().isForbidden());

        String cedula = JsonPath.read(pedir("/api/v1/usuarios/" + u[0], admin).andReturn().getResponse()
                .getContentAsString(), "$.data[0].cedula");
        mvc.perform(put("/api/v1/usuarios/" + u[0]).header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"nombres":"Persona","cedula":"%s","correo":"x@hotel.ec","usuario":"%s",
                                 "perfil":"RECEPCIONISTA"}""".formatted(cedula, u[1])))
                .andExpect(status().isOk());
        pedir("/api/v1/cuentas-contables", token).andExpect(status().isForbidden());
        pedir("/api/v1/clientes", token).andExpect(status().isOk());
    }

    @Test
    void elBloqueoPorIntentosNoCierraLaSesionAbierta() throws Exception {
        String admin = login("admin", CLAVE_ADMIN);
        String[] u = crearUsuario(admin, "CONTADOR", "ClaveConta2026");
        String token = login(u[1], "ClaveConta2026");
        for (int i = 0; i < 5; i++) {
            loginRechazado(u[1], "claveIncorrecta");
        }
        loginRechazado(u[1], "ClaveConta2026");
        pedir("/api/v1/cuentas-contables", token).andExpect(status().isOk());
    }

    /** Token bien firmado, pero de un usuario que no está en la base. */
    @Test
    void tokenDeUsuarioInexistenteDevuelve401() throws Exception {
        String token = jwtEncoder.encode(JwtEncoderParameters.from(JwsHeader.with(MacAlgorithm.HS256).build(),
                JwtClaimsSet.builder().subject(UUID.randomUUID().toString()).claim("perfil", "ADMINISTRADOR")
                        .build())).getTokenValue();
        pedir("/api/v1/usuarios", token).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
    }

    @Test
    void cadaCambioDeParametrosCreaUnaVersionNueva() throws Exception {
        String admin = login("admin", CLAVE_ADMIN);
        String cuerpo = """
                {"nombreHotel":"Hotel Andino","ruc":"0190012345001","porcentajeIva":%s,
                 "horaCheckIn":"14:00:00","horaCheckOut":"12:00:00","horasSinPenalidad":48,
                 "porcentajePenalidad":50,"maxConsumidorFinal":50}""";
        mvc.perform(post("/api/v1/parametros").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content(cuerpo.formatted("12")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].porcentajeAnticipo").value(30.00));
        mvc.perform(post("/api/v1/parametros").header("Authorization", "Bearer " + admin)
                        .contentType(MediaType.APPLICATION_JSON).content(cuerpo.formatted("15")))
                .andExpect(status().isCreated());

        mvc.perform(get("/api/v1/parametros/vigente").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].porcentajeIva").value(15.00));
        mvc.perform(get("/api/v1/parametros").header("Authorization", "Bearer " + admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[1].porcentajeIva").value(12.00));
    }
}
