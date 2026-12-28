package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import ec.edu.ups.sgrh.service.RegistroBitacoraService;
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
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.LocalDate;
import java.time.ZoneId;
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
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integración del Módulo 10 contra PostgreSQL 16 real (Testcontainers): migración V10 y gastos con su
 * asiento. Regla GASTO de efectivo: haber 1.1 (caja); regla general: haber 1.2 (bancos). El debe de
 * ambas es 5.9, que nunca debe aparecer en un asiento.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class Modulo10IntegracionTest {

    private static final String GASTOS = "/api/v1/gastos";
    private static final String CUENTAS = "/api/v1/cuentas-contables";
    private static final String ID_ADMIN = "00000000-0000-0000-0000-000000000001";
    private static final AtomicInteger SECUENCIA = new AtomicInteger();
    private static final LocalDate HOY = LocalDate.now(ZoneId.of("America/Guayaquil"));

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
    private PlatformTransactionManager transacciones;

    @MockitoSpyBean
    private RegistroBitacoraService bitacora;

    @BeforeEach
    void preparar() {
        cuenta("1.1", "ACTIVO");
        cuenta("1.2", "ACTIVO");
        cuenta("5.1", "GASTO");
        cuenta("5.9", "GASTO");
        jdbc.update("DELETE FROM regla_contable");
        regla("GASTO", "'EFECTIVO'", "1.1");
        regla("GASTO", "NULL", "1.2");
    }

    private void cuenta(String codigo, String tipo) {
        jdbc.update("INSERT INTO cuenta_contable (codigo, nombre, tipo, es_movimiento) VALUES (?, 'x', ?, true) "
                + "ON CONFLICT (codigo) DO UPDATE SET tipo = excluded.tipo, activo = true, es_movimiento = true",
                codigo, tipo);
    }

    private void regla(String operacion, String formaPago, String haber) {
        jdbc.update("INSERT INTO regla_contable (operacion, forma_pago, cuenta_debe_codigo, cuenta_haber_codigo) "
                + "VALUES ('" + operacion + "', " + formaPago + ", '5.9', '" + haber + "')");
    }

    private static RequestPostProcessor perfil(String perfil) {
        return jwt().jwt(j -> j.subject(ID_ADMIN)).authorities(new SimpleGrantedAuthority("ROLE_" + perfil));
    }

    /** Cada gasto lleva un comprobante distinto. */
    private static String gasto(Object fecha, String cuenta, String valor, String formaPago) {
        return gasto(fecha, "Proveedor Reservado", cuenta, valor, "F-" + SECUENCIA.incrementAndGet(), formaPago);
    }

    private static String gasto(Object fecha, String proveedor, String cuenta, String valor, String comprobante,
                                String formaPago) {
        return """
                {"fecha":"%s","proveedor":"%s","concepto":"Concepto Reservado","cuentaCodigo":"%s","valor":%s,
                 "numeroComprobante":"%s","formaPago":"%s"}""".formatted(fecha, proveedor, cuenta, valor, comprobante,
                formaPago);
    }

    private static String deProveedor(String proveedor, String comprobante) {
        return gasto(HOY, proveedor, "5.1", "1", comprobante, "EFECTIVO");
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

    private ResultActions registrar(String perfil, String cuerpo) throws Exception {
        return mvc.perform(post(GASTOS).with(perfil(perfil)).contentType(MediaType.APPLICATION_JSON).content(cuerpo));
    }

    private String crear(LocalDate fecha, String valor, String formaPago) throws Exception {
        return JsonPath.read(registrar("CONTADOR", gasto(fecha, "5.1", valor, formaPago))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.data[0].id");
    }

    private ResultActions consultar(String ruta) throws Exception {
        return mvc.perform(get(ruta).with(perfil("GERENTE")));
    }

    private Map<String, Object> filas() {
        return jdbc.queryForMap("SELECT (SELECT count(*) FROM gasto) g, (SELECT count(*) FROM asiento_contable) a, "
                + "(SELECT count(*) FROM linea_asiento) l, (SELECT count(*) FROM registro_bitacora) b");
    }

    private List<String> asiento(String gastoId) {
        return jdbc.queryForList("SELECT concat_ws(' ', a.fecha, a.detalle, l.orden, l.cuenta_codigo, l.debe, l.haber)"
                + " FROM asiento_contable a JOIN linea_asiento l ON l.asiento_id = a.id WHERE a.gasto_id = ?::uuid "
                + "ORDER BY l.orden", String.class, gastoId);
    }

    // ---------- Registro ----------

    @Test
    void cadaGastoGuardaSuAsientoCuadradoConLaReglaQueCorresponde(CapturedOutput salida) throws Exception {
        LocalDate fecha = HOY.minusDays(3);
        String efectivo = crear(fecha, "45.5", "EFECTIVO");
        String detalle = fecha + " Gasto con comprobante " + jdbc.queryForObject(
                "SELECT numero_comprobante FROM gasto WHERE id = ?::uuid", String.class, efectivo);
        assertEquals(List.of(detalle + " 1 5.1 45.50 0.00", detalle + " 2 1.1 0.00 45.50"), asiento(efectivo));
        // Sin regla para tarjeta: usa la general.
        String tarjeta = crear(HOY, "0.01", "TARJETA");
        assertTrue(asiento(tarjeta).getLast().endsWith(" 2 1.2 0.00 0.01"));

        assertEquals(List.of("CREAR"), jdbc.queryForList("SELECT accion FROM registro_bitacora WHERE entidad = "
                + "'Gasto' AND id_entidad = ?", String.class, efectivo));
        consultar(GASTOS + "/" + efectivo).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].proveedor").value("Proveedor Reservado"))
                .andExpect(jsonPath("$.data[0].fecha").value(fecha.toString()))
                .andExpect(jsonPath("$.data[0].valor").value(45.50))
                .andExpect(jsonPath("$.data[0].formaPago").value("EFECTIVO"));
        assertFalse(salida.getAll().contains("Reservado"));
    }

    @Test
    void datosInvalidosNoGuardanNada() throws Exception {
        Map<String, Object> antes = filas();
        registrar("CONTADOR", "{}").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors.length()").value(7));
        registrar("CONTADOR", gasto(HOY, "5.1", "1.001", "EFECTIVO")).andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("valor"));
        registrar("CONTADOR", gasto(HOY, "5.1", "1", "CHEQUE")).andExpect(status().isBadRequest());
        registrar("CONTADOR", gasto("28/12/2026", "5.1", "1", "EFECTIVO")).andExpect(status().isBadRequest());
        rechaza(gasto(HOY.plusDays(1), "5.1", "1", "EFECTIVO"), "fecha", "posterior a hoy");
        rechaza(gasto(HOY, "5.1", "0", "EFECTIVO"), "valor", "mayor que cero");
        rechaza(gasto(HOY, "5.8", "1", "EFECTIVO"), "cuentaCodigo", "no existe");
        rechaza(gasto(HOY, "1.2", "1", "EFECTIVO"), "cuentaCodigo", "tipo GASTO");
        jdbc.update("UPDATE cuenta_contable SET es_movimiento = false WHERE codigo = '5.1'");
        rechaza(gasto(HOY, "5.1", "1", "EFECTIVO"), "cuentaCodigo", "de movimiento");
        jdbc.update("UPDATE cuenta_contable SET es_movimiento = true, activo = false WHERE codigo = '5.1'");
        rechaza(gasto(HOY, "5.1", "1", "EFECTIVO"), "cuentaCodigo", "inactiva");
        assertEquals(antes, filas());
    }

    @Test
    void reglasAusentesAmbiguasOConCuentasNoUsablesNoGuardanNada() throws Exception {
        Map<String, Object> antes = filas();
        for (String cambio : List.of("activo = false", "es_movimiento = false")) {
            jdbc.update("UPDATE cuenta_contable SET " + cambio + " WHERE codigo = '1.1'");
            rechaza(gasto(HOY, "5.1", "1", "EFECTIVO"), "formaPago", "1.1");
            cuenta("1.1", "ACTIVO");
        }
        regla("GASTO", "'EFECTIVO'", "1.2");
        rechaza(gasto(HOY, "5.1", "1", "EFECTIVO"), "formaPago", "más de una");
        regla("GASTO", "NULL", "1.1");
        rechaza(gasto(HOY, "5.1", "1", "TARJETA"), "formaPago", "más de una");
        jdbc.update("DELETE FROM regla_contable");
        regla("PAGO", "NULL", "1.1");
        rechaza(gasto(HOY, "5.1", "1", "EFECTIVO"), "formaPago", "No hay una regla");
        regla("GASTO", "NULL", "5.1");
        rechaza(gasto(HOY, "5.1", "1", "EFECTIVO"), "cuentaCodigo", "la misma");
        assertEquals(antes, filas());
    }

    private void rechaza(String cuerpo, String campo, String texto) throws Exception {
        registrar("CONTADOR", cuerpo).andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value(campo))
                .andExpect(jsonPath("$.errors[0].mensaje", containsString(texto)));
    }

    @Test
    void siFallaElUltimoPasoNoQuedaNiElGastoNiElAsiento() throws Exception {
        Map<String, Object> antes = filas();
        doThrow(new IllegalStateException("x")).when(bitacora).registrar(any(), any(), eq("Gasto"), any());
        registrar("CONTADOR", gasto(HOY, "5.1", "1", "EFECTIVO")).andExpect(status().isInternalServerError());
        assertEquals(antes, filas());
    }

    // ---------- Comprobante repetido ----------

    @Test
    void unComprobanteDelMismoProveedorSeRegistraUnaSolaVez() throws Exception {
        registrar("CONTADOR", deProveedor("Lavandería Ñandú", "Rep-1")).andExpect(status().isCreated());
        Map<String, Object> antes = filas();
        repetido(registrar("GERENTE", deProveedor("Lavandería Ñandú", "Rep-1")));
        repetido(registrar("CONTADOR", deProveedor("  LAVANDERÍA ÑANDÚ ", " rep-1  ")));
        assertEquals(antes, filas());
        registrar("CONTADOR", deProveedor("Otro", "Rep-1")).andExpect(status().isCreated());
        registrar("CONTADOR", deProveedor("Lavandería Ñandú", "Rep-2")).andExpect(status().isCreated());
        assertThrows(DataIntegrityViolationException.class, () -> insertar(" LAVANDERÍA ñandú ", " REP-1 "));
    }

    private static void repetido(ResultActions respuesta) throws Exception {
        respuesta.andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].campo").value("numeroComprobante"))
                .andExpect(jsonPath("$.errors[0].mensaje", containsString("Ya existe un gasto")));
    }

    private void insertar(String proveedor, String comprobante) {
        jdbc.update("INSERT INTO gasto (cuenta_codigo, fecha, proveedor, concepto, valor, numero_comprobante, "
                + "forma_pago) VALUES ('5.1', '2026-01-01', ?, 'x', 1, ?, 'EFECTIVO')", proveedor, comprobante);
    }

    @Test
    void dosRegistrosSimultaneosGuardanUnSoloGasto() throws Exception {
        for (int ronda = 0; ronda < 8; ronda++) {
            Map<String, Object> antes = filas();
            String comprobante = "sim-" + ronda;
            List<Integer> estados = aLaVez(List.of(registro("Simultáneo", comprobante),
                    registro("SIMULTÁNEO", comprobante.toUpperCase()))).stream().sorted().toList();
            assertEquals(List.of(201, 409), estados);
            Map<String, Object> despues = filas();
            assertEquals(List.of(1L, 1L, 2L, 1L), antes.keySet().stream()
                    .map(k -> (Long) despues.get(k) - (Long) antes.get(k)).toList());
        }
    }

    private Supplier<Integer> registro(String proveedor, String comprobante) {
        return () -> {
            try {
                ResultActions r = registrar("CONTADOR", deProveedor(proveedor, comprobante));
                int estado = r.andReturn().getResponse().getStatus();
                if (estado == 409) {
                    repetido(r);
                }
                return estado;
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
    }

    /** La consulta previa todavía no ve el otro gasto: solo el índice puede detectarlo. */
    @Test
    void elIndiceDetectaElGastoQueSeConfirmaMientrasTanto(CapturedOutput salida) throws Exception {
        CompletableFuture<Integer> registro = new TransactionTemplate(transacciones).execute(e -> {
            insertar("Reservado", "IDX-1");
            CompletableFuture<Integer> f = CompletableFuture.supplyAsync(registro("reservado", "idx-1"));
            CompletableFuture.runAsync(this::esperarBloqueo).orTimeout(20, TimeUnit.SECONDS).join();
            return f;
        });
        assertEquals(409, registro.get(20, TimeUnit.SECONDS));
        assertFalse(salida.getAll().toLowerCase().contains("reservado"));
    }

    /** Espera a que el registro quede detenido en el índice, detrás de la transacción abierta. */
    private void esperarBloqueo() {
        try {
            while (jdbc.queryForObject("SELECT count(*) FROM pg_locks WHERE NOT granted", Integer.class) == 0) {
                Thread.sleep(50);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    // ---------- Consulta ----------

    @Test
    void listaPorFechaConFiltroYPaginas() throws Exception {
        LocalDate base = LocalDate.of(2020, 5, 10);
        crear(base.plusDays(2), "3", "EFECTIVO");
        crear(base, "1", "EFECTIVO");
        crear(base.plusDays(1), "2", "EFECTIVO");
        String rango = GASTOS + "?desde=" + base + "&hasta=" + base.plusDays(2);
        consultar(rango).andExpect(status().isOk()).andExpect(jsonPath("$.data[*].valor", contains(1.0, 2.0, 3.0)));
        consultar(rango + "&size=2&page=1").andExpect(jsonPath("$.data[*].valor", contains(3.0)));
        consultar(GASTOS + "?hasta=" + base).andExpect(jsonPath("$.data[*].valor", contains(1.0)));
        consultar(GASTOS + "?size=1").andExpect(jsonPath("$.data[*].valor", contains(1.0)));
        consultar(GASTOS + "?desde=" + HOY.plusDays(1)).andExpect(jsonPath("$.data.length()").value(0));
        consultar(GASTOS + "?desde=" + HOY + "&hasta=" + base).andExpect(status().isUnprocessableContent());
        consultar(GASTOS + "?desde=x").andExpect(status().isBadRequest());
    }

    // ---------- Cuentas con movimientos (RF-03) ----------

    @Test
    void lasCuentasDeUnGastoNoSeEliminanNiCambianDeTipo() throws Exception {
        crear(HOY, "1", "EFECTIVO");
        jdbc.update("DELETE FROM regla_contable");
        for (String codigo : List.of("5.1", "1.1")) {
            mvc.perform(delete(CUENTAS + "/" + codigo).with(perfil("CONTADOR"))).andExpect(status().isConflict())
                    .andExpect(jsonPath("$.errors[0].mensaje").value("No se puede eliminar una cuenta con movimientos"));
            mvc.perform(put(CUENTAS + "/" + codigo).with(perfil("CONTADOR")).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"nombre\":\"x\",\"tipo\":\"PASIVO\",\"esMovimiento\":true}"))
                    .andExpect(status().isConflict()).andExpect(jsonPath("$.errors[0].campo").value("tipo"));
        }
        mvc.perform(delete(CUENTAS + "/5.9").with(perfil("CONTADOR"))).andExpect(status().is2xxSuccessful());
    }

    @Test
    void laBaseProtegeElGastoYSuAsiento() throws Exception {
        String id = crear(HOY, "1", "EFECTIVO");
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("DELETE FROM gasto WHERE id = ?::uuid", id));
        assertThrows(DataIntegrityViolationException.class,
                () -> jdbc.update("UPDATE gasto SET valor = 0 WHERE id = ?::uuid", id));
        assertThrows(DataIntegrityViolationException.class, () -> jdbc.update("INSERT INTO asiento_contable "
                + "(gasto_id, fecha, detalle) VALUES (gen_random_uuid(), '2026-01-01', 'x')"));
    }

    // ---------- Permisos y documentación ----------

    @ParameterizedTest
    @CsvSource({
            "ADMINISTRADOR, 200, 404, 201",
            "GERENTE,       200, 404, 201",
            "CONTADOR,      200, 404, 201",
            "RECEPCIONISTA, 403, 403, 403",
            "AMA_DE_LLAVES, 403, 403, 403"
    })
    void permisosPorPerfil(String perfil, int listar, int consultar, int registrar) throws Exception {
        String ruta = GASTOS + "/" + UUID.randomUUID();
        mvc.perform(get(GASTOS).with(perfil(perfil))).andExpect(status().is(listar));
        mvc.perform(get(ruta).with(perfil(perfil))).andExpect(status().is(consultar));
        registrar(perfil, gasto(HOY, "5.1", "1", "EFECTIVO")).andExpect(status().is(registrar));
        mvc.perform(get(GASTOS)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
    }

    @Test
    void unGastoNoSeEditaNiSeEliminaYSwaggerLoDocumenta() throws Exception {
        String ruta = GASTOS + "/" + crear(HOY, "1", "EFECTIVO");
        mvc.perform(put(ruta).with(perfil("ADMINISTRADOR")).contentType(MediaType.APPLICATION_JSON).content("{}"))
                .andExpect(status().isMethodNotAllowed());
        mvc.perform(delete(ruta).with(perfil("ADMINISTRADOR"))).andExpect(status().isMethodNotAllowed());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk())
                .andExpect(jsonPath("$.paths['" + GASTOS + "'].post.responses['422']").exists())
                .andExpect(jsonPath("$.paths['" + GASTOS + "'].get.responses['422']").exists())
                .andExpect(jsonPath("$.paths['" + GASTOS + "/{id}'].get.responses['404']").exists());
    }
}
