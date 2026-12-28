package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import ec.edu.ups.sgrh.integration.PasarelaSRI;
import ec.edu.ups.sgrh.integration.RespuestaSRI;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.RegistroBitacoraRepository;
import ec.edu.ups.sgrh.service.FacturaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.config.FixedRateTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Duration;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.IntStream;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doReturn;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integración del Módulo 9 contra PostgreSQL 16 real (Testcontainers): migración V9, emisión y
 * envíos al SRI simulado, que autoriza salvo que la prueba indique otra cosa. Cada noche cuesta
 * 115.00 con IVA, justo el máximo para consumidor final.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class Modulo9IntegracionTest {

    private static final String RESERVAS = "/api/v1/reservas";
    private static final String FACTURAS = "/api/v1/facturas";
    private static final String CONSUMIDOR_FINAL = "{\"consumidorFinal\":true}";
    private static final String ID_ADMIN = "00000000-0000-0000-0000-000000000001";
    private static final LocalDate HOY = LocalDate.now(ZoneId.of("America/Guayaquil"));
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
    private FacturaService facturaService;

    @MockitoSpyBean
    private PasarelaSRI sri;

    private String clienteId;
    private String habitacionId;

    @BeforeEach
    void preparar() {
        // Las facturas pendientes de otra prueba no deben entrar en los reintentos de esta.
        jdbc.update("UPDATE factura SET estado = 'ERROR_ENVIO' WHERE estado IN ('GENERADA', 'PENDIENTE_ENVIO')");
        insertar("INSERT INTO parametro_hotel (usuario_id, vigente_desde, nombre_hotel, ruc, porcentaje_iva, "
                + "hora_check_in, hora_check_out, horas_sin_penalidad, porcentaje_penalidad, max_consumidor_final) "
                + "VALUES ('" + ID_ADMIN + "', clock_timestamp(), 'Hotel', '0190001237001', 15, '14:00', '12:00', "
                + "48, 50, 115) RETURNING id");
        clienteId = cliente();
        String tipoId = tipo(2);
        insertar("INSERT INTO tarifa (tipo_id, temporada, fecha_inicio, fecha_fin, precio_noche) VALUES ('" + tipoId
                + "', 'x', '" + HOY + "', '" + HOY.plusDays(90) + "', 100) RETURNING id");
        habitacionId = habitacion(tipoId, "F" + SECUENCIA.incrementAndGet());
    }

    private String cliente() {
        return insertar("INSERT INTO cliente (tipo_identificacion, identificacion, nombres_razon_social, "
                + "nacionalidad, telefono, correo, direccion, consentimiento) VALUES ('PASAPORTE', 'PRIVADO"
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

    private String habitacion(String tipoId, String numero) {
        return insertar("INSERT INTO habitacion (tipo_id, numero, piso, estado) VALUES ('" + tipoId + "', '"
                + numero + "', 1, 'DISPONIBLE') RETURNING id");
    }

    private static RequestPostProcessor perfil(String perfil) {
        return jwt().jwt(j -> j.subject(ID_ADMIN)).authorities(new SimpleGrantedAuthority("ROLE_" + perfil));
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

    private List<String> acciones(String entidad, String id) {
        return bitacoraRepository.findByEntidadAndIdEntidadOrderByFechaHoraAsc(entidad, id).stream()
                .map(r -> r.getAccion()).toList();
    }

    private ResultActions enviar(MockHttpServletRequestBuilder peticion, String perfil, String cuerpo)
            throws Exception {
        return mvc.perform(peticion.with(perfil(perfil)).contentType(MediaType.APPLICATION_JSON).content(cuerpo));
    }

    /** Crea la reserva por la API y la deja en el estado indicado, sin ocupar la habitación. */
    private String reserva(int noches, String estado) throws Exception {
        String cuerpo = """
                {"clienteId":"%s","habitacionIds":["%s"],"fechaLlegada":"%s","fechaSalida":"%s","adultos":1,
                 "ninos":0,"canal":"MOSTRADOR"}""".formatted(clienteId, habitacionId, HOY, HOY.plusDays(noches));
        String id = JsonPath.read(enviar(post(RESERVAS), "RECEPCIONISTA", cuerpo).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data[0].id");
        jdbc.update("UPDATE reserva SET estado = ? WHERE id = ?::uuid", estado, id);
        jdbc.update("UPDATE reserva_habitacion SET activa = false WHERE reserva_id = ?::uuid", id);
        return id;
    }

    private ResultActions emitir(String reservaId, String cuerpo) throws Exception {
        return enviar(post(RESERVAS + "/" + reservaId + "/facturas"), "RECEPCIONISTA", cuerpo);
    }

    /** Emite la factura de una reserva nueva y devuelve su id. */
    private String factura() throws Exception {
        return JsonPath.read(emitir(reserva(1, "FINALIZADA"), "{}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data[0].id");
    }

    private ResultActions reenviar(String id) throws Exception {
        return enviar(post(FACTURAS + "/" + id + "/reenvio"), "CONTADOR", "");
    }

    /** Hace como si la factura se hubiera emitido antes, para que le toque un reintento. */
    private void envejecer(String id, int minutos) {
        jdbc.update("UPDATE factura SET fecha_emision = fecha_emision - ? * interval '1 minute' WHERE id = ?::uuid",
                minutos, id);
    }

    private void sriResponde(RespuestaSRI respuesta) {
        doReturn(respuesta).when(sri).enviar(any());
    }

    private String texto(String sql, Object... args) {
        return jdbc.queryForObject(sql, String.class, args);
    }

    private String estado(String facturaId) {
        return texto("SELECT concat_ws(' ', estado, intentos_envio) FROM factura WHERE id = ?::uuid", facturaId);
    }

    // ---------- Emisión ----------

    @Test
    void emiteAlClienteDeLaReservaYNoEscribeDatosEnLosLogs(CapturedOutput salida) throws Exception {
        String reservaId = reserva(3, "FINALIZADA");
        // El cuerpo es opcional.
        String respuesta = mvc.perform(post(RESERVAS + "/" + reservaId + "/facturas").with(perfil("RECEPCIONISTA")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].clienteId").value(clienteId))
                .andExpect(jsonPath("$.data[0].subtotal").value(300.00))
                .andExpect(jsonPath("$.data[0].descuento").value(0.00))
                .andExpect(jsonPath("$.data[0].iva").value(45.00))
                .andExpect(jsonPath("$.data[0].total").value(345.00))
                .andExpect(jsonPath("$.data[0].estado").value("AUTORIZADA"))
                .andExpect(jsonPath("$.data[0].numeroAutorizacion", startsWith("SIMULADO-")))
                .andExpect(jsonPath("$.data[0].intentosEnvio").value(1))
                .andExpect(jsonPath("$.data[0].xmlFirmado").doesNotExist())
                .andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(respuesta, "$.data[0].id");
        mvc.perform(get(FACTURAS + "/" + id).with(perfil("CONTADOR"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].total").value(345.00))
                .andExpect(jsonPath("$.data[0].estado").value("AUTORIZADA"));
        assertTrue(texto("SELECT xml_firmado FROM factura WHERE id = ?::uuid", id).contains("DOCUMENTO SIMULADO"));
        assertEquals(List.of("CREAR", "AUTORIZAR"), acciones("Factura", id));
        emitir(reservaId, "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].mensaje", containsString("vigente")));
        assertFalse(salida.getAll().contains("PRIVADO"));
        assertFalse(salida.getAll().contains("Ficticia"));
        assertFalse(salida.getAll().contains("<comprobante"));
    }

    @Test
    void usaLosParametrosDeLaReservaYElOtroCliente() throws Exception {
        String reservaId = reserva(1, "FINALIZADA");
        insertar("INSERT INTO parametro_hotel (usuario_id, vigente_desde, nombre_hotel, ruc, porcentaje_iva, "
                + "hora_check_in, hora_check_out, horas_sin_penalidad, porcentaje_penalidad, max_consumidor_final) "
                + "SELECT usuario_id, clock_timestamp(), nombre_hotel, ruc, 50, hora_check_in, hora_check_out, 0, 0, 0 "
                + "FROM parametro_hotel ORDER BY vigente_desde DESC LIMIT 1 RETURNING id");
        String empresa = cliente();
        emitir(reservaId, "{\"clienteId\":\"" + UUID.randomUUID() + "\"}")
                .andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("clienteId"));
        emitir(reservaId, "{\"clienteId\":\"x\"}").andExpect(status().isBadRequest());
        emitir(reservaId, "{\"clienteId\":\"" + empresa + "\"}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].clienteId").value(empresa))
                .andExpect(jsonPath("$.data[0].total").value(115.00));
    }

    /** RN-06: 115.00 es el máximo; con una noche más ya lo supera y no se consume ningún número. */
    @Test
    void consumidorFinalEnElLimite() throws Exception {
        emitir(reserva(1, "FINALIZADA"), CONSUMIDOR_FINAL).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].clienteId").value(nullValue()))
                .andExpect(jsonPath("$.data[0].total").value(115.00));
        String facturas = texto("SELECT count(*) FROM factura");
        String cara = reserva(2, "FINALIZADA");
        emitir(cara, CONSUMIDOR_FINAL).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("consumidorFinal"));
        assertEquals(facturas, texto("SELECT count(*) FROM factura"));
        emitir(cara, "{}").andExpect(status().isCreated());
    }

    @ParameterizedTest
    @ValueSource(strings = {"PENDIENTE", "CONFIRMADA", "EN_CURSO", "CANCELADA", "NO_SHOW"})
    void otrosEstadosDeLaReservaNoSeFacturan(String estado) throws Exception {
        emitir(reserva(1, estado), "{}").andExpect(status().isConflict());
    }

    // ---------- Simultaneidad de la emisión ----------

    private Supplier<Integer> emision(String reservaId, String cuerpo) {
        return () -> {
            try {
                return emitir(reservaId, cuerpo).andReturn().getResponse().getStatus();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
    }

    @Test
    void emisionesSimultaneasNumeranSinSaltosNiRepetidos() throws Exception {
        List<Supplier<Integer>> tareas = new ArrayList<>();
        for (int i = 0; i < 12; i++) {
            // Una de cada cuatro es rechazada y no debe dejar un hueco.
            tareas.add(i % 4 == 0 ? emision(reserva(2, "FINALIZADA"), CONSUMIDOR_FINAL)
                    : emision(reserva(1, "FINALIZADA"), "{}"));
        }
        List<Integer> estados = aLaVez(tareas);
        assertEquals(3, estados.stream().filter(e -> e == 422).count());
        assertEquals(9, estados.stream().filter(e -> e == 201).count());
        List<String> numeros = jdbc.queryForList("SELECT numero FROM factura ORDER BY numero", String.class);
        assertEquals(IntStream.rangeClosed(1, numeros.size()).mapToObj("001-001-%09d"::formatted).toList(), numeros);
    }

    @Test
    void dosEmisionesDeLaMismaReservaDejanUnaSolaFactura() throws Exception {
        for (int ronda = 0; ronda < 5; ronda++) {
            String id = reserva(1, "FINALIZADA");
            assertEquals(List.of(201, 409), aLaVez(List.of(emision(id, "{}"), emision(id, "{}"))).stream()
                    .sorted().toList());
            assertEquals("1", texto("SELECT count(*) FROM factura WHERE reserva_id = ?::uuid", id));
        }
    }

    // ---------- Resultados del SRI ----------

    /** DA-02: otra conexión ya ve la factura mientras se llama al SRI. */
    @Test
    void laFacturaEstaConfirmadaAntesDeLlamarAlSri() throws Exception {
        String reservaId = reserva(1, "FINALIZADA");
        AtomicReference<String> vista = new AtomicReference<>();
        doAnswer(inv -> {
            vista.set(CompletableFuture.supplyAsync(() -> texto(
                    "SELECT estado FROM factura WHERE reserva_id = ?::uuid", reservaId)).get(10, TimeUnit.SECONDS));
            throw new IllegalStateException("sin conexión");
        }).when(sri).enviar(any());
        emitir(reservaId, "{}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].estado").value("PENDIENTE_ENVIO"))
                .andExpect(jsonPath("$.data[0].numeroAutorizacion").value(nullValue()));
        assertEquals("GENERADA", vista.get());
    }

    @Test
    void trasUnRechazoSePuedeEmitirOtra() throws Exception {
        String reservaId = reserva(1, "FINALIZADA");
        sriResponde(RespuestaSRI.rechazada("Motivo de prueba"));
        String id = JsonPath.read(emitir(reservaId, "{}").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].estado").value("RECHAZADA"))
                .andExpect(jsonPath("$.data[0].motivoRechazo").value("Motivo de prueba"))
                .andReturn().getResponse().getContentAsString(), "$.data[0].id");
        assertEquals(List.of("CREAR", "RECHAZAR"), acciones("Factura", id));
        reenviar(id).andExpect(status().isConflict());
        sriResponde(RespuestaSRI.autorizada("AUT"));
        emitir(reservaId, "{}").andExpect(status().isCreated());
        mvc.perform(get(RESERVAS + "/" + reservaId + "/facturas").with(perfil("CONTADOR")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(2))
                .andExpect(jsonPath("$.data[0].estado").value("RECHAZADA"))
                .andExpect(jsonPath("$.data[0].motivoRechazo").value(nullValue()))
                .andExpect(jsonPath("$.data[1].estado").value("AUTORIZADA"));
    }

    // ---------- Reintentos ----------

    @Test
    void laTareaQuedaProgramadaCadaDiezMinutos(@Autowired ScheduledTaskHolder tareas) {
        assertEquals(List.of(Duration.ofMinutes(10)), tareas.getScheduledTasks().stream()
                .filter(t -> t.getTask().toString().endsWith("TareasProgramadas.reintentarFacturas"))
                .map(t -> ((FixedRateTask) t.getTask()).getIntervalDuration()).toList());
    }

    @Test
    void reintentaCadaDiezMinutosHastaAgotarYPermiteReenviar() throws Exception {
        sriResponde(RespuestaSRI.sinRespuesta());
        String id = factura();
        facturaService.reintentarEnvios();
        assertEquals("PENDIENTE_ENVIO 1", estado(id), "todavía no han pasado 10 minutos");
        envejecer(id, 10);
        facturaService.reintentarEnvios();
        facturaService.reintentarEnvios();
        assertEquals("PENDIENTE_ENVIO 2", estado(id), "el tercer intento toca a los 20 minutos");
        reenviar(id).andExpect(status().isConflict());

        envejecer(id, 1440);
        jdbc.update("UPDATE factura SET intentos_envio = 143 WHERE id = ?::uuid", id);
        facturaService.reintentarEnvios();
        assertEquals("ERROR_ENVIO 144", estado(id));
        facturaService.reintentarEnvios();
        assertEquals("ERROR_ENVIO 144", estado(id));

        reenviar(id).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].estado").value("PENDIENTE_ENVIO"))
                .andExpect(jsonPath("$.data[0].intentosEnvio").value(1));
        sriResponde(RespuestaSRI.autorizada("AUT"));
        facturaService.reintentarEnvios();
        assertEquals("AUTORIZADA 2", estado(id));
        assertEquals(List.of("CREAR", "DEJAR_PENDIENTE_ENVIO", "AGOTAR_ENVIO", "REENVIAR", "AUTORIZAR"),
                acciones("Factura", id));
        assertEquals("2", texto("SELECT count(*) FROM registro_bitacora WHERE id_entidad = ? AND usuario_id = ?::uuid "
                + "AND accion IN ('AGOTAR_ENVIO', 'AUTORIZAR')", id, Usuario.ID_SISTEMA.toString()));
    }

    /** Si la aplicación se detiene entre guardar y enviar, la factura queda GENERADA. */
    @Test
    void laTareaRecuperaUnaFacturaQueNoLlegoAEnviarse() throws Exception {
        sriResponde(RespuestaSRI.sinRespuesta());
        String id = factura();
        jdbc.update("UPDATE factura SET estado = 'GENERADA', intentos_envio = 0 WHERE id = ?::uuid", id);
        sriResponde(RespuestaSRI.autorizada("AUT"));
        facturaService.reintentarEnvios();
        assertEquals("GENERADA 0", estado(id));
        envejecer(id, 10);
        facturaService.reintentarEnvios();
        assertEquals("AUTORIZADA 1", estado(id));
    }

    @Test
    void dosEjecucionesDeLaTareaNoDuplicanEnvios() throws Exception {
        sriResponde(RespuestaSRI.sinRespuesta());
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            ids.add(factura());
            envejecer(ids.getLast(), 10);
        }
        Map<String, Integer> envios = new ConcurrentHashMap<>();
        doAnswer(inv -> {
            envios.merge(inv.getArgument(0), 1, Integer::sum);
            Thread.sleep(50);
            return RespuestaSRI.sinRespuesta();
        }).when(sri).enviar(any());
        Supplier<Boolean> tarea = () -> {
            facturaService.reintentarEnvios();
            return true;
        };
        aLaVez(List.of(tarea, tarea));
        assertEquals(6, envios.size());
        assertTrue(envios.values().stream().allMatch(n -> n == 1), envios.values()::toString);
        for (String id : ids) {
            assertEquals("PENDIENTE_ENVIO 2", estado(id));
        }
    }

    /** SKIP LOCKED: la segunda ejecución no espera a la factura que la primera está enviando. */
    @Test
    void unaFacturaEnEnvioSeSaltaSinEsperar() throws Exception {
        sriResponde(RespuestaSRI.sinRespuesta());
        String id = factura();
        envejecer(id, 10);
        CountDownLatch enviando = new CountDownLatch(1);
        CountDownLatch responder = new CountDownLatch(1);
        AtomicInteger envios = new AtomicInteger();
        doAnswer(inv -> {
            envios.incrementAndGet();
            enviando.countDown();
            assertTrue(responder.await(30, TimeUnit.SECONDS));
            return RespuestaSRI.autorizada("AUT");
        }).when(sri).enviar(any());
        CompletableFuture<Void> primera = CompletableFuture.runAsync(facturaService::reintentarEnvios);
        assertTrue(enviando.await(10, TimeUnit.SECONDS));
        try {
            CompletableFuture.runAsync(facturaService::reintentarEnvios).get(10, TimeUnit.SECONDS);
        } finally {
            responder.countDown();
        }
        primera.get(10, TimeUnit.SECONDS);
        assertEquals(1, envios.get());
        assertEquals("AUTORIZADA 2", estado(id));
    }

    // ---------- Factura autorizada inmutable ----------

    @Test
    void unaFacturaAutorizadaSoloPuedeAnularse() throws Exception {
        String id = factura();
        String antes = texto("SELECT f::text FROM factura f WHERE id = ?::uuid", id);
        String actualizar = "UPDATE factura SET %s WHERE id = ?::uuid";
        for (String cambio : List.of("subtotal = 1, iva = 0, total = 1", "cliente_id = NULL",
                "estado = 'PENDIENTE_ENVIO'", "xml_firmado = 'x'", "numero_autorizacion = 'x'",
                "estado = 'ANULADA', cliente_id = NULL")) {
            assertThrows(DataIntegrityViolationException.class,
                    () -> jdbc.update(actualizar.formatted(cambio), id), cambio);
        }
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM factura WHERE id = ?::uuid", id));
        reenviar(id).andExpect(status().isConflict());
        assertEquals(antes, texto("SELECT f::text FROM factura f WHERE id = ?::uuid", id));

        assertEquals(1, jdbc.update(actualizar.formatted("estado = 'ANULADA'"), id));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update(actualizar.formatted("estado = 'AUTORIZADA'"), id));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM factura WHERE id = ?::uuid", id));
    }

    // ---------- Permisos y documentación ----------

    @ParameterizedTest
    @CsvSource({
            // emitir, listar, consultar, reenviar; 404 significa que pasó la seguridad
            "ADMINISTRADOR, 404, 404, 404, 404",
            "RECEPCIONISTA, 404, 404, 404, 404",
            "CONTADOR,      403, 404, 404, 404",
            "GERENTE,       403, 403, 403, 403",
            "AMA_DE_LLAVES, 403, 403, 403, 403"
    })
    void permisosPorPerfil(String perfil, int emitir, int listar, int consultar, int reenviar) throws Exception {
        String id = UUID.randomUUID().toString();
        String deReserva = RESERVAS + "/" + id + "/facturas";
        enviar(post(deReserva), perfil, "{}").andExpect(status().is(emitir));
        mvc.perform(get(deReserva).with(perfil(perfil))).andExpect(status().is(listar));
        mvc.perform(get(FACTURAS + "/" + id).with(perfil(perfil))).andExpect(status().is(consultar));
        enviar(post(FACTURAS + "/" + id + "/reenvio"), perfil, "").andExpect(status().is(reenviar));
        mvc.perform(get(FACTURAS + "/" + id)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
    }

    @Test
    void swaggerDocumentaLosEndpoints() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + RESERVAS + "/{id}/facturas'].post.responses['422']").exists())
                .andExpect(jsonPath("$.paths['" + RESERVAS + "/{id}/facturas'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['" + FACTURAS + "/{id}'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['" + FACTURAS + "/{id}/reenvio'].post.responses['409']").exists());
    }
}
