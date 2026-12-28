package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import ec.edu.ups.sgrh.model.CuentaContable;
import ec.edu.ups.sgrh.model.TipoCuenta;
import ec.edu.ups.sgrh.repository.CuentaContableRepository;
import ec.edu.ups.sgrh.repository.RegistroBitacoraRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.util.List;
import java.util.UUID;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integración del Módulo 3 contra PostgreSQL 16 real (Testcontainers): migración V2, permisos por
 * perfil, plan de cuentas, reglas contables y bitácora. Cada prueba usa códigos propios.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class Modulo3IntegracionTest {

    private static final String CUENTAS = "/api/v1/cuentas-contables";
    private static final String REGLAS = "/api/v1/reglas-contables";
    private static final String ID_ADMIN = "00000000-0000-0000-0000-000000000001";

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registro) {
        registro.add("SPRING_DATASOURCE_URL", POSTGRES::getJdbcUrl);
        registro.add("SPRING_DATASOURCE_USERNAME", POSTGRES::getUsername);
        registro.add("SPRING_DATASOURCE_PASSWORD", POSTGRES::getPassword);
        registro.add("SGRH_JWT_SECRET", () -> "clave-de-integracion-de-al-menos-32-caracteres");
        registro.add("SGRH_ADMIN_CLAVE_HASH", () -> new BCryptPasswordEncoder().encode("AdminPrueba2026"));
    }

    @Autowired
    private MockMvc mvc;

    @Autowired
    private CuentaContableRepository cuentaRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private RegistroBitacoraRepository bitacoraRepository;

    private static RequestPostProcessor perfil(String perfil) {
        return jwt().jwt(j -> j.subject(ID_ADMIN)).authorities(new SimpleGrantedAuthority("ROLE_" + perfil));
    }

    private ResultActions enviar(MockHttpServletRequestBuilder peticion, String cuerpo) throws Exception {
        return mvc.perform(peticion.with(perfil("CONTADOR")).contentType(MediaType.APPLICATION_JSON).content(cuerpo));
    }

    private ResultActions pedir(MockHttpServletRequestBuilder peticion) throws Exception {
        return mvc.perform(peticion.with(perfil("CONTADOR")));
    }

    private static String cuenta(String codigo, String padre, boolean esMovimiento) {
        return """
                {"codigo":"%s","cuentaPadreCodigo":%s,"nombre":"Cuenta %s","tipo":"ACTIVO","esMovimiento":%s}"""
                .formatted(codigo, padre == null ? "null" : "\"" + padre + "\"", codigo, esMovimiento);
    }

    private void crearCuenta(String codigo, String padre, boolean esMovimiento) throws Exception {
        enviar(post(CUENTAS), cuenta(codigo, padre, esMovimiento)).andExpect(status().isCreated());
    }

    private static String regla(String debe, String haber) {
        return """
                {"operacion":"PAGO","formaPago":"EFECTIVO","cuentaDebeCodigo":"%s","cuentaHaberCodigo":"%s"}"""
                .formatted(debe, haber);
    }

    private List<String> acciones(String entidad, String id) {
        return bitacoraRepository.findByEntidadAndIdEntidadOrderByFechaHoraAsc(entidad, id).stream()
                .map(r -> r.getAccion()).toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GERENTE", "RECEPCIONISTA", "AMA_DE_LLAVES"})
    void otrosPerfilesReciben403(String perfil) throws Exception {
        for (MockHttpServletRequestBuilder peticion : List.of(get(CUENTAS), get(CUENTAS + "/1"),
                delete(CUENTAS + "/1"), get(REGLAS),
                post(CUENTAS).contentType(MediaType.APPLICATION_JSON).content(cuenta("99", null, true)),
                post(REGLAS).contentType(MediaType.APPLICATION_JSON).content(regla("1", "2")))) {
            mvc.perform(peticion.with(perfil(perfil)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.data").isEmpty())
                    .andExpect(jsonPath("$.errors[0].codigo").value(403))
                    .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
        }
    }

    @Test
    void administradorYContadorTienenAccesoYSinTokenEs401() throws Exception {
        for (String ruta : List.of(CUENTAS, REGLAS)) {
            mvc.perform(get(ruta).with(perfil("ADMINISTRADOR"))).andExpect(status().isOk());
            mvc.perform(get(ruta).with(perfil("CONTADOR"))).andExpect(status().isOk());
            mvc.perform(get(ruta)).andExpect(status().isUnauthorized());
        }
    }

    @Test
    void codigoDuplicadoDevuelve409() throws Exception {
        crearCuenta("10", null, false);
        enviar(post(CUENTAS), cuenta("10", null, true))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].campo").value("codigo"));
    }

    /** Dos altas simultáneas: la segunda no debe sobrescribir a la primera aunque pase la consulta previa. */
    @Test
    void guardarUnaCuentaNuevaConCodigoExistenteFallaEnLaBase() throws Exception {
        crearCuenta("11", null, false);
        CuentaContable repetida = new CuentaContable();
        repetida.setCodigo("11");
        repetida.setNombre("Otra");
        repetida.setTipo(TipoCuenta.GASTO);

        assertThrows(DataIntegrityViolationException.class, () -> cuentaRepository.save(repetida));
        assertEquals("Cuenta 11", cuentaRepository.findById("11").orElseThrow().getNombre());
    }

    @Test
    void datosInvalidosDevuelven400PorCampo() throws Exception {
        enviar(post(CUENTAS), """
                {"codigo":"1..a","nombre":"X","tipo":"ACTIVO","esMovimiento":true}""")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("codigo"));
        enviar(post(REGLAS), "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(3));
    }

    @ParameterizedTest
    @ValueSource(strings = {"pago", "PAGO_RESERVA", " PAGO", ""})
    void operacionNoAdmitidaDevuelve400ConSuCampo(String operacion) throws Exception {
        enviar(post(REGLAS), regla("1", "2").replace("\"PAGO\"", "\"" + operacion + "\""))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(1))
                .andExpect(jsonPath("$.errors[0].campo").value("operacion"));
    }

    @Test
    void lasCuentasDeMovimientoSonHojasYElCodigoSigueAlPadre() throws Exception {
        crearCuenta("50", null, false);
        crearCuenta("50.1", "50", true);

        enviar(post(CUENTAS), cuenta("51.1", "50", true))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("cuentaPadreCodigo"));
        enviar(post(CUENTAS), cuenta("50.1.01", "50.1", true))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("cuentaPadreCodigo"));
        enviar(put(CUENTAS + "/50"), """
                {"nombre":"X","tipo":"ACTIVO","esMovimiento":true}""")
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].campo").value("esMovimiento"));
    }

    @Test
    void jerarquiaOrdenadaPorCodigo() throws Exception {
        crearCuenta("20", null, false);
        crearCuenta("20.10", "20", true);
        crearCuenta("20.1", "20", false);
        crearCuenta("20.1.01", "20.1", true);

        pedir(get(CUENTAS + "/20/subcuentas"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].codigo", contains("20.1", "20.10")))
                .andExpect(jsonPath("$.data[0].cuentaPadreCodigo").value("20"));
        pedir(get(CUENTAS).param("size", "100"))
                .andExpect(jsonPath("$.data[?(@.codigo =~ /20.*/)].codigo",
                        contains("20", "20.1", "20.1.01", "20.10")));
        pedir(get(CUENTAS).param("soloRaices", "true").param("size", "100"))
                .andExpect(jsonPath("$.data[?(@.codigo == '20')]").isNotEmpty())
                .andExpect(jsonPath("$.data[?(@.codigo == '20.1')]").isEmpty());
        pedir(get(CUENTAS + "/20.1.01"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].codigo").value("20.1.01"));
    }

    @Test
    void editarDesactivarYEliminarCuentaQuedaEnBitacora() throws Exception {
        crearCuenta("30", null, false);
        crearCuenta("30.1", "30", true);

        pedir(delete(CUENTAS + "/30")).andExpect(status().isConflict());
        enviar(put(CUENTAS + "/30"), """
                {"cuentaPadreCodigo":"30.1","nombre":"X","tipo":"ACTIVO","esMovimiento":false}""")
                .andExpect(status().isUnprocessableContent());
        enviar(put(CUENTAS + "/30.1"), """
                {"cuentaPadreCodigo":"30","nombre":"Bancos","tipo":"ACTIVO","esMovimiento":true}""")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].nombre").value("Bancos"));
        enviar(patch(CUENTAS + "/30.1/activacion"), "{\"activo\":false}")
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].activo").value(false));
        pedir(delete(CUENTAS + "/30.1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data").isEmpty())
                .andExpect(jsonPath("$.errors").isEmpty());
        pedir(get(CUENTAS + "/30.1")).andExpect(status().isNotFound());

        assertEquals(List.of("CREAR", "MODIFICAR", "DESACTIVAR", "ELIMINAR"), acciones("CuentaContable", "30.1"));
        assertEquals(List.of("CREAR"), acciones("CuentaContable", "30"));
    }

    @Test
    void reglaExigeCuentasDeMovimientoYProtegeSusCuentas() throws Exception {
        crearCuenta("40", null, false);
        crearCuenta("40.1", "40", true);
        crearCuenta("40.2", "40", true);

        enviar(post(REGLAS), regla("40.1", "40"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("cuentaHaberCodigo"));
        enviar(post(REGLAS), regla("40.1", "40.1"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("cuentaHaberCodigo"));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update(
                "INSERT INTO regla_contable (operacion, cuenta_debe_codigo, cuenta_haber_codigo) "
                        + "VALUES ('PAGO', '40.1', '40.1')"));
        enviar(post(REGLAS), regla("49", "40.2"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("cuentaDebeCodigo"));

        String cuerpo = enviar(post(REGLAS), regla("40.1", "40.2"))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(cuerpo, "$.data[0].id");
        enviar(put(REGLAS + "/" + id), regla("40.2", "40.1"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].cuentaDebeCodigo").value("40.2"));
        pedir(get(REGLAS + "/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].formaPago").value("EFECTIVO"));
        pedir(get(REGLAS)).andExpect(jsonPath("$.data[*].id", contains(id)));
        pedir(get(REGLAS + "/" + UUID.randomUUID())).andExpect(status().isNotFound());

        pedir(delete(CUENTAS + "/40.1")).andExpect(status().isConflict());
        pedir(delete(CUENTAS + "/40.2")).andExpect(status().isConflict());
        enviar(patch(CUENTAS + "/40.1/activacion"), "{\"activo\":false}").andExpect(status().isConflict());
        assertEquals(List.of("CREAR", "MODIFICAR"), acciones("ReglaContable", id));
    }

    @Test
    void swaggerDocumentaLosEndpoints() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + CUENTAS + "/{codigo}'].delete.responses['409']").exists())
                .andExpect(jsonPath("$.paths['" + REGLAS + "'].post.responses['422']").exists());
    }
}
