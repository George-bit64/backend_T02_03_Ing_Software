package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import ec.edu.ups.sgrh.repository.RegistroBitacoraRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.Stream;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integración del Módulo 5 contra PostgreSQL 16 real (Testcontainers): migración V5, tipos de
 * habitación, habitaciones, tarifas sin superposición, permisos y bitácora. Cada prueba crea su
 * propio tipo de habitación.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class Modulo5IntegracionTest {

    private static final String TIPOS = "/api/v1/tipos-habitacion";
    private static final String HABITACIONES = "/api/v1/habitaciones";
    private static final String TARIFAS = "/api/v1/tarifas";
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
    private RegistroBitacoraRepository bitacoraRepository;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transacciones;

    private static RequestPostProcessor perfil(String perfil) {
        return jwt().jwt(j -> j.subject(ID_ADMIN)).authorities(new SimpleGrantedAuthority("ROLE_" + perfil));
    }

    private ResultActions enviar(MockHttpServletRequestBuilder peticion, String cuerpo) throws Exception {
        return mvc.perform(peticion.with(perfil("ADMINISTRADOR")).contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo));
    }

    private ResultActions pedir(MockHttpServletRequestBuilder peticion) throws Exception {
        return mvc.perform(peticion.with(perfil("ADMINISTRADOR")));
    }

    private String crear(String ruta, String cuerpo) throws Exception {
        String respuesta = enviar(post(ruta), cuerpo).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        return JsonPath.read(respuesta, "$.data[0].id");
    }

    private static String tipo(String nombre) {
        return """
                {"nombre":"%s","capacidadMaxima":2,"descripcion":"Dos camas"}""".formatted(nombre);
    }

    private static String habitacion(String tipoId, String numero) {
        return """
                {"tipoId":"%s","numero":"%s","piso":1}""".formatted(tipoId, numero);
    }

    private static String tarifa(String tipoId, String inicio, String fin) {
        return """
                {"tipoId":"%s","temporada":"Alta","fechaInicio":"%s","fechaFin":"%s","precioNoche":85.5}"""
                .formatted(tipoId, inicio, fin);
    }

    private List<String> acciones(String entidad, String id) {
        return bitacoraRepository.findByEntidadAndIdEntidadOrderByFechaHoraAsc(entidad, id).stream()
                .map(r -> r.getAccion()).toList();
    }

    @ParameterizedTest
    @CsvSource({
            "ADMINISTRADOR, 200, 200, 200",
            "RECEPCIONISTA, 200, 200, 200",
            "AMA_DE_LLAVES, 403, 200, 403",
            "GERENTE,       403, 403, 403",
            "CONTADOR,      403, 403, 403"
    })
    void consultaSegunPerfil(String perfil, int tipos, int habitaciones, int tarifas) throws Exception {
        mvc.perform(get(TIPOS).with(perfil(perfil))).andExpect(status().is(tipos));
        mvc.perform(get(HABITACIONES).with(perfil(perfil))).andExpect(status().is(habitaciones));
        mvc.perform(get(TARIFAS).with(perfil(perfil))).andExpect(status().is(tarifas));
        UUID id = UUID.randomUUID();
        mvc.perform(get(TIPOS + "/" + id).with(perfil(perfil))).andExpect(status().is(tipos == 200 ? 404 : 403));
        mvc.perform(get(HABITACIONES + "/" + id).with(perfil(perfil)))
                .andExpect(status().is(habitaciones == 200 ? 404 : 403));
        mvc.perform(get(TARIFAS + "/" + id).with(perfil(perfil)))
                .andExpect(status().is(tarifas == 200 ? 404 : 403));
    }

    @ParameterizedTest
    @ValueSource(strings = {"RECEPCIONISTA", "AMA_DE_LLAVES", "GERENTE", "CONTADOR"})
    void soloElAdministradorCreaEditaYCambiaElMantenimiento(String perfil) throws Exception {
        String id = "/" + UUID.randomUUID();
        for (MockHttpServletRequestBuilder peticion : List.of(
                post(TIPOS).content(tipo("X")), put(TIPOS + id).content(tipo("X")),
                post(HABITACIONES).content(habitacion(UUID.randomUUID().toString(), "X")),
                put(HABITACIONES + id).content(habitacion(UUID.randomUUID().toString(), "X")),
                patch(HABITACIONES + id + "/mantenimiento").content("{\"mantenimiento\":true}"),
                post(TARIFAS).content(tarifa(UUID.randomUUID().toString(), "2027-01-01", "2027-01-02")),
                put(TARIFAS + id).content(tarifa(UUID.randomUUID().toString(), "2027-01-01", "2027-01-02")))) {
            mvc.perform(peticion.with(perfil(perfil)).contentType(MediaType.APPLICATION_JSON))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.data").isEmpty())
                    .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
        }
    }

    @Test
    void sinTokenEs401YNoHayDelete() throws Exception {
        for (String ruta : List.of(TIPOS, HABITACIONES, TARIFAS)) {
            mvc.perform(get(ruta)).andExpect(status().isUnauthorized());
            pedir(delete(ruta + "/" + UUID.randomUUID())).andExpect(status().isMethodNotAllowed());
        }
    }

    @Test
    void tipoDuplicadoSinDistinguirMayusculasDevuelve409() throws Exception {
        String id = crear(TIPOS, tipo("Duplicado Ñandú"));
        String otro = crear(TIPOS, tipo("Otro tipo"));

        enviar(post(TIPOS), tipo("DUPLICADO ÑANDÚ"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].campo").value("nombre"));
        enviar(put(TIPOS + "/" + otro), tipo("duplicado ñandú")).andExpect(status().isConflict());
        enviar(put(TIPOS + "/" + id), tipo("DUPLICADO Ñandú")).andExpect(status().isOk());

        assertEquals(List.of("CREAR", "MODIFICAR"), acciones("TipoHabitacion", id));
        assertEquals(List.of("CREAR"), acciones("TipoHabitacion", otro));
    }

    @Test
    void habitacionesSeCreanDisponiblesYSeFiltran() throws Exception {
        String tipoA = crear(TIPOS, tipo("Filtro A"));
        String tipoB = crear(TIPOS, tipo("Filtro B"));
        String f1 = crear(HABITACIONES, habitacion(tipoA, "F1"));
        crear(HABITACIONES, habitacion(tipoA, "F2"));
        crear(HABITACIONES, habitacion(tipoB, "F3"));
        enviar(patch(HABITACIONES + "/" + f1 + "/mantenimiento"), "{\"mantenimiento\":true}")
                .andExpect(status().isOk());

        pedir(get(HABITACIONES).param("tipoId", tipoA))
                .andExpect(jsonPath("$.data[*].numero", contains("F1", "F2")))
                .andExpect(jsonPath("$.data[*].estado", contains("MANTENIMIENTO", "DISPONIBLE")));
        pedir(get(HABITACIONES).param("tipoId", tipoA).param("estado", "DISPONIBLE"))
                .andExpect(jsonPath("$.data[*].numero", contains("F2")));
        pedir(get(HABITACIONES).param("estado", "MANTENIMIENTO").param("size", "100"))
                .andExpect(jsonPath("$.data[?(@.numero == 'F1')]").isNotEmpty())
                .andExpect(jsonPath("$.data[?(@.numero == 'F2')]").isEmpty());
        pedir(get(HABITACIONES).param("tipoId", tipoA).param("size", "1").param("page", "1"))
                .andExpect(jsonPath("$.data[*].numero", contains("F2")));
        pedir(get(HABITACIONES).param("estado", "disponible"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("estado"));
    }

    @Test
    void habitacionDuplicadaTipoInexistenteYMantenimiento() throws Exception {
        String tipoId = crear(TIPOS, tipo("Mantenible"));
        String id = crear(HABITACIONES, habitacion(tipoId, "M1"));
        String ruta = HABITACIONES + "/" + id;

        enviar(post(HABITACIONES), habitacion(tipoId, "M1"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].campo").value("numero"));
        enviar(post(HABITACIONES), habitacion(UUID.randomUUID().toString(), "M2"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("tipoId"));

        enviar(patch(ruta + "/mantenimiento"), "{\"mantenimiento\":false}").andExpect(status().isConflict());
        enviar(patch(ruta + "/mantenimiento"), "{\"mantenimiento\":true}")
                .andExpect(jsonPath("$.data[0].estado").value("MANTENIMIENTO"));
        enviar(put(ruta), habitacion(tipoId, "M1B"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].estado").value("MANTENIMIENTO"));
        enviar(patch(ruta + "/mantenimiento"), "{\"mantenimiento\":false}")
                .andExpect(jsonPath("$.data[0].estado").value("DISPONIBLE"));
        jdbc.update("UPDATE habitacion SET estado = 'EN_LIMPIEZA' WHERE id = ?::uuid", id);
        enviar(patch(ruta + "/mantenimiento"), "{\"mantenimiento\":true}").andExpect(status().isConflict());
        enviar(patch(ruta + "/mantenimiento"), "{\"mantenimiento\":false}").andExpect(status().isConflict());

        assertEquals(List.of("CREAR", "INICIAR_MANTENIMIENTO", "MODIFICAR", "TERMINAR_MANTENIMIENTO"),
                acciones("Habitacion", id));
    }

    @Test
    void tarifasDelMismoTipoNoCompartenNiUnDia() throws Exception {
        String tipoId = crear(TIPOS, tipo("Con tarifas"));
        String otroTipo = crear(TIPOS, tipo("Con otras tarifas"));
        String julio = crear(TARIFAS, tarifa(tipoId, "2027-07-01", "2027-07-31"));

        for (String[] rango : new String[][]{{"2027-07-31", "2027-08-15"}, {"2027-06-01", "2027-07-01"},
                {"2027-07-10", "2027-07-10"}, {"2027-06-01", "2027-08-31"}}) {
            enviar(post(TARIFAS), tarifa(tipoId, rango[0], rango[1]))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.errors[0].campo").value("fechaInicio"));
        }
        String agosto = crear(TARIFAS, tarifa(tipoId, "2027-08-01", "2027-08-31"));
        crear(TARIFAS, tarifa(tipoId, "2027-06-30", "2027-06-30"));
        crear(TARIFAS, tarifa(otroTipo, "2027-07-01", "2027-07-31"));

        enviar(put(TARIFAS + "/" + agosto), tarifa(tipoId, "2027-07-31", "2027-08-31"))
                .andExpect(status().isConflict());
        enviar(put(TARIFAS + "/" + julio), tarifa(tipoId, "2027-07-02", "2027-07-31"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].fechaInicio").value("2027-07-02"))
                .andExpect(jsonPath("$.data[0].precioNoche").value(85.50));
        pedir(get(TARIFAS).param("tipoId", tipoId))
                .andExpect(jsonPath("$.data[*].fechaInicio", contains("2027-06-30", "2027-07-02", "2027-08-01")));
        assertEquals(List.of("CREAR", "MODIFICAR"), acciones("Tarifa", julio));
        assertEquals(List.of("CREAR"), acciones("Tarifa", agosto));
    }

    @Test
    void datosInvalidosDeTarifaYTipo() throws Exception {
        String tipoId = crear(TIPOS, tipo("Validaciones"));
        enviar(post(TARIFAS), tarifa(tipoId, "2027-07-02", "2027-07-01"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("fechaFin"));
        enviar(post(TARIFAS), tarifa(UUID.randomUUID().toString(), "2027-07-01", "2027-07-02"))
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("tipoId"));
        for (String precio : List.of("0", "-1", "10.555")) {
            enviar(post(TARIFAS), tarifa(tipoId, "2027-07-01", "2027-07-02").replace("85.5", precio))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].campo").value("precioNoche"));
        }
        enviar(post(TIPOS), tipo("Sin capacidad").replace(":2", ":0"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("capacidadMaxima"));
    }

    /**
     * Otra transacción ya insertó un registro en conflicto sin confirmar: la petición pasa la
     * consulta previa y la rechaza la restricción de la base.
     */
    @Test
    void lasRestriccionesDeLaBaseGarantizanLas409() throws Exception {
        String tipoId = crear(TIPOS, tipo("Simultáneo"));
        String editable = crear(TARIFAS, tarifa(tipoId, "2028-01-01", "2028-01-31"));

        assertEquals(409, chocar("INSERT INTO tipo_habitacion (nombre, capacidad_maxima, descripcion) "
                + "VALUES ('A la vez', 1, 'x')", post(TIPOS).content(tipo("A LA VEZ"))));
        assertEquals(409, chocar("INSERT INTO habitacion (tipo_id, numero, piso, estado) VALUES ('" + tipoId
                + "', 'S1', 1, 'DISPONIBLE')", post(HABITACIONES).content(habitacion(tipoId, "S1"))));
        String insertarTarifa = "INSERT INTO tarifa (tipo_id, temporada, fecha_inicio, fecha_fin, precio_noche) "
                + "VALUES ('" + tipoId + "', 'x', '%s', '%s', 10)";
        assertEquals(409, chocar(insertarTarifa.formatted("2027-01-01", "2027-01-31"),
                post(TARIFAS).content(tarifa(tipoId, "2027-01-31", "2027-02-10"))));
        assertEquals(409, chocar(insertarTarifa.formatted("2028-03-01", "2028-03-31"),
                put(TARIFAS + "/" + editable).content(tarifa(tipoId, "2028-01-01", "2028-03-01"))));

        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM tarifa WHERE tipo_id = ?::uuid", Integer.class,
                tipoId));
        assertEquals(List.of("CREAR"), acciones("Tarifa", editable));
    }

    private int chocar(String sql, MockHttpServletRequestBuilder peticion) throws Exception {
        CompletableFuture<Integer> futura = new TransactionTemplate(transacciones).execute(estado -> {
            jdbc.update(sql);
            CompletableFuture<Integer> f = CompletableFuture.supplyAsync(() -> estadoDe(peticion));
            esperarBloqueo();
            return f;
        });
        return futura.get(20, TimeUnit.SECONDS);
    }

    private int estadoDe(MockHttpServletRequestBuilder peticion) {
        try {
            return mvc.perform(peticion.with(perfil("ADMINISTRADOR")).contentType(MediaType.APPLICATION_JSON))
                    .andReturn().getResponse().getStatus();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private void esperarBloqueo() {
        Instant limite = Instant.now().plus(Duration.ofSeconds(15));
        while (jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'",
                Integer.class) == 0) {
            if (Instant.now().isAfter(limite)) {
                throw new IllegalStateException("La segunda operación no llegó a bloquearse");
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }

    /** Dos altas reales a la vez, varias rondas: siempre se guarda una y la otra recibe 409, nunca 500. */
    @Test
    void deDosTarifasSuperpuestasALaVezSoloSeGuardaUna() throws Exception {
        String tipoId = crear(TIPOS, tipo("Carrera"));
        LocalDate dia = LocalDate.of(2029, 1, 1);
        for (int ronda = 0; ronda < 20; ronda++) {
            String cuerpo = tarifa(tipoId, dia.plusDays(ronda).toString(), dia.plusDays(ronda).toString());
            CountDownLatch salida = new CountDownLatch(1);
            List<CompletableFuture<Integer>> altas = Stream.of(1, 2).map(i -> CompletableFuture.supplyAsync(() -> {
                try {
                    salida.await();
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IllegalStateException(e);
                }
                return estadoDe(post(TARIFAS).content(cuerpo));
            }, tarea -> new Thread(tarea).start())).toList();
            salida.countDown();
            assertEquals(List.of(201, 409), altas.stream().map(CompletableFuture::join).sorted().toList());
        }
        assertEquals(20, jdbc.queryForObject("SELECT count(*) FROM tarifa WHERE tipo_id = ?::uuid", Integer.class,
                tipoId));
    }

    @Test
    void swaggerDocumentaLosEndpoints() throws Exception {
        mvc.perform(get("/v3/api-docs"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + TIPOS + "'].post.responses['409']").exists())
                .andExpect(jsonPath("$.paths['" + HABITACIONES + "/{id}/mantenimiento'].patch.responses['409']")
                        .exists())
                .andExpect(jsonPath("$.paths['" + TARIFAS + "/{id}'].put.responses['422']").exists());
    }
}
