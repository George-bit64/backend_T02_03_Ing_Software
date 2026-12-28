package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.repository.RegistroBitacoraRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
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
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import java.util.stream.Collectors;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integración del Módulo 8 contra PostgreSQL 16 real (Testcontainers): migración V8 y ciclo de la
 * reserva. Cada noche cuesta 115.00 con IVA (100.00 más 15 %), y el anticipo mínimo es el 30 %.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class Modulo8IntegracionTest {

    private static final String RESERVAS = "/api/v1/reservas";
    private static final String HABITACIONES = "/api/v1/habitaciones";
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

    private String clienteId;
    private String tipoId;
    private String h1;
    private String h2;

    /** Cada prueba usa dos habitaciones dobles nuevas. */
    @BeforeEach
    void preparar() {
        parametros(15);
        clienteId = insertar("INSERT INTO cliente (tipo_identificacion, identificacion, nombres_razon_social, "
                + "nacionalidad, telefono, correo, direccion, consentimiento) VALUES ('PASAPORTE', 'CIC"
                + SECUENCIA.incrementAndGet() + "', 'Persona Ficticia', 'x', 'x', 'x@example.com', 'x', true) "
                + "RETURNING id");
        tipoId = tipo(2);
        insertar("INSERT INTO tarifa (tipo_id, temporada, fecha_inicio, fecha_fin, precio_noche) VALUES ('" + tipoId
                + "', 'x', '" + HOY + "', '" + HOY.plusDays(90) + "', 100) RETURNING id");
        h1 = habitacion(tipoId, "C" + SECUENCIA.incrementAndGet());
        h2 = habitacion(tipoId, "C" + SECUENCIA.incrementAndGet());
        for (String codigo : List.of("1.1", "4.1")) {
            jdbc.update("INSERT INTO cuenta_contable (codigo, nombre, tipo, es_movimiento) VALUES (?, 'x', 'ACTIVO', "
                    + "true) ON CONFLICT DO NOTHING", codigo);
        }
        jdbc.update("INSERT INTO regla_contable (operacion, cuenta_debe_codigo, cuenta_haber_codigo) SELECT 'PAGO', "
                + "'1.1', '4.1' WHERE NOT EXISTS (SELECT 1 FROM regla_contable)");
    }

    private void parametros(int iva) {
        insertar("INSERT INTO parametro_hotel (usuario_id, vigente_desde, nombre_hotel, ruc, porcentaje_iva, "
                + "hora_check_in, hora_check_out, horas_sin_penalidad, porcentaje_penalidad, max_consumidor_final) "
                + "VALUES ('" + ID_ADMIN + "', clock_timestamp(), 'Hotel', '0190001237001', " + iva
                + ", '14:00', '12:00', 48, 50, 50) RETURNING id");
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

    private static String ids(String... habitaciones) {
        return Arrays.stream(habitaciones).map(h -> "\"" + h + "\"").collect(Collectors.joining(",", "[", "]"));
    }

    private ResultActions enviar(MockHttpServletRequestBuilder peticion, String perfil, String cuerpo)
            throws Exception {
        return mvc.perform(peticion.with(perfil(perfil)).contentType(MediaType.APPLICATION_JSON).content(cuerpo));
    }

    private ResultActions operar(String id, String operacion, String perfil, String cuerpo) throws Exception {
        return enviar(post(RESERVAS + "/" + id + "/" + operacion), perfil, cuerpo);
    }

    /** Crea la reserva desde hoy más {@code desde} días; con anticipo queda CONFIRMADA. */
    private String crear(int desde, int noches, String anticipo, String... habitaciones) throws Exception {
        String cuerpo = """
                {"clienteId":"%s","habitacionIds":%s,"fechaLlegada":"%s","fechaSalida":"%s","adultos":1,"ninos":0,
                 "canal":"MOSTRADOR","anticipo":%s}""".formatted(clienteId, ids(habitaciones), HOY.plusDays(desde),
                HOY.plusDays(desde + noches), anticipo == null ? "null" : pago(anticipo));
        return JsonPath.read(enviar(post(RESERVAS), "RECEPCIONISTA", cuerpo).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.data[0].id");
    }

    private static String pago(String valor) {
        return "{\"formaPago\":\"EFECTIVO\",\"valor\":" + valor + "}";
    }

    private ResultActions modificar(String id, int desde, int noches, int adultos, String... habitaciones)
            throws Exception {
        return enviar(put(RESERVAS + "/" + id), "RECEPCIONISTA", cuerpoModificar(desde, noches, adultos, habitaciones));
    }

    private static String cuerpoModificar(int desde, int noches, int adultos, String... habitaciones) {
        return """
                {"habitacionIds":%s,"fechaLlegada":"%s","fechaSalida":"%s","adultos":%d,"ninos":0}""".formatted(
                ids(habitaciones), HOY.plusDays(desde), HOY.plusDays(desde + noches), adultos);
    }

    private static String huesped(String tipo, String identificacion, String nombres, boolean titular) {
        return """
                {"tipoIdentificacion":"%s","identificacion":"%s","nombres":"%s","nacionalidad":"Ecuatoriana",
                 "titular":%b}""".formatted(tipo, identificacion, nombres, titular);
    }

    private static String checkIn(String habitacion, String... huespedes) {
        return "{\"habitaciones\":[{\"habitacionId\":\"" + habitacion + "\",\"huespedes\":["
                + String.join(",", huespedes) + "]}]}";
    }

    private String texto(String sql, Object... args) {
        return jdbc.queryForObject(sql, String.class, args);
    }

    /** Estado completo de la reserva, para comprobar que un rechazo no cambia nada. */
    private String foto(String id) {
        return texto("SELECT concat_ws('|', r, (SELECT string_agg(concat_ws(',', rh.id, rh.habitacion_id, rh.activa, "
                + "n.fecha, n.precio), ';' ORDER BY rh.id, n.fecha) FROM reserva_habitacion rh JOIN noche_reserva n "
                + "ON n.reserva_habitacion_id = rh.id WHERE rh.reserva_id = r.id), (SELECT count(*) FROM cancelacion), "
                + "(SELECT count(*) FROM alojamiento), (SELECT count(*) FROM huesped), "
                + "(SELECT count(*) FROM registro_bitacora)) FROM reserva r WHERE r.id = ?::uuid", id);
    }

    private String estadoHabitacion(String id) {
        return texto("SELECT estado FROM habitacion WHERE id = ?::uuid", id);
    }

    // ---------- Ciclo completo ----------

    @Test
    void cicloCompletoDeUnaReserva(CapturedOutput salida) throws Exception {
        String id = crear(0, 2, "138", h1, h2);
        String cuerpo = """
                {"habitaciones":[
                 {"habitacionId":"%s","huespedes":[%s,%s]},
                 {"habitacionId":"%s","huespedes":[%s]}]}""".formatted(
                h1, huesped("CEDULA", "0102030400", "Nombre Privado", true),
                huesped("PASAPORTE", "ciclo1", "Nombre Privado", false),
                h2, huesped("PASAPORTE", "ciclo2", "Nombre Privado", false));
        operar(id, "check-in", "RECEPCIONISTA", cuerpo).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].estado").value("EN_CURSO"))
                .andExpect(jsonPath("$.data[0].checkIn").isNotEmpty())
                .andExpect(jsonPath("$.data[0].saldo").value(322.00));
        assertEquals("OCUPADA OCUPADA", estadoHabitacion(h1) + " " + estadoHabitacion(h2));
        assertEquals("0102030400:true,CICLO1:false,CICLO2:false", texto("SELECT string_agg(h.identificacion || ':' "
                + "|| a.es_titular, ',' ORDER BY h.identificacion) FROM alojamiento a JOIN huesped h "
                + "ON h.id = a.huesped_id JOIN reserva_habitacion rh ON rh.id = a.reserva_habitacion_id "
                + "WHERE rh.reserva_id = ?::uuid", id));

        operar(id, "check-out", "RECEPCIONISTA", "{}").andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].mensaje", containsString("322.00")));
        operar(id, "pagos", "RECEPCIONISTA", pago("322")).andExpect(status().isCreated());
        // El cuerpo del check-out es opcional.
        mvc.perform(post(RESERVAS + "/" + id + "/check-out").with(perfil("RECEPCIONISTA")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].estado").value("FINALIZADA"))
                .andExpect(jsonPath("$.data[0].checkOut").isNotEmpty())
                .andExpect(jsonPath("$.data[0].saldo").value(0.00));
        assertEquals("EN_LIMPIEZA EN_LIMPIEZA", estadoHabitacion(h1) + " " + estadoHabitacion(h2));
        assertEquals("false", texto("SELECT bool_or(activa)::text FROM reserva_habitacion WHERE reserva_id = ?::uuid", id));
        assertEquals(List.of("CREAR", "CONFIRMAR", "CHECK_IN", "CHECK_OUT"), acciones("Reserva", id));

        for (int estado : new int[]{200, 409}) {
            mvc.perform(patch(HABITACIONES + "/" + h1 + "/limpieza").with(perfil("AMA_DE_LLAVES")))
                    .andExpect(status().is(estado));
        }
        assertEquals("DISPONIBLE", estadoHabitacion(h1));
        assertEquals(List.of("TERMINAR_LIMPIEZA"), acciones("Habitacion", h1));
        assertFalse(salida.getAll().contains("Privado"));
        assertFalse(salida.getAll().contains("0102030400"));
    }

    @ParameterizedTest
    @EnumSource(EstadoReserva.class)
    void cadaTransicionSoloSaleDeSusEstados(EstadoReserva estado) throws Exception {
        List<String> noIniciada = List.of("PENDIENTE", "CONFIRMADA");
        String titular = checkIn(h1, huesped("PASAPORTE", "TR1", "x", true));
        transicion(estado, noIniciada, 200, id -> modificar(id, 0, 1, 1, h1));
        transicion(estado, noIniciada, 201, id -> operar(id, "cancelacion", "RECEPCIONISTA", "{\"motivo\":\"x\"}"));
        transicion(estado, List.of("CONFIRMADA"), 200, id -> operar(id, "check-in", "RECEPCIONISTA", titular));
        transicion(estado, List.of("EN_CURSO"), 200,
                id -> operar(id, "check-out", "GERENTE", "{\"autorizarSaldo\":true}"));
    }

    private interface Operacion {
        ResultActions en(String id) throws Exception;
    }

    private void transicion(EstadoReserva estado, List<String> permitidos, int exito, Operacion operacion)
            throws Exception {
        String id = crear(0, 1, null, h1);
        jdbc.update("UPDATE reserva SET estado = ? WHERE id = ?::uuid", estado.name(), id);
        String antes = foto(id);
        if (permitidos.contains(estado.name())) {
            operacion.en(id).andExpect(status().is(exito));
        } else {
            operacion.en(id).andExpect(status().isConflict());
            assertEquals(antes, foto(id));
        }
        jdbc.update("UPDATE reserva_habitacion SET activa = false WHERE reserva_id = ?::uuid", id);
        jdbc.update("UPDATE habitacion SET estado = 'DISPONIBLE' WHERE id = ?::uuid", h1);
    }

    // ---------- Modificar ----------

    @Test
    void modificaSobreLasMismasNochesConTarifasActualesYSusParametros() throws Exception {
        String id = crear(10, 2, null, h1);
        modificar(id, 10, 2, 2, h1).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].adultos").value(2))
                .andExpect(jsonPath("$.data[0].total").value(230.00));
        parametros(50);
        jdbc.update("UPDATE tarifa SET precio_noche = 200 WHERE tipo_id = ?::uuid", tipoId);
        modificar(id, 11, 3, 3, h2, h1).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.data[0].habitaciones.length()").value(2))
                .andExpect(jsonPath("$.data[0].habitaciones[1].noches.length()").value(3))
                .andExpect(jsonPath("$.data[0].porcentajeIva").value(15.00))
                .andExpect(jsonPath("$.data[0].total").value(1380.00));
        mvc.perform(get(RESERVAS + "/" + id).with(perfil("CONTADOR")))
                .andExpect(jsonPath("$.data[0].fechaLlegada").value(HOY.plusDays(11).toString()))
                .andExpect(jsonPath("$.data[0].total").value(1380.00));
        assertEquals("6", texto("SELECT count(*) FROM noche_reserva n JOIN reserva_habitacion rh "
                + "ON rh.id = n.reserva_habitacion_id WHERE rh.reserva_id = ?::uuid", id));
        assertEquals(List.of("CREAR", "MODIFICAR", "MODIFICAR"), acciones("Reserva", id));
    }

    /** Las fechas nuevas chocarían en la habitación anterior, que la reserva ya deja. */
    @Test
    void cambiaDeHabitacionAunqueLaAnteriorEsteOcupadaEnLasFechasNuevas() throws Exception {
        String id = crear(10, 2, null, h1);
        crear(12, 2, null, h1);
        modificar(id, 12, 2, 1, h2).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].habitaciones[0].habitacionId").value(h2));
        crear(10, 2, null, h1);
    }

    @Test
    void unaModificacionRechazadaNoCambiaNada() throws Exception {
        String id = crear(10, 2, "230", h1);
        crear(12, 2, null, h1);
        String antes = foto(id);
        modificar(id, 11, 2, 1, h1).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].mensaje").value("Habitación no disponible"));
        modificar(id, 10, 1, 1, h1).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].mensaje", containsString("menor que lo pagado")));
        modificar(id, 10, 2, 3, h1).andExpect(status().isUnprocessableContent());
        modificar(id, 10, 2, 0, h1).andExpect(status().isUnprocessableContent());
        modificar(id, -1, 2, 1, h1).andExpect(status().isUnprocessableContent());
        modificar(id, 10, 0, 1, h1).andExpect(status().isUnprocessableContent());
        modificar(id, 89, 3, 1, h1).andExpect(status().isUnprocessableContent());
        modificar(id, 10, 2, 1, h1, h1).andExpect(status().isUnprocessableContent());
        modificar(id, 10, 2, 1, UUID.randomUUID().toString()).andExpect(status().isUnprocessableContent());
        modificar(id, 10, 2, 1).andExpect(status().isBadRequest());
        jdbc.update("UPDATE habitacion SET estado = 'MANTENIMIENTO' WHERE id = ?::uuid", h2);
        modificar(id, 10, 2, 1, h2).andExpect(status().isConflict());
        assertEquals(antes, foto(id));
    }

    @Test
    void alModificarRevisaElAnticipo() throws Exception {
        String confirmada = crear(10, 1, "34.50", h1);
        modificar(confirmada, 10, 2, 1, h1).andExpect(jsonPath("$.data[0].estado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.data[0].aviso", containsString("69.00")));
        modificar(confirmada, 10, 1, 1, h1).andExpect(jsonPath("$.data[0].aviso").value(nullValue()));

        String pendiente = crear(10, 2, "34.50", h2);
        assertEquals("PENDIENTE", texto("SELECT estado FROM reserva WHERE id = ?::uuid", pendiente));
        modificar(pendiente, 10, 1, 1, h2).andExpect(jsonPath("$.data[0].estado").value("CONFIRMADA"));
        assertEquals("CONFIRMADA", texto("SELECT estado FROM reserva WHERE id = ?::uuid", pendiente));
    }

    @Test
    void dosReservasQueIntercambianHabitacionesNoQuedanSuperpuestas() throws Exception {
        String a = crear(20, 2, null, h1);
        String b = crear(20, 2, null, h2);
        for (int ronda = 0; ronda < 8; ronda++) {
            List<Integer> estados = aLaVez(List.of(codigo(() -> modificar(a, 20, 2, 1, h2)),
                    codigo(() -> modificar(b, 20, 2, 1, h1))));
            assertEquals(List.of(409, 409), estados);
        }
        // Dos reservas que quieren la misma habitación libre: solo una la obtiene.
        String h3 = habitacion(tipoId, "C" + SECUENCIA.incrementAndGet());
        assertEquals(List.of(200, 409), aLaVez(List.of(codigo(() -> modificar(a, 20, 2, 1, h3)),
                codigo(() -> modificar(b, 20, 2, 1, h3)))).stream().sorted().toList());
    }

    private static Supplier<Integer> codigo(Callable<ResultActions> peticion) {
        return () -> {
            try {
                return peticion.call().andReturn().getResponse().getStatus();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
    }

    // ---------- Cancelar ----------

    @Test
    void cancelarCalculaLaPenalidadYLiberaLaHabitacion() throws Exception {
        String cercana = crear(1, 1, "34.51", h1);
        operar(cercana, "cancelacion", "RECEPCIONISTA", "{\"motivo\":\"Cambio de planes\"}")
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].estado").value("CANCELADA"))
                .andExpect(jsonPath("$.data[0].pagado").value(34.51))
                .andExpect(jsonPath("$.data[0].valorPenalidad").value(17.26));
        assertEquals("Cambio de planes 17.26 " + ID_ADMIN, texto("SELECT concat_ws(' ', motivo, valor_penalidad, "
                + "usuario_id) FROM cancelacion WHERE reserva_id = ?::uuid", cercana));
        assertEquals(List.of("CREAR", "CONFIRMAR", "CANCELAR"), acciones("Reserva", cercana));
        String asientos = texto("SELECT count(*) FROM asiento_contable");

        String condonada = crear(1, 1, "50", h1);
        String antes = foto(condonada);
        String sinPenalidad = "{\"motivo\":\"x\",\"sinPenalidad\":true}";
        operar(condonada, "cancelacion", "RECEPCIONISTA", sinPenalidad).andExpect(status().isForbidden())
                .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
        operar(condonada, "cancelacion", "GERENTE", "{\"motivo\":\" \"}").andExpect(status().isBadRequest());
        assertEquals(antes, foto(condonada));
        operar(condonada, "cancelacion", "GERENTE", sinPenalidad).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].valorPenalidad").value(0.00));
        assertEquals(List.of("CREAR", "CONFIRMAR", "CANCELAR_SIN_PENALIDAD"), acciones("Reserva", condonada));

        operar(crear(5, 1, "50", h1), "cancelacion", "RECEPCIONISTA", "{\"motivo\":\"x\"}")
                .andExpect(jsonPath("$.data[0].valorPenalidad").value(0.00));
        // Solo los dos anticipos posteriores generaron asiento; las cancelaciones, ninguno.
        assertEquals(Integer.parseInt(asientos) + 2, Integer.parseInt(texto("SELECT count(*) FROM asiento_contable")));
    }

    /** La penalidad siempre considera todo lo pagado: un pago nunca entra después de cancelar. */
    @Test
    void pagoYCancelacionSimultaneosNoSeCruzan() throws Exception {
        for (int ronda = 0; ronda < 12; ronda++) {
            String id = crear(1, 1, "40", h1);
            List<Integer> estados = aLaVez(List.of(
                    codigo(() -> operar(id, "cancelacion", "RECEPCIONISTA", "{\"motivo\":\"x\"}")),
                    codigo(() -> operar(id, "pagos", "RECEPCIONISTA", pago("20")))));
            assertEquals(201, estados.getFirst());
            boolean pagoAceptado = estados.getLast() == 201;
            assertEquals(pagoAceptado ? 201 : 409, estados.getLast());
            assertEquals(pagoAceptado ? "60.00 30.00" : "40.00 20.00", texto("SELECT concat_ws(' ', (SELECT "
                    + "sum(valor) FROM pago WHERE reserva_id = c.reserva_id), valor_penalidad) FROM cancelacion c "
                    + "WHERE reserva_id = ?::uuid", id));
        }
    }

    // ---------- Check-in y check-out ----------

    @Test
    void checkInRechazadoNoCambiaNada() throws Exception {
        String id = crear(0, 1, "50", h1);
        String antes = foto(id);
        String titular = huesped("PASAPORTE", "RE1", "x", true);
        esperar422(id, checkIn(h2, titular), "habitaciones[0].habitacionId");
        esperar422(id, checkIn(h1, huesped("PASAPORTE", "RE1", "x", false)), "habitaciones");
        esperar422(id, checkIn(h1, titular, huesped("PASAPORTE", "RE2", "x", true)), "habitaciones");
        esperar422(id, checkIn(h1, titular, huesped("PASAPORTE", "RE2", "x", false),
                huesped("PASAPORTE", "RE3", "x", false)), "habitaciones[0].huespedes");
        esperar422(id, checkIn(h1, huesped("CEDULA", "0102030401", "x", true)),
                "habitaciones[0].huespedes[0].identificacion");
        operar(id, "check-in", "RECEPCIONISTA", checkIn(h1, huesped("PASAPORTE", "RE1", "", true)))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("habitaciones[0].huespedes[0].nombres"));
        operar(id, "check-in", "RECEPCIONISTA", checkIn(h1)).andExpect(status().isBadRequest());
        jdbc.update("UPDATE habitacion SET estado = 'EN_LIMPIEZA' WHERE id = ?::uuid", h1);
        operar(id, "check-in", "RECEPCIONISTA", checkIn(h1, titular)).andExpect(status().isConflict());
        assertEquals(antes, foto(id));
        operar(crear(1, 1, "50", h2), "check-in", "RECEPCIONISTA", checkIn(h2, titular))
                .andExpect(status().isConflict());
    }

    /** Reserva de una noche que llegaba ayer; el límite de hoy depende de su hora de check-out. */
    @Test
    void checkInAlDiaSiguienteNoCambiaFechasNochesNiTotal() throws Exception {
        String id = crear(0, 1, "50", h1);
        jdbc.update("UPDATE noche_reserva SET fecha = fecha - 1 WHERE reserva_habitacion_id = "
                + "(SELECT id FROM reserva_habitacion WHERE reserva_id = ?::uuid)", id);
        jdbc.update("UPDATE reserva SET fecha_llegada = fecha_llegada - 1, fecha_salida = fecha_salida - 1 "
                + "WHERE id = ?::uuid", id);
        String hora = "UPDATE parametro_hotel SET hora_check_out = ?::time WHERE id = "
                + "(SELECT parametro_id FROM reserva WHERE id = ?::uuid)";
        String cuerpo = checkIn(h1, huesped("PASAPORTE", "MAD1", "x", true));

        jdbc.update(hora, "00:00", id);
        String antes = foto(id);
        operar(id, "check-in", "RECEPCIONISTA", cuerpo).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].mensaje", containsString("hasta el " + HOY + " a las 00:00")));
        assertEquals(antes, foto(id));

        jdbc.update(hora, "23:59:59", id);
        operar(id, "check-in", "RECEPCIONISTA", cuerpo).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].estado").value("EN_CURSO"))
                .andExpect(jsonPath("$.data[0].checkIn", containsString(HOY.toString())))
                .andExpect(jsonPath("$.data[0].fechaLlegada").value(HOY.minusDays(1).toString()))
                .andExpect(jsonPath("$.data[0].fechaSalida").value(HOY.toString()))
                .andExpect(jsonPath("$.data[0].habitaciones[0].noches.length()").value(1))
                .andExpect(jsonPath("$.data[0].habitaciones[0].noches[0].fecha")
                        .value(HOY.minusDays(1).toString()))
                .andExpect(jsonPath("$.data[0].total").value(115.00));
    }

    private void esperar422(String id, String cuerpo, String campo) throws Exception {
        operar(id, "check-in", "RECEPCIONISTA", cuerpo).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value(campo));
    }

    @Test
    void unHuespedConocidoSeActualizaYElGerenteAutorizaElSaldo() throws Exception {
        for (String nombres : List.of("Antes", "Después")) {
            String id = crear(0, 1, "50", h1);
            operar(id, "check-in", "ADMINISTRADOR", checkIn(h1, huesped("PASAPORTE", "CON1", nombres, true)))
                    .andExpect(status().isOk());
            assertEquals(nombres, texto("SELECT nombres FROM huesped WHERE identificacion = 'CON1'"));
            String antes = foto(id);
            String autorizar = "{\"autorizarSaldo\":true}";
            operar(id, "check-out", "GERENTE", "{}").andExpect(status().isConflict());
            operar(id, "check-out", "RECEPCIONISTA", autorizar).andExpect(status().isForbidden());
            assertEquals(antes, foto(id));
            operar(id, "check-out", "GERENTE", autorizar).andExpect(status().isOk())
                    .andExpect(jsonPath("$.data[0].saldo").value(65.00));
            assertEquals(ID_ADMIN, texto("SELECT autorizado_por FROM reserva WHERE id = ?::uuid", id));
            operar(id, "pagos", "RECEPCIONISTA", pago("65")).andExpect(status().isConflict());
            mvc.perform(patch(HABITACIONES + "/" + h1 + "/limpieza").with(perfil("ADMINISTRADOR")))
                    .andExpect(status().isOk());
        }
    }

    // ---------- Permisos y documentación ----------

    @ParameterizedTest
    @CsvSource({
            // modificar, cancelar, check-in, check-out, limpieza; 404 significa que pasó la seguridad
            "ADMINISTRADOR, 404, 404, 404, 404, 404",
            "RECEPCIONISTA, 404, 404, 404, 404, 403",
            "GERENTE,       403, 404, 403, 404, 403",
            "CONTADOR,      403, 403, 403, 403, 403",
            "AMA_DE_LLAVES, 403, 403, 403, 403, 404"
    })
    void permisosPorPerfil(String perfil, int modificar, int cancelar, int checkIn, int checkOut, int limpieza)
            throws Exception {
        String id = UUID.randomUUID().toString();
        enviar(put(RESERVAS + "/" + id), perfil, cuerpoModificar(1, 1, 1, h1)).andExpect(status().is(modificar));
        operar(id, "cancelacion", perfil, "{\"motivo\":\"x\"}").andExpect(status().is(cancelar));
        operar(id, "check-in", perfil, checkIn(h1, huesped("PASAPORTE", "PE1", "x", true)))
                .andExpect(status().is(checkIn));
        operar(id, "check-out", perfil, "{}").andExpect(status().is(checkOut));
        mvc.perform(patch(HABITACIONES + "/" + id + "/limpieza").with(perfil(perfil)))
                .andExpect(status().is(limpieza));
        mvc.perform(patch(HABITACIONES + "/" + id + "/mantenimiento").with(perfil("AMA_DE_LLAVES"))
                .contentType(MediaType.APPLICATION_JSON).content("{\"mantenimiento\":true}"))
                .andExpect(status().isForbidden());
        mvc.perform(get(RESERVAS).with(perfil("GERENTE"))).andExpect(status().isForbidden());
        mvc.perform(post(RESERVAS + "/" + id + "/check-out")).andExpect(status().isUnauthorized());
    }

    @Test
    void swaggerDocumentaLosEndpoints() throws Exception {
        ResultActions docs = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + RESERVAS + "/{id}'].put.responses['422']").exists())
                .andExpect(jsonPath("$.paths['" + HABITACIONES + "/{id}/limpieza'].patch.responses['409']").exists());
        for (String operacion : List.of("cancelacion", "check-in", "check-out")) {
            docs.andExpect(jsonPath("$.paths['" + RESERVAS + "/{id}/" + operacion + "'].post.responses['409']")
                    .exists());
        }
    }
}
