package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import ec.edu.ups.sgrh.config.ClockConfig;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.service.RegistroBitacoraService;
import ec.edu.ups.sgrh.service.ReservaService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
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
import org.springframework.scheduling.config.FixedRateTask;
import org.springframework.scheduling.config.ScheduledTaskHolder;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * No-show (RF-16) y pagos con el plazo vencido (RF-21) contra PostgreSQL 16 real (Testcontainers), con un reloj que mueve cada prueba. Las
 * reservas llegan el 10/03/2030 y admiten el check-in hasta el 11/03 a las 12:00.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class NoShowIntegracionTest {

    private static final String RESERVAS = "/api/v1/reservas";
    private static final String ID_ADMIN = "00000000-0000-0000-0000-000000000001";
    private static final LocalDate LLEGADA = LocalDate.of(2030, 3, 10);
    private static final LocalDateTime LIMITE = LLEGADA.plusDays(1).atTime(12, 0);
    private static final AtomicInteger SECUENCIA = new AtomicInteger();

    /** Reloj del hotel que solo avanza cuando la prueba lo indica. */
    private static final class RelojMovil extends Clock {

        private volatile Instant instante = LLEGADA.atTime(9, 0).atZone(ClockConfig.ZONA_HOTEL).toInstant();

        void poner(LocalDateTime hora) {
            instante = hora.atZone(ClockConfig.ZONA_HOTEL).toInstant();
        }

        @Override
        public Instant instant() {
            return instante;
        }

        @Override
        public ZoneId getZone() {
            return ClockConfig.ZONA_HOTEL;
        }

        @Override
        public Clock withZone(ZoneId zona) {
            throw new UnsupportedOperationException();
        }
    }

    private static final RelojMovil RELOJ = new RelojMovil();

    @TestConfiguration
    static class ConReloj {

        @Bean
        @Primary
        Clock relojMovil() {
            return RELOJ;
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
    private ReservaService reservaService;

    @Autowired
    private List<ScheduledTaskHolder> tareas;

    @MockitoSpyBean
    private RegistroBitacoraService bitacora;

    private String clienteId;
    private String tipoId;
    private String habitacion;

    @BeforeEach
    void preparar() {
        RELOJ.poner(LLEGADA.atTime(9, 0));
        // Sin reservas de otras pruebas que la tarea pueda marcar.
        jdbc.execute("TRUNCATE reserva CASCADE");
        insertar("INSERT INTO parametro_hotel (usuario_id, vigente_desde, nombre_hotel, ruc, porcentaje_iva, "
                + "hora_check_in, hora_check_out, horas_sin_penalidad, porcentaje_penalidad, max_consumidor_final) "
                + "VALUES ('" + ID_ADMIN + "', clock_timestamp(), 'Hotel', '0190001237001', 15, '14:00', '12:00', "
                + "48, 50, 50) RETURNING id");
        clienteId = insertar("INSERT INTO cliente (tipo_identificacion, identificacion, nombres_razon_social, "
                + "nacionalidad, telefono, correo, direccion, consentimiento) VALUES ('PASAPORTE', 'CNS"
                + SECUENCIA.incrementAndGet() + "', 'Persona Ficticia', 'x', 'x', 'x@example.com', 'x', true) "
                + "RETURNING id");
        tipoId = insertar("INSERT INTO tipo_habitacion (nombre, capacidad_maxima, descripcion) VALUES ('N"
                + SECUENCIA.incrementAndGet() + "', 2, 'x') RETURNING id");
        insertar("INSERT INTO tarifa (tipo_id, temporada, fecha_inicio, fecha_fin, precio_noche) VALUES ('" + tipoId
                + "', 'x', '2030-01-01', '2030-12-31', 100) RETURNING id");
        habitacion = habitacion();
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
        return insertar("INSERT INTO habitacion (tipo_id, numero, piso, estado) VALUES ('" + tipoId + "', 'N"
                + SECUENCIA.incrementAndGet() + "', 1, 'DISPONIBLE') RETURNING id");
    }

    private ResultActions enviar(String ruta, String cuerpo) throws Exception {
        return mvc.perform(post(RESERVAS + ruta).with(jwt().jwt(j -> j.subject(ID_ADMIN))
                .authorities(new SimpleGrantedAuthority("ROLE_RECEPCIONISTA")))
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo));
    }

    private ResultActions pedir(String habitacionId, LocalDate llegada, int noches, String anticipo) throws Exception {
        return enviar("", """
                {"clienteId":"%s","habitacionIds":["%s"],"fechaLlegada":"%s","fechaSalida":"%s","adultos":1,
                 "ninos":0,"canal":"MOSTRADOR","anticipo":{"formaPago":"EFECTIVO","valor":%s}}""".formatted(
                clienteId, habitacionId, llegada, llegada.plusDays(noches), anticipo));
    }

    /** Reserva CONFIRMADA de tres noches: 345.00 con IVA y 150.00 pagados. */
    private String confirmada(String habitacionId) throws Exception {
        return JsonPath.read(pedir(habitacionId, LLEGADA, 3, "150").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].estado").value("CONFIRMADA")).andReturn().getResponse()
                .getContentAsString(), "$.data[0].id");
    }

    private ResultActions checkIn(String id) throws Exception {
        return enviar("/" + id + "/check-in", """
                {"habitaciones":[{"habitacionId":"%s","huespedes":[{"tipoIdentificacion":"PASAPORTE",
                 "identificacion":"NS1","nombres":"x","nacionalidad":"x","titular":true}]}]}""".formatted(habitacion));
    }

    private String texto(String sql, Object... args) {
        return jdbc.queryForObject(sql, String.class, args);
    }

    /** Estado de la reserva, si ocupa la habitación y cuántas veces se registró el No-show. */
    private String estado(String id) {
        return texto("SELECT concat_ws(' ', estado, (SELECT bool_or(activa)::text FROM reserva_habitacion "
                + "WHERE reserva_id = r.id), (SELECT count(*) FROM registro_bitacora WHERE id_entidad = r.id::text "
                + "AND accion = 'NO_SHOW')) FROM reserva r WHERE id = ?::uuid", id);
    }

    /** Lo que un No-show no debe cambiar. */
    private String entorno(String id) {
        return texto("SELECT concat_ws('|', (SELECT string_agg(p::text, ';') FROM pago p WHERE reserva_id = r.id), "
                + "(SELECT count(*) FROM noche_reserva n JOIN reserva_habitacion rh ON rh.id = n.reserva_habitacion_id "
                + "WHERE rh.reserva_id = r.id), (SELECT count(*) FROM cancelacion), (SELECT count(*) FROM ingreso), "
                + "(SELECT count(*) FROM asiento_contable), (SELECT count(*) FROM factura), "
                + "(SELECT string_agg(estado, ',' ORDER BY numero) FROM habitacion)) FROM reserva r "
                + "WHERE id = ?::uuid", id);
    }

    @Test
    void enLaHoraExactaSigueConfirmadaYUnMinutoDespuesEsNoShow(CapturedOutput salida) throws Exception {
        String id = confirmada(habitacion);
        jdbc.update("UPDATE habitacion SET estado = 'EN_LIMPIEZA' WHERE id = ?::uuid", habitacion);
        String antes = entorno(id);
        for (LocalDateTime hora : List.of(LLEGADA.atTime(23, 59), LIMITE)) {
            RELOJ.poner(hora);
            reservaService.marcarNoShow();
            assertEquals("CONFIRMADA true 0", estado(id));
        }
        RELOJ.poner(LIMITE.plusMinutes(1));
        reservaService.marcarNoShow();
        reservaService.marcarNoShow();
        assertEquals("NO_SHOW false 1", estado(id));
        assertEquals(antes, entorno(id));
        assertEquals(Usuario.ID_SISTEMA.toString(), texto("SELECT usuario_id FROM registro_bitacora "
                + "WHERE id_entidad = ? AND accion = 'NO_SHOW'", id));
        checkIn(id).andExpect(status().isConflict());
        assertFalse(salida.getAll().contains("Ficticia"));
    }

    @ParameterizedTest
    @EnumSource(value = EstadoReserva.class, names = "CONFIRMADA", mode = EnumSource.Mode.EXCLUDE)
    void losDemasEstadosNoCambian(EstadoReserva otro) throws Exception {
        String id = confirmada(habitacion);
        jdbc.update("UPDATE reserva SET estado = ? WHERE id = ?::uuid", otro.name(), id);
        RELOJ.poner(LIMITE.plusDays(30));
        reservaService.marcarNoShow();
        assertEquals(otro + " true 0", estado(id));
    }

    /** Vencida hace días, como si la aplicación hubiera estado detenida; sus noches restantes se liberan. */
    @Test
    void laHabitacionVuelveAPoderReservarse() throws Exception {
        String id = confirmada(habitacion);
        RELOJ.poner(LLEGADA.plusDays(2).atTime(8, 0));
        pedir(habitacion, LLEGADA.plusDays(2), 1, "115").andExpect(status().isConflict());
        reservaService.marcarNoShow();
        assertEquals("NO_SHOW false 1", estado(id));
        pedir(habitacion, LLEGADA.plusDays(2), 1, "115").andExpect(status().isCreated());
    }

    /** El fallo ocurre al escribir la bitácora: esa reserva no cambia y las demás sí. */
    @Test
    void siUnaFallaNoCambiaYLasDemasContinuan(CapturedOutput salida) throws Exception {
        List<String> ids = List.of(confirmada(habitacion()), confirmada(habitacion()), confirmada(habitacion()));
        String mala = ids.stream().sorted().toList().getFirst();
        doThrow(new IllegalStateException("Dato privado")).when(bitacora)
                .registrar(any(), eq("NO_SHOW"), any(), eq(mala));
        RELOJ.poner(LIMITE.plusMinutes(1));
        reservaService.marcarNoShow();
        for (String id : ids) {
            assertEquals(id.equals(mala) ? "CONFIRMADA true 0" : "NO_SHOW false 1", estado(id));
        }
        assertTrue(salida.getAll().contains("No se marcó el No-show de la reserva " + mala));
        assertFalse(salida.getAll().contains("Dato privado"));
    }

    // ---------- Pagos con el plazo vencido (RF-21) ----------

    private ResultActions pagar(String id, String valor) throws Exception {
        return enviar("/" + id + "/pagos", "{\"formaPago\":\"EFECTIVO\",\"valor\":" + valor + "}");
    }

    private String bitacora() {
        return texto("SELECT count(*) FROM registro_bitacora");
    }

    /** Con 1.00 pagado queda PENDIENTE; con 150.00, CONFIRMADA. */
    @ParameterizedTest
    @CsvSource({"1, PENDIENTE", "150, CONFIRMADA"})
    void soloAdmitePagosHastaLaHoraExactaDelLimite(String anticipo, String estado) throws Exception {
        String id = JsonPath.read(pedir(habitacion, LLEGADA, 3, anticipo).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data[0].id");
        RELOJ.poner(LIMITE);
        pagar(id, "2").andExpect(status().isCreated()).andExpect(jsonPath("$.data[0].estadoReserva").value(estado));
        String antes = entorno(id);
        String registros = bitacora();
        RELOJ.poner(LIMITE.plusMinutes(1));
        pagar(id, "150").andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].mensaje", containsString("venció el 2030-03-11 a las 12:00")))
                .andExpect(jsonPath("$.errors[0].mensaje", containsString("Si sigue PENDIENTE")));
        assertEquals(antes, entorno(id));
        assertEquals(registros, bitacora());
        assertEquals(estado + " true 0", estado(id));
    }

    @Test
    void unaEnCursoVencidaSigueAdmitiendoPagos() throws Exception {
        String id = confirmada(habitacion);
        checkIn(id).andExpect(status().isOk());
        RELOJ.poner(LIMITE.plusDays(1));
        pagar(id, "195").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].saldoReserva").value(0.00));
    }

    @Test
    void unaPendienteVencidaVuelveAAdmitirPagosTrasCambiarSusFechas() throws Exception {
        String id = JsonPath.read(pedir(habitacion, LLEGADA, 3, "1").andReturn().getResponse()
                .getContentAsString(), "$.data[0].id");
        RELOJ.poner(LIMITE.plusMinutes(1));
        pagar(id, "150").andExpect(status().isConflict());
        LocalDate nueva = LLEGADA.plusDays(1);
        mvc.perform(put(RESERVAS + "/" + id).with(jwt().jwt(j -> j.subject(ID_ADMIN))
                .authorities(new SimpleGrantedAuthority("ROLE_RECEPCIONISTA")))
                .contentType(MediaType.APPLICATION_JSON).content("""
                {"habitacionIds":["%s"],"fechaLlegada":"%s","fechaSalida":"%s","adultos":1,"ninos":0}""".formatted(
                habitacion, nueva, nueva.plusDays(3)))).andExpect(status().isOk());
        pagar(id, "150").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].estadoReserva").value("CONFIRMADA"));
        reservaService.marcarNoShow();
        assertEquals("CONFIRMADA true 0", estado(id));
    }

    // ---------- Concurrencia ----------

    /** Detiene la transacción que registra esa acción, ya con la reserva bloqueada. */
    private CountDownLatch detenerEn(String accion, CountDownLatch seguir) {
        CountDownLatch detenida = new CountDownLatch(1);
        doAnswer(inv -> {
            detenida.countDown();
            assertTrue(seguir.await(20, TimeUnit.SECONDS));
            return inv.callRealMethod();
        }).when(bitacora).registrar(any(), eq(accion), any(), any());
        return detenida;
    }

    private void esperarBloqueo() throws InterruptedException {
        for (int i = 0; i < 200; i++) {
            if (jdbc.queryForObject("SELECT count(*) FROM pg_locks WHERE NOT granted", Integer.class) > 0) {
                return;
            }
            Thread.sleep(50);
        }
        throw new AssertionError("La segunda transacción no esperó a la primera");
    }

    private CompletableFuture<Integer> checkInAparte(String id) {
        return CompletableFuture.supplyAsync(() -> {
            try {
                return checkIn(id).andReturn().getResponse().getStatus();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    @Test
    void siElCheckInLlegaPrimeroNoHayNoShow() throws Exception {
        String id = confirmada(habitacion);
        CountDownLatch seguir = new CountDownLatch(1);
        CountDownLatch detenido = detenerEn("CHECK_IN", seguir);
        RELOJ.poner(LIMITE);
        CompletableFuture<Integer> checkIn = checkInAparte(id);
        assertTrue(detenido.await(20, TimeUnit.SECONDS));
        RELOJ.poner(LIMITE.plusMinutes(1));
        CompletableFuture<Void> tarea = CompletableFuture.runAsync(reservaService::marcarNoShow);
        esperarBloqueo();
        seguir.countDown();
        assertEquals(200, checkIn.get(20, TimeUnit.SECONDS));
        tarea.get(20, TimeUnit.SECONDS);
        assertEquals("EN_CURSO true 0", estado(id));
    }

    @Test
    void siElNoShowLlegaPrimeroElCheckInRecibe409() throws Exception {
        String id = confirmada(habitacion);
        CountDownLatch seguir = new CountDownLatch(1);
        CountDownLatch detenido = detenerEn("NO_SHOW", seguir);
        RELOJ.poner(LIMITE.plusMinutes(1));
        CompletableFuture<Void> tarea = CompletableFuture.runAsync(reservaService::marcarNoShow);
        assertTrue(detenido.await(20, TimeUnit.SECONDS));
        // Con el plazo abierto, solo el nuevo estado puede rechazar el check-in.
        RELOJ.poner(LIMITE);
        CompletableFuture<Integer> checkIn = checkInAparte(id);
        esperarBloqueo();
        seguir.countDown();
        tarea.get(20, TimeUnit.SECONDS);
        assertEquals(409, checkIn.get(20, TimeUnit.SECONDS));
        assertEquals("NO_SHOW false 1", estado(id));
        assertEquals("DISPONIBLE", texto("SELECT estado FROM habitacion WHERE id = ?::uuid", habitacion));
        checkIn(id).andExpect(jsonPath("$.errors[0].mensaje", containsString("NO_SHOW")));
    }

    @Test
    void dosEjecucionesSimultaneasMarcanCadaReservaUnaVez() throws Exception {
        List<String> ids = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            ids.add(confirmada(habitacion()));
        }
        CountDownLatch seguir = new CountDownLatch(1);
        CountDownLatch detenida = detenerEn("NO_SHOW", seguir);
        RELOJ.poner(LIMITE.plusMinutes(1));
        CompletableFuture<Void> primera = CompletableFuture.runAsync(reservaService::marcarNoShow);
        assertTrue(detenida.await(20, TimeUnit.SECONDS));
        CompletableFuture<Void> segunda = CompletableFuture.runAsync(reservaService::marcarNoShow);
        esperarBloqueo();
        seguir.countDown();
        CompletableFuture.allOf(primera, segunda).get(20, TimeUnit.SECONDS);
        for (String id : ids) {
            assertEquals("NO_SHOW false 1", estado(id));
        }
    }

    // ---------- Programación ----------

    @Test
    void laTareaSeEjecutaAlArrancarYCadaCincoMinutos() {
        List<FixedRateTask> noShow = tareas.stream().flatMap(t -> t.getScheduledTasks().stream())
                .map(t -> t.getTask()).filter(t -> t.toString().endsWith("TareasProgramadas.marcarNoShow"))
                .map(FixedRateTask.class::cast).toList();
        assertEquals(1, noShow.size());
        assertEquals(Duration.ofMinutes(5), noShow.getFirst().getIntervalDuration());
        assertEquals(Duration.ZERO, noShow.getFirst().getInitialDelayDuration());
    }
}
