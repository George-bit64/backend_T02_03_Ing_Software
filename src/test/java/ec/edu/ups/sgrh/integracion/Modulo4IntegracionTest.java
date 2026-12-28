package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.TipoIdentificacion;
import ec.edu.ups.sgrh.repository.ClienteRepository;
import ec.edu.ups.sgrh.repository.RegistroBitacoraRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.PageRequest;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.TimeUnit;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsInAnyOrder;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integración del Módulo 4 contra PostgreSQL 16 real (Testcontainers): migración V3, clientes,
 * solicitudes de datos, permisos, bitácora y ausencia de datos personales en los logs. Cada prueba
 * usa identificaciones propias; todos los datos son ficticios.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class Modulo4IntegracionTest {

    private static final String CLIENTES = "/api/v1/clientes";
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
    private ClienteRepository clienteRepository;

    @Autowired
    private RegistroBitacoraRepository bitacoraRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transacciones;

    private static RequestPostProcessor perfil(String perfil) {
        return jwt().jwt(j -> j.subject(ID_ADMIN)).authorities(new SimpleGrantedAuthority("ROLE_" + perfil));
    }

    private ResultActions enviar(MockHttpServletRequestBuilder peticion, String cuerpo) throws Exception {
        return mvc.perform(peticion.with(perfil("RECEPCIONISTA")).contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo));
    }

    private ResultActions pedir(MockHttpServletRequestBuilder peticion) throws Exception {
        return mvc.perform(peticion.with(perfil("RECEPCIONISTA")));
    }

    private static String cliente(String tipo, String identificacion, String nombres) {
        return """
                {"tipoIdentificacion":"%s","identificacion":"%s","nombresRazonSocial":"%s",
                 "nacionalidad":"Ecuatoriana","telefono":"0990000000","correo":"prueba@example.com",
                 "direccion":"Calle Ficticia 123","consentimiento":true}""".formatted(tipo, identificacion, nombres);
    }

    private String crear(String tipo, String identificacion, String nombres) throws Exception {
        String cuerpo = enviar(post(CLIENTES), cliente(tipo, identificacion, nombres))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(cuerpo, "$.data[0].id");
    }

    private static Cliente entidad(String pasaporte) {
        Cliente c = new Cliente();
        c.setTipoIdentificacion(TipoIdentificacion.PASAPORTE);
        c.setIdentificacion(pasaporte);
        c.setNombresRazonSocial("Persona Ficticia");
        c.setNacionalidad("Peruana");
        c.setTelefono("0990000000");
        c.setCorreo("prueba@example.com");
        c.setDireccion("Calle Ficticia 123");
        c.setConsentimiento(true);
        return c;
    }

    private List<String> acciones(String entidad, String id) {
        return bitacoraRepository.findByEntidadAndIdEntidadOrderByFechaHoraAsc(entidad, id).stream()
                .map(r -> r.getAccion()).toList();
    }

    @ParameterizedTest
    @ValueSource(strings = {"GERENTE", "CONTADOR", "AMA_DE_LLAVES"})
    void otrosPerfilesReciben403(String perfil) throws Exception {
        String solicitudes = CLIENTES + "/" + UUID.randomUUID() + "/solicitudes-datos";
        for (MockHttpServletRequestBuilder peticion : List.of(get(CLIENTES), get(CLIENTES + "/" + UUID.randomUUID()),
                get(solicitudes), patch(solicitudes + "/" + UUID.randomUUID() + "/atencion"),
                post(CLIENTES).contentType(MediaType.APPLICATION_JSON)
                        .content(cliente("CEDULA", "0102030400", "Ana Prueba")))) {
            mvc.perform(peticion.with(perfil(perfil)))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.data").isEmpty())
                    .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
        }
    }

    @Test
    void administradorTieneAccesoSinTokenEs401YNoHayDelete() throws Exception {
        mvc.perform(get(CLIENTES).with(perfil("ADMINISTRADOR"))).andExpect(status().isOk());
        mvc.perform(get(CLIENTES)).andExpect(status().isUnauthorized());
        pedir(delete(CLIENTES + "/" + UUID.randomUUID())).andExpect(status().isMethodNotAllowed());
    }

    @Test
    void crearYEditarQuedanEnBitacoraConElUuid() throws Exception {
        String id = crear("CEDULA", "1710034065", "Beto Bitácora");
        enviar(put(CLIENTES + "/" + id), cliente("RUC", "1710034065001", "Beto Rectificado"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].identificacion").value("1710034065001"));
        pedir(get(CLIENTES + "/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].nombresRazonSocial").value("Beto Rectificado"));

        assertEquals(List.of("CREAR", "MODIFICAR"), acciones("Cliente", id));
        assertEquals(0, jdbc.queryForObject(
                "SELECT count(*) FROM registro_bitacora WHERE id_entidad LIKE '%1710034065%'", Integer.class));
    }

    @Test
    void identificacionInvalidaDevuelve422YDuplicada409() throws Exception {
        enviar(post(CLIENTES), cliente("CEDULA", "0102030405", "Ana Prueba"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("identificacion"));

        crear("PASAPORTE", "dup001", "Primera Persona");
        enviar(post(CLIENTES), cliente("PASAPORTE", "DUP001", "Segunda Persona"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].campo").value("identificacion"));
        String otro = crear("PASAPORTE", "DUP002", "Tercera Persona");
        enviar(put(CLIENTES + "/" + otro), cliente("PASAPORTE", "DUP001", "Tercera Persona"))
                .andExpect(status().isConflict());
        enviar(put(CLIENTES + "/" + otro), cliente("PASAPORTE", "DUP002", "Mismo Pasaporte"))
                .andExpect(status().isOk());
    }

    @ParameterizedTest
    @ValueSource(strings = {",\"consentimiento\":false", ",\"consentimiento\":null", ""})
    void sinConsentimientoDevuelve400AlCrearYAlEditar(String consentimiento) throws Exception {
        String cuerpo = cliente("PASAPORTE", "CONS01", "Sin Permiso")
                .replaceAll(",\\s*\"consentimiento\":true", consentimiento);
        for (MockHttpServletRequestBuilder peticion : List.of(post(CLIENTES), put(CLIENTES + "/" + UUID.randomUUID()))) {
            enviar(peticion, cuerpo)
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors.length()").value(1))
                    .andExpect(jsonPath("$.errors[0].campo").value("consentimiento"));
        }
    }

    @Test
    void laBaseTambienExigeElConsentimiento() {
        Cliente c = entidad("CONS02");
        c.setConsentimiento(false);
        assertThrows(DataIntegrityViolationException.class, () -> clienteRepository.save(c));
    }

    @Test
    void buscaPorParteDeLaIdentificacionODeLosNombres() throws Exception {
        crear("PASAPORTE", "BUS777", "Zoila Buscada Uno");
        crear("PASAPORTE", "BUS888", "Carlos Buscada Dos");

        pedir(get(CLIENTES).param("busqueda", "BUSCADA"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].identificacion", contains("BUS888", "BUS777")));
        pedir(get(CLIENTES).param("busqueda", "us777"))
                .andExpect(jsonPath("$.data[*].nombresRazonSocial", contains("Zoila Buscada Uno")));
        pedir(get(CLIENTES).param("busqueda", "buscada").param("size", "1").param("page", "1"))
                .andExpect(jsonPath("$.data[*].identificacion", contains("BUS777")));
    }

    private void busca(String texto, String... identificaciones) throws Exception {
        pedir(get(CLIENTES).param("busqueda", texto))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].identificacion", contains(identificaciones)));
    }

    @Test
    void laBusquedaPorNombresNoDistingueTildesNiMayusculas() throws Exception {
        crear("PASAPORTE", "TIL001", "Íñigo Quiñónez");
        crear("PASAPORTE", "TIL002", "PEDRO QUINONEZ");
        crear("PASAPORTE", "TIL003", "Pingüino Tíldez S.A.");

        for (String texto : List.of("quinonez", "Quiñónez", "QUIÑÓNEZ", "quiñonez")) {
            pedir(get(CLIENTES).param("busqueda", texto))
                    .andExpect(jsonPath("$.data[*].identificacion", containsInAnyOrder("TIL001", "TIL002")));
        }
        busca("iñigo", "TIL001");
        busca("PINGUINO TILDEZ", "TIL003");
        busca("til003", "TIL003");
        pedir(get(CLIENTES + "/" + clienteRepository.buscar("TIL001", PageRequest.of(0, 1)).getContent().getFirst()
                .getId())).andExpect(jsonPath("$.data[0].nombresRazonSocial").value("Íñigo Quiñónez"));
    }

    @Test
    void laBusquedaSinTildesConservaPaginacionYOrden() throws Exception {
        crear("PASAPORTE", "PAG003", "Paginación C");
        crear("PASAPORTE", "PAG001", "PAGINACION A");
        crear("PASAPORTE", "PAG002", "Paginacion B");

        for (int pagina = 0; pagina < 3; pagina++) {
            pedir(get(CLIENTES).param("busqueda", "paginación").param("size", "1")
                    .param("page", String.valueOf(pagina)))
                    .andExpect(jsonPath("$.data[*].identificacion", contains("PAG00" + (pagina + 1))));
        }
        var primera = clienteRepository.buscar("paginacion", PageRequest.of(0, 2));
        assertEquals(3, primera.getTotalElements());
        assertEquals(2, primera.getTotalPages());
    }

    @Test
    void losComodinesSeBuscanComoTexto() throws Exception {
        crear("PASAPORTE", "COM001", "Comodín 100% Real");
        crear("PASAPORTE", "COM002", "Comodín guion_bajo");
        crear("PASAPORTE", "COM003", "Comodín barra\\\\inversa");
        crear("PASAPORTE", "COM004", "Comodín 1000 guionxbajo");

        busca("comodin 100%", "COM001");
        busca("guion_bajo", "COM002");
        busca("barra\\inversa", "COM003");
        // unaccent convierte el signo de ancho completo en %: debe seguir siendo texto.
        busca("100％", "COM001");
        pedir(get(CLIENTES).param("busqueda", "comodin%real")).andExpect(jsonPath("$.data").isEmpty());
        pedir(get(CLIENTES).param("busqueda", "COM00_")).andExpect(jsonPath("$.data").isEmpty());
    }

    @Test
    void solicitudDeEliminacionSeRegistraYSeAtiendeSinBorrarAlCliente() throws Exception {
        String id = crear("PASAPORTE", "SOL001", "Sofía Solicitante");
        String otro = crear("PASAPORTE", "SOL002", "Otra Persona");
        String ruta = CLIENTES + "/" + id + "/solicitudes-datos";

        String cuerpo = enviar(post(ruta), "{\"tipo\":\"ELIMINACION\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].estado").value("PENDIENTE"))
                .andReturn().getResponse().getContentAsString();
        String solicitud = JsonPath.read(cuerpo, "$.data[0].id");
        pedir(patch(CLIENTES + "/" + otro + "/solicitudes-datos/" + solicitud + "/atencion"))
                .andExpect(status().isNotFound());
        pedir(patch(ruta + "/" + solicitud + "/atencion"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].estado").value("ATENDIDA"));
        pedir(patch(ruta + "/" + solicitud + "/atencion")).andExpect(status().isConflict());

        pedir(get(ruta)).andExpect(jsonPath("$.data[*].id", contains(solicitud)));
        pedir(get(CLIENTES + "/" + otro + "/solicitudes-datos")).andExpect(jsonPath("$.data").isEmpty());
        pedir(get(CLIENTES + "/" + id))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].identificacion").value("SOL001"));
        assertEquals(List.of("CREAR", "MODIFICAR"), acciones("SolicitudDatos", solicitud));

        enviar(post(ruta), "{}")
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("tipo"));
        enviar(post(CLIENTES + "/" + UUID.randomUUID() + "/solicitudes-datos"), "{\"tipo\":\"RECTIFICACION\"}")
                .andExpect(status().isNotFound());
    }

    /**
     * Alta simultánea: otra transacción ya insertó la identificación sin confirmar, así que la
     * petición pasa la consulta previa y choca con la restricción única. Debe responder 409 y el
     * log no debe mostrar la identificación (RNF-07).
     */
    @Test
    void altaSimultaneaDevuelve409SinDatosPersonalesEnElLog(CapturedOutput salida) throws Exception {
        String pasaporte = "SIMULT4N30";
        CompletableFuture<MvcResult> peticion = new TransactionTemplate(transacciones).execute(estado -> {
            clienteRepository.saveAndFlush(entidad(pasaporte));
            CompletableFuture<MvcResult> futura = CompletableFuture.supplyAsync(() -> {
                try {
                    return enviar(post(CLIENTES), cliente("PASAPORTE", pasaporte, "Persona Simultánea")).andReturn();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            });
            esperarBloqueo();
            return futura;
        });

        var respuesta = peticion.get(20, TimeUnit.SECONDS).getResponse();
        assertEquals(409, respuesta.getStatus());
        assertFalse(respuesta.getContentAsString().contains(pasaporte));
        assertTrue(salida.getAll().contains("uk_cliente_identificacion"), "se esperaba el aviso de Hibernate");
        assertFalse(salida.getAll().contains(pasaporte), "la identificación no debe llegar al log");
        assertFalse(salida.getAll().contains("Persona Simultánea"));
    }

    /** Espera a que la otra conexión quede bloqueada por el índice único. */
    private void esperarBloqueo() {
        Instant limite = Instant.now().plus(Duration.ofSeconds(15));
        while (jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'",
                Integer.class) == 0) {
            if (Instant.now().isAfter(limite)) {
                throw new IllegalStateException("La segunda alta no llegó a bloquearse");
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }

    @Test
    void swaggerDocumentaLosEndpoints() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + CLIENTES + "'].post.responses['422']").exists())
                .andExpect(jsonPath("$.paths['" + CLIENTES
                        + "/{id}/solicitudes-datos/{solicitudId}/atencion'].patch.responses['409']").exists());
    }
}
