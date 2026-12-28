package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import ec.edu.ups.sgrh.repository.RegistroBitacoraRepository;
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
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.sql.SQLException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

import static org.hamcrest.Matchers.contains;
import static org.hamcrest.Matchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integración del Módulo 7 contra PostgreSQL 16 real (Testcontainers): migración V7, pagos,
 * anticipo, ingresos y asientos contables. El total de cada reserva es 38.35 (33.35 más 5.00 de
 * IVA) y su anticipo mínimo, 11.51 (el 30 % es 11.505).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class Modulo7IntegracionTest {

    private static final String RESERVAS = "/api/v1/reservas";
    private static final String CUENTAS = "/api/v1/cuentas-contables";
    private static final String ID_ADMIN = "00000000-0000-0000-0000-000000000001";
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

    private String clienteId;
    private String habitacionId;

    /** Cada prueba parte de una habitación nueva y de una regla PAGO para efectivo y otra general. */
    @BeforeEach
    void preparar() {
        insertar("INSERT INTO parametro_hotel (usuario_id, vigente_desde, nombre_hotel, ruc, porcentaje_iva, "
                + "hora_check_in, hora_check_out, horas_sin_penalidad, porcentaje_penalidad, max_consumidor_final) "
                + "VALUES ('" + ID_ADMIN + "', clock_timestamp(), 'Hotel', '0190001237001', 15, '14:00', '12:00', 48, "
                + "50, 50) RETURNING id");
        clienteId = insertar("INSERT INTO cliente (tipo_identificacion, identificacion, nombres_razon_social, "
                + "nacionalidad, telefono, correo, direccion, consentimiento) VALUES ('PASAPORTE', 'PAG"
                + SECUENCIA.incrementAndGet() + "', 'Persona Ficticia', 'x', 'x', 'x@example.com', 'x', true) "
                + "RETURNING id");
        String tipoId = tipo(2);
        insertar("INSERT INTO tarifa (tipo_id, temporada, fecha_inicio, fecha_fin, precio_noche) VALUES ('" + tipoId
                + "', 'x', '2030-01-01', '2030-12-31', 33.35) RETURNING id");
        habitacionId = habitacion(tipoId, "P" + SECUENCIA.incrementAndGet());
        for (String codigo : List.of("1.1", "1.2", "4.1")) {
            jdbc.update("INSERT INTO cuenta_contable (codigo, nombre, tipo, es_movimiento) VALUES (?, 'x', 'ACTIVO', "
                    + "true) ON CONFLICT (codigo) DO UPDATE SET activo = true, es_movimiento = true", codigo);
        }
        jdbc.update("DELETE FROM regla_contable");
        regla("'EFECTIVO'", "1.1");
        regla("NULL", "1.2");
    }

    private void regla(String formaPago, String cuentaDebe) {
        jdbc.update("INSERT INTO regla_contable (operacion, forma_pago, cuenta_debe_codigo, cuenta_haber_codigo) "
                + "VALUES ('PAGO', " + formaPago + ", '" + cuentaDebe + "', '4.1')");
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

    private static String pago(String formaPago, String valor) {
        return "{\"formaPago\":\"" + formaPago + "\",\"valor\":" + valor + ",\"referencia\":\"Dato privado\"}";
    }

    private ResultActions reservar(String anticipo) throws Exception {
        return mvc.perform(post(RESERVAS).with(perfil("RECEPCIONISTA")).contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"clienteId":"%s","habitacionIds":["%s"],"fechaLlegada":"2030-05-01",
                         "fechaSalida":"2030-05-02","adultos":1,"ninos":0,"canal":"MOSTRADOR","anticipo":%s}"""
                        .formatted(clienteId, habitacionId, anticipo)));
    }

    private String crearReserva() throws Exception {
        return JsonPath.read(reservar("null").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].total").value(38.35))
                .andReturn().getResponse().getContentAsString(), "$.data[0].id");
    }

    private ResultActions pagar(String reservaId, String cuerpo) throws Exception {
        return mvc.perform(post(RESERVAS + "/" + reservaId + "/pagos").with(perfil("RECEPCIONISTA"))
                .contentType(MediaType.APPLICATION_JSON).content(cuerpo));
    }

    private ResultActions consultar(String ruta) throws Exception {
        return mvc.perform(get(ruta).with(perfil("CONTADOR"))).andExpect(status().isOk());
    }

    private List<String> acciones(String entidad, String id) {
        return bitacoraRepository.findByEntidadAndIdEntidadOrderByFechaHoraAsc(entidad, id).stream()
                .map(r -> r.getAccion()).toList();
    }

    /** Filas de todo lo que guarda una reserva con anticipo. */
    private Map<String, Object> filas() {
        return jdbc.queryForMap("SELECT (SELECT count(*) FROM reserva) r, (SELECT count(*) FROM noche_reserva) n, "
                + "(SELECT count(*) FROM pago) p, (SELECT count(*) FROM ingreso) i, "
                + "(SELECT count(*) FROM asiento_contable) a, (SELECT count(*) FROM linea_asiento) l, "
                + "(SELECT count(*) FROM registro_bitacora) b");
    }

    // ---------- Pagos ----------

    @Test
    void cadaPagoGuardaSuIngresoYSuAsientoCuadrado(CapturedOutput salida) throws Exception {
        String id = crearReserva();
        String json = pagar(id, pago("EFECTIVO", "20.35")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].saldoReserva").value(18.00))
                .andExpect(jsonPath("$.data[0].estadoReserva").value("CONFIRMADA"))
                .andReturn().getResponse().getContentAsString();
        String pagoId = JsonPath.read(json, "$.data[0].id");
        // Sin regla para tarjeta: usa la general.
        pagar(id, pago("TARJETA", "18")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].saldoReserva").value(0.00));

        List<String> lineas = jdbc.queryForList("SELECT concat_ws(' ', l.orden, l.cuenta_codigo, l.debe, l.haber) "
                + "FROM linea_asiento l JOIN asiento_contable a ON a.id = l.asiento_id JOIN ingreso i "
                + "ON i.id = a.ingreso_id JOIN pago p ON p.id = i.pago_id WHERE p.reserva_id = ?::uuid "
                + "AND i.valor = p.valor ORDER BY a.numero, l.orden", String.class, id);
        assertEquals(List.of("1 1.1 20.35 0.00", "2 4.1 0.00 20.35", "1 1.2 18.00 0.00", "2 4.1 0.00 18.00"), lineas);
        assertEquals(List.of("CREAR"), acciones("Pago", pagoId));
        assertEquals(List.of("CREAR", "CONFIRMAR"), acciones("Reserva", id));
        assertFalse(salida.getAll().contains("Dato privado"));

        consultar(RESERVAS + "/" + id + "/pagos").andExpect(jsonPath("$.data[*].valor", contains(20.35, 18.00)));
        consultar(RESERVAS + "/" + id + "/pagos?size=1&page=1").andExpect(jsonPath("$.data[*].valor", contains(18.00)));
        consultar(RESERVAS + "/" + id).andExpect(jsonPath("$.data[0].saldo").value(0.00))
                .andExpect(jsonPath("$.data[0].estado").value("CONFIRMADA"));
        consultar(RESERVAS + "?size=100").andExpect(jsonPath("$.data[?(@.id == '" + id + "')].saldo", contains(0.0)));
        pagar(id, pago("EFECTIVO", "0.01")).andExpect(status().isUnprocessableContent());
    }

    @Test
    void variosPagosAcumuladosConfirmanLaReserva() throws Exception {
        String id = crearReserva();
        pagar(id, pago("EFECTIVO", "11.50")).andExpect(jsonPath("$.data[0].estadoReserva").value("PENDIENTE"));
        pagar(id, pago("EFECTIVO", "0.01")).andExpect(jsonPath("$.data[0].estadoReserva").value("CONFIRMADA"));
        assertEquals(List.of("CREAR", "CONFIRMAR"), acciones("Reserva", id));
    }

    @Test
    void pagosQueNoSeAceptanNoGuardanNada() throws Exception {
        String id = crearReserva();
        Map<String, Object> antes = filas();
        for (String valor : List.of("38.36", "0", "-1")) {
            pagar(id, pago("EFECTIVO", valor)).andExpect(status().isUnprocessableContent())
                    .andExpect(jsonPath("$.errors[0].campo").value("valor"));
        }
        pagar(id, pago("EFECTIVO", "1.001")).andExpect(status().isBadRequest());
        pagar(id, "{}").andExpect(status().isBadRequest()).andExpect(jsonPath("$.errors.length()").value(2));
        pagar(id, pago("CHEQUE", "1")).andExpect(status().isBadRequest());
        pagar(UUID.randomUUID().toString(), pago("EFECTIVO", "1")).andExpect(status().isNotFound());
        assertEquals(antes, filas());
        for (String estado : List.of("CANCELADA", "NO_SHOW", "FINALIZADA")) {
            jdbc.update("UPDATE reserva SET estado = ? WHERE id = ?::uuid", estado, id);
            pagar(id, pago("EFECTIVO", "1")).andExpect(status().isConflict());
        }
        assertEquals(antes, filas());
        jdbc.update("UPDATE reserva SET estado = 'EN_CURSO' WHERE id = ?::uuid", id);
        pagar(id, pago("EFECTIVO", "38.35")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].estadoReserva").value("EN_CURSO"));
    }

    @Test
    void dosPagosSimultaneosNoSuperanElTotal() throws Exception {
        for (int ronda = 0; ronda < 10; ronda++) {
            preparar();
            String id = crearReserva();
            Supplier<Integer> pago = () -> {
                try {
                    return pagar(id, pago("EFECTIVO", "20")).andReturn().getResponse().getStatus();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
            };
            assertEquals(List.of(201, 422), aLaVez(List.of(pago, pago)).stream().sorted().toList());
            assertEquals(1, jdbc.queryForObject("SELECT count(*) FROM pago WHERE reserva_id = ?::uuid",
                    Integer.class, id));
        }
    }

    // ---------- Anticipo ----------

    @Test
    void elAnticipoJustoEnElLimiteConfirmaLaReserva() throws Exception {
        String json = reservar(pago("EFECTIVO", "11.51")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].estado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.data[0].saldo").value(26.84)).andReturn().getResponse().getContentAsString();
        String id = JsonPath.read(json, "$.data[0].id");
        consultar(RESERVAS + "/" + id).andExpect(jsonPath("$.data[0].estado").value("CONFIRMADA"))
                .andExpect(jsonPath("$.data[0].saldo").value(26.84));
        assertEquals(List.of("CREAR", "CONFIRMAR"), acciones("Reserva", id));
    }

    @Test
    void conUnCentavoMenosQuedaPendiente() throws Exception {
        reservar(pago("EFECTIVO", "11.50")).andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].estado").value("PENDIENTE"))
                .andExpect(jsonPath("$.data[0].saldo").value(26.85));
    }

    @Test
    void siElAnticipoFallaNoSeCreaLaReserva() throws Exception {
        Map<String, Object> antes = filas();
        reservar(pago("EFECTIVO", "38.36")).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("anticipo.valor"));
        reservar("{\"formaPago\":\"EFECTIVO\"}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("anticipo.valor"));
        jdbc.update("DELETE FROM regla_contable");
        reservar(pago("EFECTIVO", "20")).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("anticipo.formaPago"));
        assertEquals(antes, filas());
        reservar("null").andExpect(status().isCreated());
    }

    // ---------- Reglas contables ----------

    @Test
    void reglasAusentesAmbiguasOConCuentasNoUsablesRechazanElPago() throws Exception {
        String id = crearReserva();
        Map<String, Object> antes = filas();
        regla("'EFECTIVO'", "1.2");
        rechazaPorRegla(id, "EFECTIVO", "más de una");
        regla("NULL", "1.1");
        rechazaPorRegla(id, "TARJETA", "más de una");
        jdbc.update("DELETE FROM regla_contable");
        jdbc.update("INSERT INTO regla_contable (operacion, cuenta_debe_codigo, cuenta_haber_codigo) "
                + "VALUES ('GASTO', '1.1', '4.1')");
        regla("'TRANSFERENCIA'", "1.1");
        rechazaPorRegla(id, "EFECTIVO", "No hay una regla");
        for (String cambio : List.of("activo = false", "es_movimiento = false")) {
            jdbc.update("UPDATE cuenta_contable SET " + cambio + " WHERE codigo = '4.1'");
            rechazaPorRegla(id, "TRANSFERENCIA", "4.1");
            jdbc.update("UPDATE cuenta_contable SET activo = true, es_movimiento = true WHERE codigo = '4.1'");
        }
        assertEquals(antes, filas());
    }

    private void rechazaPorRegla(String id, String formaPago, String texto) throws Exception {
        pagar(id, pago(formaPago, "5")).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("formaPago"))
                .andExpect(jsonPath("$.errors[0].mensaje", containsString(texto)));
    }

    @Test
    void unaCuentaConMovimientosNoSeEliminaNiDejaDeSerDeMovimiento() throws Exception {
        pagar(crearReserva(), pago("EFECTIVO", "5")).andExpect(status().isCreated());
        jdbc.update("DELETE FROM regla_contable");
        mvc.perform(delete(CUENTAS + "/1.1").with(perfil("CONTADOR"))).andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].mensaje").value("No se puede eliminar una cuenta con movimientos"));
        mvc.perform(put(CUENTAS + "/1.1").with(perfil("CONTADOR")).contentType(MediaType.APPLICATION_JSON)
                .content("{\"nombre\":\"Caja\",\"tipo\":\"ACTIVO\",\"esMovimiento\":false}"))
                .andExpect(status().isConflict());
        assertEquals("23503", estadoSql(() -> jdbc.update("DELETE FROM cuenta_contable WHERE codigo = '1.1'")));
    }

    // ---------- Cuadre en la base de datos (Tabla 11) ----------

    @Test
    void laBaseRechazaAsientosDescuadradosAlConfirmar() throws Exception {
        String ingresoId = ingresoSinAsiento();
        assertEquals("23514", estadoSql(() -> asiento(ingresoId, "10, 0", "0, 9.99")));
        assertEquals("23514", estadoSql(() -> asiento(ingresoId, "10, 0")));
        assertEquals("23514", estadoSql(() -> asiento(ingresoId)));
        assertEquals("23514", estadoSql(() -> asiento(ingresoId, "10, 10", "0, 0")));
        assertEquals("23514", estadoSql(() -> asiento(ingresoId, "-10, 0", "0, -10")));
        assertEquals("ok", estadoSql(() -> asiento(ingresoId, "10, 0", "0, 4", "0, 6")));

        String donde = " WHERE asiento_id = (SELECT id FROM asiento_contable WHERE ingreso_id = '" + ingresoId + "')";
        assertEquals("23514", estadoSql(() -> jdbc.update("DELETE FROM linea_asiento" + donde + " AND orden = 3")));
        assertEquals("23514", estadoSql(() -> jdbc.update("DELETE FROM linea_asiento" + donde)));
        assertEquals("23514", estadoSql(() -> jdbc.update("UPDATE linea_asiento SET haber = 5" + donde
                + " AND orden = 2")));
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM linea_asiento" + donde, Integer.class));
    }

    @Test
    void elAsientoTieneExactamenteUnOrigenYNoSeRepite() throws Exception {
        String ingresoId = ingresoSinAsiento();
        String sql = "INSERT INTO asiento_contable (ingreso_id, gasto_id, fecha, detalle) VALUES (%s, %s, "
                + "'2030-01-01', 'x')";
        assertEquals("23514", estadoSql(() -> jdbc.update(sql.formatted("NULL", "NULL"))));
        assertEquals("23514", estadoSql(() -> jdbc.update(
                sql.formatted("'" + ingresoId + "'", "gen_random_uuid()"))));
        assertEquals("ok", estadoSql(() -> asiento(ingresoId, "10, 0", "0, 10")));
        assertEquals("23505", estadoSql(() -> asiento(ingresoId, "10, 0", "0, 10")));
    }

    private String ingresoSinAsiento() throws Exception {
        String pagoId = insertar("INSERT INTO pago (reserva_id, usuario_id, forma_pago, valor, fecha, referencia) "
                + "VALUES ('" + crearReserva() + "', '" + ID_ADMIN + "', 'EFECTIVO', 10, now(), '') RETURNING id");
        return insertar("INSERT INTO ingreso (pago_id, fecha, valor) VALUES ('" + pagoId
                + "', '2030-01-01', 10) RETURNING id");
    }

    /** Cada línea es "debe, haber". */
    private void asiento(String ingresoId, String... lineas) {
        String asientoId = insertar("INSERT INTO asiento_contable (ingreso_id, fecha, detalle) VALUES ('" + ingresoId
                + "', '2030-01-01', 'x') RETURNING id");
        for (int i = 0; i < lineas.length; i++) {
            jdbc.update("INSERT INTO linea_asiento (asiento_id, orden, cuenta_codigo, debe, haber) VALUES ('"
                    + asientoId + "', " + (i + 1) + ", '1.1', " + lineas[i] + ")");
        }
    }

    /** Ejecuta en una transacción y devuelve "ok" o el SQLSTATE del error, también si ocurre al confirmar. */
    private String estadoSql(Runnable sentencias) {
        try {
            new TransactionTemplate(transacciones).executeWithoutResult(e -> sentencias.run());
            return "ok";
        } catch (RuntimeException e) {
            for (Throwable t = e; t != null; t = t.getCause()) {
                if (t instanceof SQLException sql) {
                    return sql.getSQLState();
                }
            }
            throw e;
        }
    }

    // ---------- Permisos y documentación ----------

    @ParameterizedTest
    @CsvSource({
            "ADMINISTRADOR, 404, 404",
            "RECEPCIONISTA, 404, 404",
            "CONTADOR,      404, 403",
            "GERENTE,       403, 403",
            "AMA_DE_LLAVES, 403, 403"
    })
    void permisosPorPerfil(String perfil, int consultar, int registrar) throws Exception {
        String ruta = RESERVAS + "/" + UUID.randomUUID() + "/pagos";
        mvc.perform(get(ruta).with(perfil(perfil))).andExpect(status().is(consultar));
        ResultActions registro = mvc.perform(post(ruta).with(perfil(perfil)).contentType(MediaType.APPLICATION_JSON)
                .content(pago("EFECTIVO", "1"))).andExpect(status().is(registrar));
        if (registrar == 403) {
            registro.andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
        }
        mvc.perform(get(ruta)).andExpect(status().isUnauthorized());
    }

    @Test
    void unPagoNoSeEditaNiSeEliminaYSwaggerLoDocumenta() throws Exception {
        String ruta = RESERVAS + "/" + UUID.randomUUID() + "/pagos";
        mvc.perform(put(ruta).with(perfil("ADMINISTRADOR")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(delete(ruta).with(perfil("ADMINISTRADOR"))).andExpect(status().isMethodNotAllowed());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + RESERVAS + "/{id}/pagos'].post.responses['422']").exists())
                .andExpect(jsonPath("$.paths['" + RESERVAS + "/{id}/pagos'].get.responses['404']").exists())
                .andExpect(jsonPath("$.components.schemas.ReservaRequest.properties.anticipo").exists());
    }
}
