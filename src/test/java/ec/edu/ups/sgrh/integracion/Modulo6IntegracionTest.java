package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import ec.edu.ups.sgrh.repository.RegistroBitacoraRepository;
import jakarta.persistence.EntityManagerFactory;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataAccessException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mock.web.MockHttpServletResponse;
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

import java.sql.SQLException;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.hasSize;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integración del Módulo 6 contra PostgreSQL 16 real (Testcontainers): migración V6,
 * disponibilidad, reservas y protección contra la sobre-reserva (RF-12). Cada prueba usa su propio
 * año, con sus tipos y tarifas, para no compartir habitaciones disponibles con las demás.
 */
@SpringBootTest(properties = "spring.jpa.properties.hibernate.generate_statistics=true")
@AutoConfigureMockMvc
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class Modulo6IntegracionTest {

    private static final String RESERVAS = "/api/v1/reservas";
    private static final String DISPONIBILIDAD = "/api/v1/disponibilidad";
    private static final String ID_ADMIN = "00000000-0000-0000-0000-000000000001";
    private static final AtomicInteger ANIO = new AtomicInteger(2030);
    private static final AtomicInteger SECUENCIA = new AtomicInteger();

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

    @Autowired
    private EntityManagerFactory emf;

    private int anio;
    private String clienteId;
    private String parametroId;

    @BeforeEach
    void preparar() {
        anio = ANIO.getAndIncrement();
        parametroId = insertar("INSERT INTO parametro_hotel (usuario_id, vigente_desde, nombre_hotel, ruc, "
                + "porcentaje_iva, hora_check_in, hora_check_out, horas_sin_penalidad, porcentaje_penalidad, "
                + "max_consumidor_final) VALUES ('" + ID_ADMIN + "', clock_timestamp(), 'Hotel', '0190001237001', 15, "
                + "'14:00', '12:00', 48, 50, 50) RETURNING id");
        clienteId = insertar("INSERT INTO cliente (tipo_identificacion, identificacion, nombres_razon_social, "
                + "nacionalidad, telefono, correo, direccion, consentimiento) VALUES ('PASAPORTE', 'RSV"
                + SECUENCIA.incrementAndGet() + "', 'Persona Ficticia', 'x', 'x', 'x@example.com', 'x', true) "
                + "RETURNING id");
    }

    private String insertar(String sql) {
        return jdbc.queryForObject(sql, UUID.class).toString();
    }

    private String tipo(int capacidad) {
        return insertar("INSERT INTO tipo_habitacion (nombre, capacidad_maxima, descripcion) VALUES ('T"
                + SECUENCIA.incrementAndGet() + "', " + capacidad + ", 'x') RETURNING id");
    }

    private void tarifa(String tipoId, String inicio, String fin, String precio) {
        insertar("INSERT INTO tarifa (tipo_id, temporada, fecha_inicio, fecha_fin, precio_noche) VALUES ('" + tipoId
                + "', 'x', '" + dia(inicio) + "', '" + dia(fin) + "', " + precio + ") RETURNING id");
    }

    private String habitacion(String tipoId, String numero) {
        return insertar("INSERT INTO habitacion (tipo_id, numero, piso, estado) VALUES ('" + tipoId + "', '"
                + numero + "', 1, 'DISPONIBLE') RETURNING id");
    }

    /** Tipo doble con tarifa de 50.00 todo el año de la prueba y una habitación por número. */
    private List<String> dobles(String... numeros) {
        String tipoId = tipo(2);
        tarifa(tipoId, "01-01", "12-31", "50");
        return Arrays.stream(numeros).map(n -> habitacion(tipoId, n)).toList();
    }

    private LocalDate dia(String mesDia) {
        return LocalDate.parse(anio + "-" + mesDia);
    }

    private static RequestPostProcessor perfil(String perfil) {
        return jwt().jwt(j -> j.subject(ID_ADMIN)).authorities(new SimpleGrantedAuthority("ROLE_" + perfil));
    }

    private String cuerpo(List<String> habitacionIds, String llegada, String salida, int adultos) {
        return """
                {"clienteId":"%s","habitacionIds":[%s],"fechaLlegada":"%s","fechaSalida":"%s",
                 "adultos":%d,"ninos":0,"canal":"MOSTRADOR","observaciones":"Dato privado"}""".formatted(clienteId,
                habitacionIds.stream().map(h -> "\"" + h + "\"").collect(Collectors.joining(",")),
                dia(llegada), dia(salida), adultos);
    }

    private ResultActions reservar(String cuerpo) throws Exception {
        return mvc.perform(post(RESERVAS).with(perfil("RECEPCIONISTA")).contentType(MediaType.APPLICATION_JSON)
                .content(cuerpo));
    }

    private String crear(List<String> habitacionIds, String llegada, String salida) throws Exception {
        return JsonPath.read(reservar(cuerpo(habitacionIds, llegada, salida, 1)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data[0].id");
    }

    private ResultActions disponibilidad(String llegada, String salida, int huespedes) throws Exception {
        return pedir(get(DISPONIBILIDAD).param("llegada", dia(llegada).toString())
                .param("salida", dia(salida).toString()).param("huespedes", String.valueOf(huespedes)));
    }

    private ResultActions pedir(MockHttpServletRequestBuilder peticion) throws Exception {
        return mvc.perform(peticion.with(perfil("RECEPCIONISTA")));
    }

    private int activas(List<String> habitacionIds) {
        return jdbc.queryForObject("SELECT count(*) FROM reserva_habitacion WHERE activa AND habitacion_id IN ("
                + habitacionIds.stream().map(h -> "'" + h + "'").collect(Collectors.joining(",")) + ")", Integer.class);
    }

    /** Ejecuta las tareas a la vez, cada una en su hilo. */
    private static <T> List<T> aLaVez(List<Supplier<T>> tareas) {
        CountDownLatch salida = new CountDownLatch(1);
        List<CompletableFuture<T>> futuras = tareas.stream().map(t -> CompletableFuture.supplyAsync(() -> {
            try {
                salida.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
            return t.get();
        }, tarea -> new Thread(tarea).start())).toList();
        salida.countDown();
        return futuras.stream().map(f -> f.orTimeout(30, TimeUnit.SECONDS).join()).toList();
    }

    private MockHttpServletResponse respuesta(String cuerpo) {
        try {
            MockHttpServletResponse r = reservar(cuerpo).andReturn().getResponse();
            r.setCharacterEncoding("UTF-8");
            return r;
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static void unaGanaYOtraNoDisponible(List<MockHttpServletResponse> respuestas) throws Exception {
        assertEquals(List.of(201, 409), respuestas.stream().map(MockHttpServletResponse::getStatus).sorted().toList());
        for (MockHttpServletResponse r : respuestas) {
            if (r.getStatus() == 409) {
                assertEquals("Habitación no disponible",
                        JsonPath.read(r.getContentAsString(), "$.errors[0].mensaje"));
            }
        }
    }

    // ---------- Sobre-reserva (RF-12) ----------

    @Test
    void deDosPeticionesSimultaneasSoloSeGuardaUna() throws Exception {
        List<String> h = dobles("S1");
        for (int ronda = 0; ronda < 15; ronda++) {
            LocalDate llegada = dia("02-01").plusDays(ronda * 3L);
            String a = cuerpo(h, "01-01", "01-02", 1).replace(dia("01-01").toString(), llegada.toString())
                    .replace(dia("01-02").toString(), llegada.plusDays(2).toString());
            String b = a.replace(llegada.plusDays(2).toString(), llegada.plusDays(3).toString());
            unaGanaYOtraNoDisponible(aLaVez(List.of(() -> respuesta(a), () -> respuesta(b))));
        }
        assertEquals(15, activas(h));
    }

    @Test
    void variasHabitacionesPedidasEnOrdenCruzadoNoSeInterbloquean(CapturedOutput salida) throws Exception {
        List<String> h = dobles("C1", "C2", "C3");
        for (int ronda = 0; ronda < 15; ronda++) {
            String llegada = dia("03-01").plusDays(ronda).toString().substring(5);
            String fin = dia("03-01").plusDays(ronda + 1L).toString().substring(5);
            String a = cuerpo(h, llegada, fin, 1);
            String b = cuerpo(h.reversed(), llegada, fin, 1);
            unaGanaYOtraNoDisponible(aLaVez(List.of(() -> respuesta(a), () -> respuesta(b))));
        }
        assertEquals(45, activas(h));
        assertFalse(salida.getAll().contains("deadlock"), "el orden fijo debe evitar el interbloqueo");
    }

    /** Dos transacciones que insertan sin pasar por el service: la garantía es solo ex_sin_solape. */
    @Test
    void deDosInsercionesDirectasSoloSeGuardaUna() {
        List<String> h = dobles("D1");
        for (int ronda = 0; ronda < 10; ronda++) {
            LocalDate llegada = dia("04-01").plusDays(ronda * 3L);
            Supplier<String> insercion = () -> {
                try {
                    new TransactionTemplate(transacciones).executeWithoutResult(
                            e -> insertarReserva(h.getFirst(), llegada, llegada.plusDays(2)));
                    return "ok";
                } catch (DataAccessException e) {
                    return ((SQLException) e.getMostSpecificCause()).getSQLState();
                }
            };
            List<String> resultados = aLaVez(List.of(insercion, insercion));
            assertEquals(1, resultados.stream().filter("ok"::equals).count(), resultados::toString);
            assertTrue(resultados.stream().allMatch(r -> List.of("ok", "23P01", "40P01").contains(r)),
                    resultados::toString);
        }
        assertEquals(10, activas(h));
    }

    private void insertarReserva(String habitacionId, LocalDate llegada, LocalDate salida) {
        String reservaId = insertar("INSERT INTO reserva (cliente_id, usuario_id, parametro_id, codigo, fecha_llegada, "
                + "fecha_salida, adultos, ninos, canal, estado, observaciones) VALUES ('" + clienteId + "', '"
                + ID_ADMIN + "', '" + parametroId + "', 'D" + SECUENCIA.incrementAndGet() + "', '" + llegada + "', '"
                + salida + "', 1, 0, 'CORREO', 'PENDIENTE', '') RETURNING id");
        jdbc.update("INSERT INTO reserva_habitacion (reserva_id, habitacion_id, fecha_llegada, fecha_salida) "
                + "VALUES (?::uuid, ?::uuid, ?, ?)", reservaId, habitacionId, llegada, salida);
    }

    /** Una inserción directa sin confirmar choca con una petición que ya comprobó la disponibilidad. */
    @Test
    void unaInsercionDirectaSinConfirmarDevuelveNoDisponible() throws Exception {
        List<String> h = dobles("I1");
        String cuerpo = cuerpo(h, "05-02", "05-04", 1);
        CompletableFuture<MockHttpServletResponse> futura = new TransactionTemplate(transacciones).execute(estado -> {
            insertarReserva(h.getFirst(), dia("05-01"), dia("05-03"));
            CompletableFuture<MockHttpServletResponse> f = CompletableFuture.supplyAsync(() -> respuesta(cuerpo));
            esperarBloqueo();
            return f;
        });
        MockHttpServletResponse r = futura.get(20, TimeUnit.SECONDS);
        assertEquals(409, r.getStatus());
        assertEquals("Habitación no disponible", JsonPath.read(r.getContentAsString(), "$.errors[0].mensaje"));
        assertEquals(1, activas(h));
    }

    private void esperarBloqueo() {
        Instant limite = Instant.now().plus(Duration.ofSeconds(15));
        while (jdbc.queryForObject("SELECT count(*) FROM pg_stat_activity WHERE wait_event_type = 'Lock'",
                Integer.class) == 0) {
            if (Instant.now().isAfter(limite)) {
                throw new IllegalStateException("La petición no llegó a bloquearse");
            }
            try {
                Thread.sleep(50);
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                throw new IllegalStateException(e);
            }
        }
    }

    // ---------- Creación ----------

    @Test
    void creaPendienteConPreciosCopiadosBitacoraYSinDatosEnElLog(CapturedOutput salida) throws Exception {
        String tipoId = tipo(2);
        tarifa(tipoId, "06-01", "06-30", "50.10");
        tarifa(tipoId, "07-01", "07-31", "80");
        String h = habitacion(tipoId, "P1");

        String json = reservar(cuerpo(List.of(h), "06-29", "07-03", 2))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.data[0].habitaciones[0].noches[*].precio", contains(50.10, 50.10, 80.00, 80.00)))
                .andExpect(jsonPath("$.data[0].subtotal").value(260.20))
                .andExpect(jsonPath("$.data[0].iva").value(39.03))
                .andExpect(jsonPath("$.data[0].total").value(299.23))
                .andExpect(jsonPath("$.data[0].saldo").value(299.23))
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$.data[0].id");

        var fila = jdbc.queryForMap("SELECT usuario_id::text u, parametro_id::text p FROM reserva WHERE id = ?::uuid", id);
        assertEquals(ID_ADMIN, fila.get("u"));
        assertEquals(parametroId, fila.get("p"));
        assertEquals(List.of("CREAR"), bitacoraRepository.findByEntidadAndIdEntidadOrderByFechaHoraAsc("Reserva", id)
                .stream().map(r -> r.getAccion()).toList());
        assertFalse(salida.getAll().contains("Dato privado"));

        // Ni un cambio de tarifa ni una versión nueva de parámetros alteran la reserva.
        jdbc.update("UPDATE tarifa SET precio_noche = 999 WHERE tipo_id = ?::uuid", tipoId);
        jdbc.update("INSERT INTO parametro_hotel (usuario_id, vigente_desde, nombre_hotel, ruc, porcentaje_iva, "
                + "hora_check_in, hora_check_out, horas_sin_penalidad, porcentaje_penalidad, max_consumidor_final) "
                + "VALUES (?::uuid, clock_timestamp(), 'Hotel', '0190001237001', 99, '14:00', '12:00', 48, 50, 50)",
                ID_ADMIN);
        pedir(get(RESERVAS + "/" + id)).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].total").value(299.23));
    }

    @Test
    void laSalidaDeUnaPuedeSerLaLlegadaDeOtra() throws Exception {
        List<String> h = dobles("B1");
        crear(h, "08-10", "08-12");
        crear(h, "08-12", "08-14");
        crear(h, "08-08", "08-10");
        for (String[] f : new String[][]{{"08-11", "08-12"}, {"08-09", "08-11"}, {"08-01", "08-31"}}) {
            reservar(cuerpo(h, f[0], f[1], 1))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.errors[0].mensaje").value("Habitación no disponible"));
        }
        jdbc.update("UPDATE reserva_habitacion SET activa = false WHERE habitacion_id = ?::uuid", h.getFirst());
        crear(h, "08-01", "08-31");
    }

    @Test
    void reglasDeCreacion() throws Exception {
        List<String> h = dobles("R1");
        String sinTarifa = habitacion(tipo(2), "R2");
        esperar422(cuerpo(h, "01-10", "01-12", 3), null);
        esperar422(cuerpo(h, "01-10", "01-12", 0), "adultos");
        esperar422(cuerpo(h, "01-12", "01-12", 1), "fechaSalida");
        esperar422(cuerpo(h, "01-10", "01-12", 1).replace(anio + "-01-10", "2020-01-10"), "fechaLlegada");
        esperar422(cuerpo(h, "01-10", "01-12", 1).replace(clienteId, UUID.randomUUID().toString()), "clienteId");
        esperar422(cuerpo(List.of(h.getFirst(), h.getFirst()), "01-10", "01-12", 1), "habitacionIds");
        esperar422(cuerpo(List.of(UUID.randomUUID().toString()), "01-10", "01-12", 1), "habitacionIds");
        esperar422(cuerpo(List.of(sinTarifa), "01-10", "01-12", 1), "habitacionIds");
        reservar(cuerpo(List.of(), "01-10", "01-12", 1)).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("habitacionIds"));
        jdbc.update("UPDATE habitacion SET estado = 'MANTENIMIENTO' WHERE id = ?::uuid", h.getFirst());
        reservar(cuerpo(h, "01-10", "01-12", 1)).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].mensaje").value("Habitación no disponible"));
        assertEquals(0, activas(h));
    }

    private void esperar422(String cuerpo, String campo) throws Exception {
        reservar(cuerpo).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value(campo));
    }

    // ---------- Consultas ----------

    @Test
    void disponibilidadExcluyeReservadasEnMantenimientoYSinTarifa() throws Exception {
        List<String> h = dobles("A1", "A2", "A3", "A4");
        habitacion(tipo(9), "A5");
        jdbc.update("UPDATE habitacion SET estado = 'MANTENIMIENTO' WHERE id = ?::uuid", h.get(1));
        jdbc.update("UPDATE habitacion SET estado = 'OCUPADA' WHERE id = ?::uuid", h.get(2));
        jdbc.update("UPDATE habitacion SET estado = 'EN_LIMPIEZA' WHERE id = ?::uuid", h.get(3));
        crear(List.of(h.getFirst()), "09-10", "09-12");

        disponibilidad("09-11", "09-13", 4)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[*].numero", contains("A3", "A4")))
                .andExpect(jsonPath("$.data[0].capacidadMaxima").value(2))
                .andExpect(jsonPath("$.data[0].noches", hasSize(2)))
                .andExpect(jsonPath("$.data[0].subtotal").value(100.00))
                .andExpect(jsonPath("$.data[0].iva").value(15.00))
                .andExpect(jsonPath("$.data[0].total").value(115.00));
        disponibilidad("09-11", "09-13", 5).andExpect(status().isOk()).andExpect(jsonPath("$.data").isEmpty());
        disponibilidad("09-12", "09-13", 6).andExpect(jsonPath("$.data[*].numero", contains("A1", "A3", "A4")));
        pedir(get(DISPONIBILIDAD).param("llegada", dia("09-12").toString()).param("salida", dia("09-13").toString())
                .param("huespedes", "6").param("size", "2").param("page", "1"))
                .andExpect(jsonPath("$.data[*].numero", contains("A4")));

        disponibilidad("09-13", "09-13", 1).andExpect(status().isUnprocessableContent());
        disponibilidad("09-12", "09-13", 0).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("huespedes"));
        pedir(get(DISPONIBILIDAD).param("llegada", "x").param("salida", "2030-01-01").param("huespedes", "1"))
                .andExpect(status().isBadRequest());
        pedir(get(DISPONIBILIDAD)).andExpect(status().isBadRequest());
    }

    @Test
    void listaPorRangoYEstadoSinConsultasPorReserva() throws Exception {
        List<String> h = dobles("L1", "L2");
        String octubre = crear(h, "10-01", "10-04");
        String noviembre = crear(h, "11-01", "11-03");
        String diciembre = crear(h, "12-01", "12-03");
        jdbc.update("UPDATE reserva SET estado = 'CONFIRMADA' WHERE id = ?::uuid", noviembre);

        listar("10-04", "11-01").andExpect(jsonPath("$.data[*].id", contains(octubre, noviembre)))
                .andExpect(jsonPath("$.data[0].habitaciones[*].numero", contains("L1", "L2")))
                .andExpect(jsonPath("$.data[0].habitaciones[0].noches", hasSize(3)))
                .andExpect(jsonPath("$.data[0].total").value(345.00));
        listar("10-05", "10-31").andExpect(jsonPath("$.data").isEmpty());
        pedir(get(RESERVAS).param("desde", dia("01-01").toString()).param("hasta", dia("12-31").toString())
                .param("estado", "CONFIRMADA")).andExpect(jsonPath("$.data[*].id", contains(noviembre)));
        pedir(get(RESERVAS).param("estado", "otro")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("estado"));
        listar("12-31", "01-01").andExpect(status().isUnprocessableContent());

        long conUna = consultasAlListar("12-01", "12-02", 1);
        long conTres = consultasAlListar("01-01", "12-31", 3);
        assertEquals(conUna, conTres, "el número de consultas no debe crecer con las reservas");
        pedir(get(RESERVAS + "/" + diciembre)).andExpect(status().isOk());
        pedir(get(RESERVAS + "/" + UUID.randomUUID())).andExpect(status().isNotFound());
    }

    private ResultActions listar(String desde, String hasta) throws Exception {
        return pedir(get(RESERVAS).param("desde", dia(desde).toString()).param("hasta", dia(hasta).toString()));
    }

    private long consultasAlListar(String desde, String hasta, int esperadas) throws Exception {
        Statistics estadisticas = emf.unwrap(SessionFactory.class).getStatistics();
        estadisticas.clear();
        listar(desde, hasta).andExpect(jsonPath("$.data", hasSize(esperadas)));
        return estadisticas.getPrepareStatementCount();
    }

    // ---------- Permisos y documentación ----------

    @ParameterizedTest
    @CsvSource({
            "ADMINISTRADOR, 200, 200, 400",
            "RECEPCIONISTA, 200, 200, 400",
            "CONTADOR,      200, 403, 403",
            "GERENTE,       403, 403, 403",
            "AMA_DE_LLAVES, 403, 403, 403"
    })
    void permisosPorPerfil(String perfil, int consultar, int disponibilidad, int crear) throws Exception {
        mvc.perform(get(RESERVAS).with(perfil(perfil))).andExpect(status().is(consultar));
        mvc.perform(get(RESERVAS + "/" + UUID.randomUUID()).with(perfil(perfil)))
                .andExpect(status().is(consultar == 200 ? 404 : 403));
        mvc.perform(get(DISPONIBILIDAD).with(perfil(perfil)).param("llegada", dia("01-01").toString())
                .param("salida", dia("01-02").toString()).param("huespedes", "1")).andExpect(status().is(disponibilidad));
        ResultActions creacion = mvc.perform(post(RESERVAS).with(perfil(perfil))
                .contentType(MediaType.APPLICATION_JSON).content("{}")).andExpect(status().is(crear));
        if (crear == 403) {
            creacion.andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
        }
        mvc.perform(get(RESERVAS)).andExpect(status().isUnauthorized());
        mvc.perform(get(DISPONIBILIDAD)).andExpect(status().isUnauthorized());
    }

    @Test
    void swaggerDocumentaLosEndpoints() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + RESERVAS + "'].post.responses['409']").exists())
                .andExpect(jsonPath("$.paths['" + RESERVAS + "/{id}'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['" + DISPONIBILIDAD + "'].get.responses['422']").exists());
    }
}
