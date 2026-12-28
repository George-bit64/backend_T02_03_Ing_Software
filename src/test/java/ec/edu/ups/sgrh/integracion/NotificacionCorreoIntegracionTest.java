package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import ec.edu.ups.sgrh.config.TareasProgramadas;
import ec.edu.ups.sgrh.integration.MensajeCorreo;
import ec.edu.ups.sgrh.integration.PasarelaCorreo;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.RegistroBitacoraRepository;
import ec.edu.ups.sgrh.service.ConfirmacionReservaService;
import ec.edu.ups.sgrh.service.NotificacionCorreoService;
import ec.edu.ups.sgrh.service.RegistroBitacoraService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.transaction.IllegalTransactionStateException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Correo de confirmación (RF-13) contra PostgreSQL 16 real (Testcontainers), con una pasarela falsa.
 * Cada noche cuesta 115.00 con IVA y el anticipo mínimo es del 30 %. Las tareas programadas están
 * anuladas: cada prueba ejecuta el envío cuando le conviene.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class NotificacionCorreoIntegracionTest {

    private static final String RESERVAS = "/api/v1/reservas";
    private static final String NOTIFICACIONES = "/api/v1/notificaciones";
    private static final String ID_ADMIN = "00000000-0000-0000-0000-000000000001";
    private static final String CORREO = "privado@example.com";
    private static final LocalDate LLEGADA = LocalDate.now(ZoneId.of("America/Guayaquil")).plusDays(20);
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final AtomicInteger SECUENCIA = new AtomicInteger();

    /** Guarda los correos aceptados. Puede fallar, o detenerse a mitad de un envío. */
    static final class PasarelaFalsa implements PasarelaCorreo {

        private final List<MensajeCorreo> enviados = new CopyOnWriteArrayList<>();
        private volatile boolean falla;
        private volatile CountDownLatch enviando;
        private volatile CountDownLatch seguir;

        void reiniciar() {
            enviados.clear();
            falla = false;
            enviando = null;
            seguir = null;
        }

        @Override
        public void enviar(MensajeCorreo mensaje) {
            if (enviando != null) {
                enviando.countDown();
                try {
                    assertTrue(seguir.await(30, TimeUnit.SECONDS));
                } catch (InterruptedException e) {
                    throw new IllegalStateException(e);
                }
            }
            if (falla) {
                throw new IllegalStateException("550 rechazado <" + mensaje.destinatario() + ">",
                        new IllegalArgumentException(mensaje.texto()));
            }
            enviados.add(mensaje);
        }
    }

    @TestConfiguration
    static class ConPasarelaFalsa {

        @Bean
        @Primary
        PasarelaFalsa pasarelaFalsa() {
            return new PasarelaFalsa();
        }
    }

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
    private JdbcTemplate jdbc;

    @Autowired
    private NotificacionCorreoService notificacionService;

    @Autowired
    private ConfirmacionReservaService confirmacionService;

    @Autowired
    private RegistroBitacoraRepository bitacoraRepository;

    @Autowired
    private PasarelaFalsa correo;

    @MockitoBean
    private TareasProgramadas tareas;

    @MockitoSpyBean
    private RegistroBitacoraService bitacora;

    private String clienteId;
    private String tipoId;
    private String habitacionId;

    @BeforeEach
    void preparar() {
        correo.reiniciar();
        jdbc.execute("TRUNCATE reserva CASCADE");
        insertar("INSERT INTO parametro_hotel (usuario_id, vigente_desde, nombre_hotel, ruc, porcentaje_iva, "
                + "hora_check_in, hora_check_out, horas_sin_penalidad, porcentaje_penalidad, max_consumidor_final) "
                + "VALUES ('" + ID_ADMIN + "', clock_timestamp(), 'Hotel Andino', '0190001237001', 15, '14:00', "
                + "'12:00', 48, 50, 50) RETURNING id");
        clienteId = insertar("INSERT INTO cliente (tipo_identificacion, identificacion, nombres_razon_social, "
                + "nacionalidad, telefono, correo, direccion, consentimiento) VALUES ('PASAPORTE', 'NC"
                + SECUENCIA.incrementAndGet() + "', 'Persona Ficticia', 'x', 'x', '" + CORREO + "', 'x', true) "
                + "RETURNING id");
        tipoId = insertar("INSERT INTO tipo_habitacion (nombre, capacidad_maxima, descripcion) VALUES ('C"
                + SECUENCIA.incrementAndGet() + "', 2, 'x') RETURNING id");
        insertar("INSERT INTO tarifa (tipo_id, temporada, fecha_inicio, fecha_fin, precio_noche) VALUES ('" + tipoId
                + "', 'x', '" + LLEGADA + "', '" + LLEGADA.plusDays(60) + "', 100) RETURNING id");
        habitacionId = habitacion();
        for (String codigo : List.of("1.1", "4.1")) {
            jdbc.update("INSERT INTO cuenta_contable (codigo, nombre, tipo, es_movimiento) VALUES (?, 'x', 'ACTIVO', "
                    + "true) ON CONFLICT DO NOTHING", codigo);
        }
        jdbc.update("INSERT INTO regla_contable (operacion, cuenta_debe_codigo, cuenta_haber_codigo) SELECT 'PAGO', "
                + "'1.1', '4.1' WHERE NOT EXISTS (SELECT 1 FROM regla_contable)");
    }

    private String insertar(String sql) {
        return jdbc.queryForObject(sql, UUID.class).toString();
    }

    private String habitacion() {
        return insertar("INSERT INTO habitacion (tipo_id, numero, piso, estado) VALUES ('" + tipoId + "', 'C"
                + SECUENCIA.incrementAndGet() + "', 1, 'DISPONIBLE') RETURNING id");
    }

    private ResultActions enviar(MockHttpServletRequestBuilder peticion, String perfil, String cuerpo)
            throws Exception {
        return mvc.perform(peticion.with(jwt().jwt(j -> j.subject(ID_ADMIN))
                .authorities(new SimpleGrantedAuthority("ROLE_" + perfil)))
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo));
    }

    private static String anticipo(String valor) {
        return "{\"formaPago\":\"EFECTIVO\",\"valor\":" + valor + "}";
    }

    /** Reserva de tres noches: 345.00 con IVA y anticipo mínimo de 103.50. */
    private ResultActions crear(String valorAnticipo) throws Exception {
        return enviar(post(RESERVAS), "RECEPCIONISTA", """
                {"clienteId":"%s","habitacionIds":["%s"],"fechaLlegada":"%s","fechaSalida":"%s","adultos":1,
                 "ninos":0,"canal":"MOSTRADOR","anticipo":%s}""".formatted(clienteId, habitacionId, LLEGADA,
                LLEGADA.plusDays(3), anticipo(valorAnticipo)));
    }

    private String reserva(String valorAnticipo) throws Exception {
        return JsonPath.read(crear(valorAnticipo).andExpect(status().isCreated()).andReturn().getResponse()
                .getContentAsString(), "$.data[0].id");
    }

    /** Reserva recién confirmada en una habitación propia; devuelve el id de su notificación. */
    private String notificacion() throws Exception {
        habitacionId = habitacion();
        return idNotificacion(reserva("150"));
    }

    private ResultActions modificar(String id, int noches) throws Exception {
        return enviar(put(RESERVAS + "/" + id), "RECEPCIONISTA", """
                {"habitacionIds":["%s"],"fechaLlegada":"%s","fechaSalida":"%s","adultos":1,"ninos":0}""".formatted(
                habitacionId, LLEGADA, LLEGADA.plusDays(noches)));
    }

    private ResultActions reenviar(String id) throws Exception {
        return enviar(post(NOTIFICACIONES + "/" + id + "/reenvio"), "RECEPCIONISTA", "");
    }

    private String texto(String sql, Object... args) {
        return jdbc.queryForObject(sql, String.class, args);
    }

    private String idNotificacion(String reservaId) {
        return texto("SELECT id FROM notificacion_correo WHERE reserva_id = ?::uuid", reservaId);
    }

    private int cuantas(String reservaId) {
        return Integer.parseInt(texto("SELECT count(*) FROM notificacion_correo WHERE reserva_id = ?::uuid",
                reservaId));
    }

    private String estado(String id) {
        return texto("SELECT concat_ws(' ', estado, intentos) FROM notificacion_correo WHERE id = ?::uuid", id);
    }

    private List<String> acciones(String id) {
        return bitacoraRepository.findByEntidadAndIdEntidadOrderByFechaHoraAsc("NotificacionCorreo", id).stream()
                .map(r -> r.getAccion()).toList();
    }

    // ---------- Los tres caminos a CONFIRMADA ----------

    @Test
    void alCrearConAnticipoSuficienteSeNotificaYSeEnvia(CapturedOutput salida) throws Exception {
        String reservaId = reserva("150");
        String id = idNotificacion(reservaId);
        assertEquals("PENDIENTE 0", estado(id));
        assertTrue(correo.enviados.isEmpty(), "se envía después, no dentro de la petición");

        notificacionService.enviarPendientes();
        notificacionService.enviarPendientes();
        assertEquals("ENVIADA 1", estado(id));
        assertEquals(1, correo.enviados.size());
        MensajeCorreo mensaje = correo.enviados.getFirst();
        assertEquals(CORREO, mensaje.destinatario());
        for (String dato : List.of("Hotel Andino", texto("SELECT codigo FROM reserva WHERE id = ?::uuid", reservaId),
                "Llegada: " + FECHA.format(LLEGADA), "Salida: " + FECHA.format(LLEGADA.plusDays(3)),
                texto("SELECT numero FROM habitacion WHERE id = ?::uuid", habitacionId), "USD 345.00",
                FECHA.format(LLEGADA.minusDays(2)) + " a las 14:00", "50 %")) {
            assertTrue(mensaje.texto().contains(dato), () -> dato + " no está en " + mensaje.texto());
        }
        enviar(get(RESERVAS + "/" + reservaId + "/notificaciones"), "RECEPCIONISTA", "").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].id").value(id))
                .andExpect(jsonPath("$.data[0].reservaId").value(reservaId))
                .andExpect(jsonPath("$.data[0].estado").value("ENVIADA"))
                .andExpect(jsonPath("$.data[0].intentos").value(1))
                .andExpect(jsonPath("$.data[0].fechaEnvio").isNotEmpty());
        assertEquals(List.of("CREAR", "ENVIAR"), acciones(id));
        assertEquals(Usuario.ID_SISTEMA.toString(), texto("SELECT usuario_id FROM registro_bitacora "
                + "WHERE id_entidad = ? AND accion = 'ENVIAR'", id));
        assertFalse(salida.getAll().contains(CORREO));
        assertFalse(salida.getAll().contains("Ficticia"));
    }

    @Test
    void alPagarSoloNotificaElPagoQueConfirma() throws Exception {
        String id = reserva("1");
        assertEquals(0, cuantas(id));
        String pagos = RESERVAS + "/" + id + "/pagos";
        enviar(post(pagos), "RECEPCIONISTA", anticipo("102.50")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].estadoReserva").value("CONFIRMADA"));
        assertEquals(1, cuantas(id));
        enviar(post(pagos), "RECEPCIONISTA", anticipo("10")).andExpect(status().isCreated());
        assertEquals(1, cuantas(id));
    }

    /** Con 40.00 pagados, una noche (mínimo 34.50) confirma. Los cambios posteriores no envían otro correo. */
    @Test
    void alModificarSoloNotificaElCambioQueConfirma() throws Exception {
        String id = reserva("40");
        assertEquals(0, cuantas(id));
        modificar(id, 1).andExpect(status().isOk()).andExpect(jsonPath("$.data[0].estado").value("CONFIRMADA"));
        assertEquals(1, cuantas(id));
        modificar(id, 2).andExpect(status().isOk()).andExpect(jsonPath("$.data[0].estado").value("CONFIRMADA"));
        assertEquals(1, cuantas(id));
        notificacionService.enviarPendientes();
        assertTrue(correo.enviados.getFirst().texto().contains("USD 230.00"), "usa los datos del momento del envío");
        modificar(id, 1).andExpect(status().isOk());
        assertEquals(1, cuantas(id));
    }

    /** Si falla guardar la notificación, tampoco quedan la reserva ni el pago. */
    @Test
    void laNotificacionVaEnLaMismaTransaccion() throws Exception {
        String pagos = texto("SELECT count(*) FROM pago");
        doThrow(new IllegalStateException("x")).when(bitacora)
                .registrar(any(), eq("CREAR"), eq("NotificacionCorreo"), any());
        crear("150").andExpect(status().isInternalServerError());
        assertEquals("0", texto("SELECT count(*) FROM reserva"));
        assertEquals("0", texto("SELECT count(*) FROM notificacion_correo"));
        assertEquals(pagos, texto("SELECT count(*) FROM pago"));
        assertThrows(IllegalTransactionStateException.class,
                () -> confirmacionService.confirmar(new Reserva(), UUID.randomUUID()));
    }

    /** Con llegada mañana y 48 horas sin penalidad, el plazo ya pasó: el correo no debe ofrecerlo. */
    @Test
    void conElPlazoVencidoElCorreoSoloIndicaLaPenalidad() throws Exception {
        String reservaId = reserva("150");
        LocalDate manana = LLEGADA.minusDays(19);
        jdbc.update("UPDATE reserva SET fecha_llegada = ? WHERE id = ?::uuid", manana, reservaId);
        notificacionService.enviarPendientes();
        String texto = correo.enviados.getFirst().texto();
        assertTrue(texto.contains("La cancelación tiene una penalidad del 50 % de lo pagado."), texto);
        assertFalse(texto.contains("sin penalidad"), texto);
    }

    // ---------- Fallos, reintentos y reenvío ----------

    @Test
    void unFalloNoAfectaLaReservaYSeReintentaSinEscribirDatosEnLosLogs(CapturedOutput salida) throws Exception {
        correo.falla = true;
        String reservaId = reserva("150");
        String id = idNotificacion(reservaId);
        notificacionService.enviarPendientes();
        notificacionService.enviarPendientes();
        assertEquals("PENDIENTE 2", estado(id));
        assertEquals("CONFIRMADA", texto("SELECT estado FROM reserva WHERE id = ?::uuid", reservaId));
        correo.falla = false;
        notificacionService.enviarPendientes();
        assertEquals("ENVIADA 3", estado(id));
        assertEquals(List.of("CREAR", "ENVIAR"), acciones(id));
        assertTrue(salida.getAll().contains("No se envió la notificación " + id
                + ": IllegalStateException por IllegalArgumentException"));
        assertFalse(salida.getAll().contains(CORREO));
        assertFalse(salida.getAll().contains("Política"));
    }

    @Test
    void trasSesentaFallosPasaAErrorYSePuedeReenviar() throws Exception {
        correo.falla = true;
        String id = notificacion();
        jdbc.update("UPDATE notificacion_correo SET intentos = 58 WHERE id = ?::uuid", id);
        notificacionService.enviarPendientes();
        assertEquals("PENDIENTE 59", estado(id));
        reenviar(id).andExpect(status().isConflict());
        notificacionService.enviarPendientes();
        notificacionService.enviarPendientes();
        assertEquals("ERROR 60", estado(id));

        correo.falla = false;
        reenviar(id).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.data[0].intentos").value(0))
                .andExpect(jsonPath("$.data[0].fechaEnvio").value(nullValue()));
        notificacionService.enviarPendientes();
        assertEquals("ENVIADA 1", estado(id));
        reenviar(id).andExpect(status().isConflict());
        assertEquals(1, correo.enviados.size());
        assertEquals(List.of("CREAR", "AGOTAR_ENVIO", "REENVIAR", "ENVIAR"), acciones(id));
        assertEquals(Usuario.ID_SISTEMA.toString(), texto("SELECT usuario_id FROM registro_bitacora "
                + "WHERE id_entidad = ? AND accion = 'AGOTAR_ENVIO'", id));
        assertEquals(ID_ADMIN, texto("SELECT usuario_id FROM registro_bitacora "
                + "WHERE id_entidad = ? AND accion = 'REENVIAR'", id));
    }

    @ParameterizedTest
    @ValueSource(strings = {"CANCELADA", "NO_SHOW"})
    void unaReservaCerradaSeDescartaSinEnviar(String estado) throws Exception {
        String id = notificacion();
        jdbc.update("UPDATE reserva SET estado = ?", estado);
        notificacionService.enviarPendientes();
        notificacionService.enviarPendientes();
        assertEquals("DESCARTADA 0", estado(id));
        assertTrue(correo.enviados.isEmpty());
        assertEquals(List.of("CREAR", "DESCARTAR"), acciones(id));
        reenviar(id).andExpect(status().isConflict());
    }

    // ---------- Simultaneidad ----------

    /** SKIP LOCKED: mientras una ejecución envía una notificación, la otra se la salta sin esperar. */
    @Test
    void dosEjecucionesSimultaneasEnvianCadaCorreoUnaVez() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            ids.add(notificacion());
        }
        CountDownLatch enviando = new CountDownLatch(2);
        correo.seguir = new CountDownLatch(1);
        correo.enviando = enviando;
        CompletableFuture<Void> primera = CompletableFuture.runAsync(notificacionService::enviarPendientes);
        CompletableFuture<Void> segunda = CompletableFuture.runAsync(notificacionService::enviarPendientes);
        // Solo se cumple si las dos están enviando a la vez, cada una con una notificación distinta.
        assertTrue(enviando.await(20, TimeUnit.SECONDS));
        correo.seguir.countDown();
        CompletableFuture.allOf(primera, segunda).get(20, TimeUnit.SECONDS);
        for (String id : ids) {
            assertEquals("ENVIADA 1", estado(id));
            assertEquals(List.of("CREAR", "ENVIAR"), acciones(id));
        }
        assertEquals(4, correo.enviados.size());
        assertEquals(4, correo.enviados.stream().map(MensajeCorreo::asunto).distinct().count());
    }

    // ---------- Programación, permisos y documentación ----------

    @Test
    void laTareaSeEjecutaCadaMinuto() throws Exception {
        Scheduled programa = TareasProgramadas.class.getMethod("enviarNotificaciones").getAnnotation(Scheduled.class);
        assertEquals(1, programa.fixedRate());
        assertEquals(TimeUnit.MINUTES, programa.timeUnit());
    }

    @ParameterizedTest
    @CsvSource({
            // 404 significa que pasó la seguridad
            "ADMINISTRADOR, 404", "RECEPCIONISTA, 404", "CONTADOR, 403", "GERENTE, 403", "AMA_DE_LLAVES, 403"
    })
    void permisosPorPerfil(String perfil, int esperado) throws Exception {
        String lista = RESERVAS + "/" + UUID.randomUUID() + "/notificaciones";
        enviar(get(lista), perfil, "").andExpect(status().is(esperado));
        enviar(post(NOTIFICACIONES + "/" + UUID.randomUUID() + "/reenvio"), perfil, "")
                .andExpect(status().is(esperado))
                .andExpect(jsonPath("$.errors[0].codigo").value(esperado));
        mvc.perform(get(lista)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
    }

    @Test
    void swaggerDocumentaLosEndpoints() throws Exception {
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + RESERVAS + "/{id}/notificaciones'].get.responses['404']").exists())
                .andExpect(jsonPath("$.paths['" + NOTIFICACIONES + "/{id}/reenvio'].post.responses['409']").exists());
    }
}
