package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.FormaPago;
import ec.edu.ups.sgrh.model.Perfil;
import ec.edu.ups.sgrh.model.TipoCuenta;
import ec.edu.ups.sgrh.request.CuentaContableActualizarRequest;
import ec.edu.ups.sgrh.request.CuentaContableCrearRequest;
import ec.edu.ups.sgrh.request.GastoRequest;
import ec.edu.ups.sgrh.request.LoginRequest;
import ec.edu.ups.sgrh.request.PagoRequest;
import ec.edu.ups.sgrh.request.ReglaContableRequest;
import ec.edu.ups.sgrh.request.UsuarioActualizarRequest;
import ec.edu.ups.sgrh.service.AuthService;
import ec.edu.ups.sgrh.service.CuentaContableService;
import ec.edu.ups.sgrh.service.GastoService;
import ec.edu.ups.sgrh.service.PagoService;
import ec.edu.ups.sgrh.service.ReglaContableService;
import ec.edu.ups.sgrh.service.UsuarioService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.RepeatedTest;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Operaciones simultáneas sobre usuarios (A-07) y cuentas contables (A-08) contra PostgreSQL 16 real.
 * <p>
 * {@link #cruzar} fuerza la carrera en lugar de esperar a que ocurra: la segunda operación empieza cuando
 * la primera ya terminó su trabajo, pero aún no lo ha confirmado. Las pruebas "a la vez" lanzan muchas
 * operaciones sin orden, para buscar interbloqueos.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
class SimultaneidadIntegracionTest {

    private static final int RONDAS = 5;
    private static final UUID ACTOR = UUID.fromString("00000000-0000-0000-0000-000000000001");
    private static final String CLAVE = "ClavePrueba2026";
    private static final String CLAVE_HASH = new BCryptPasswordEncoder(4).encode(CLAVE);
    private static final AtomicInteger SECUENCIA = new AtomicInteger(100);

    @Container
    static final PostgreSQLContainer POSTGRES = new PostgreSQLContainer("postgres:16");

    @DynamicPropertySource
    static void propiedades(DynamicPropertyRegistry registro) {
        registro.add("SPRING_DATASOURCE_URL", POSTGRES::getJdbcUrl);
        registro.add("SPRING_DATASOURCE_USERNAME", POSTGRES::getUsername);
        registro.add("SPRING_DATASOURCE_PASSWORD", POSTGRES::getPassword);
        registro.add("SGRH_JWT_SECRET", () -> "clave-de-integracion-de-al-menos-32-caracteres");
        registro.add("SGRH_ADMIN_CLAVE_HASH", () -> CLAVE_HASH);
    }

    @Autowired
    private MockMvc mvc;
    @Autowired
    private JdbcTemplate jdbc;
    @Autowired
    private PlatformTransactionManager transacciones;
    @Autowired
    private AuthService auth;
    @Autowired
    private UsuarioService usuarios;
    @Autowired
    private CuentaContableService cuentas;
    @Autowired
    private ReglaContableService reglas;
    @Autowired
    private GastoService gastos;
    @Autowired
    private PagoService pagos;

    /** Cuentas nuevas en cada ronda: una agrupadora, dos de gasto, dos de activo y una de ingreso. */
    private String grupo;
    private String gasto;
    private String gasto2;
    private String caja;
    private String bancos;
    private String ingreso;

    @BeforeEach
    void preparar() {
        int n = SECUENCIA.incrementAndGet();
        grupo = cuenta("6." + n, "GASTO", false);
        gasto = cuenta("5." + n, "GASTO", true);
        gasto2 = cuenta("5." + n + ".9", "GASTO", true);
        caja = cuenta("1." + n, "ACTIVO", true);
        bancos = cuenta("1." + n + ".9", "ACTIVO", true);
        ingreso = cuenta("4." + n, "INGRESO", true);
        jdbc.update("DELETE FROM regla_contable");
        jdbc.update("UPDATE usuario SET activo = false");
    }

    // ---------- Usuarios (A-07) ----------

    @RepeatedTest(RONDAS)
    void dosAdministradoresNoSeDesactivanEntreSi() {
        UUID a = usuario("ADMINISTRADOR");
        UUID b = usuario("ADMINISTRADOR");
        Cruce c = cruzar(() -> usuarios.cambiarActivo(b, false, a), () -> usuarios.cambiarActivo(a, false, b));
        assertRechazo(ConflictoException.class, c);
        assertEquals(List.of(a), administradoresActivos());
    }

    @RepeatedTest(RONDAS)
    void dosAdministradoresNoSeCambianElPerfilEntreSi() {
        UUID a = usuario("ADMINISTRADOR");
        UUID b = usuario("ADMINISTRADOR");
        Cruce c = cruzar(() -> cambiarPerfil(b, Perfil.CONTADOR, a), () -> cambiarPerfil(a, Perfil.GERENTE, b));
        assertRechazo(ConflictoException.class, c);
        assertEquals(List.of(a), administradoresActivos());
    }

    @RepeatedTest(RONDAS)
    void desactivarYCambiarPerfilTambienSeExcluyen() {
        UUID a = usuario("ADMINISTRADOR");
        UUID b = usuario("ADMINISTRADOR");
        assertRechazo(ConflictoException.class,
                cruzar(() -> usuarios.cambiarActivo(b, false, a), () -> cambiarPerfil(a, Perfil.GERENTE, b)));
        assertEquals(List.of(a), administradoresActivos());
    }

    /** Un inicio de sesión que pone los intentos en 0 no debe reactivar a quien se está desactivando. */
    @RepeatedTest(RONDAS)
    void iniciarSesionNoDeshaceUnaDesactivacionSimultanea() {
        UUID id = usuario("CONTADOR");
        jdbc.update("UPDATE usuario SET intentos_fallidos = 2 WHERE id = ?", id);
        String nombre = jdbc.queryForObject("SELECT usuario FROM usuario WHERE id = ?", String.class, id);
        Cruce c = cruzar(() -> usuarios.cambiarActivo(id, false, ACTOR), () -> auth.login(new LoginRequest(nombre,
                CLAVE)));
        assertNull(c.error());
        assertFalse(jdbc.queryForObject("SELECT activo FROM usuario WHERE id = ?", Boolean.class, id));
    }

    /** Todos contra todos, junto con desbloqueos: queda exactamente uno y no hay interbloqueos. */
    @RepeatedTest(RONDAS)
    void variosAdministradoresALaVezDejanUno() {
        List<UUID> ids = new ArrayList<>();
        for (int i = 0; i < 6; i++) {
            ids.add(usuario("ADMINISTRADOR"));
        }
        List<Runnable> tareas = new ArrayList<>();
        for (int i = 0; i < ids.size(); i++) {
            UUID actor = ids.get(i);
            UUID otro = ids.get((i + 1) % ids.size());
            tareas.add(() -> usuarios.cambiarActivo(otro, false, actor));
            if (i % 2 == 0) {
                tareas.add(() -> usuarios.desbloquear(otro, actor));
            }
        }
        List<Throwable> errores = aLaVez(tareas);
        assertEquals(1, errores.size(), errores::toString);
        assertEquals(ConflictoException.class, errores.getFirst().getClass());
        assertEquals(1, administradoresActivos().size());
    }

    // ---------- Cuentas y reglas (A-08) ----------

    @RepeatedTest(RONDAS)
    void subcuentaFrenteAPadreQuePasaASerDeMovimiento() {
        String hija = grupo + ".1";
        assertRechazo(ReglaNegocioException.class,
                cruzar(() -> editar(grupo, TipoCuenta.GASTO, true), () -> crearSubcuenta(hija)));
        editar(grupo, TipoCuenta.GASTO, false);
        assertRechazo(ConflictoException.class,
                cruzar(() -> crearSubcuenta(hija), () -> editar(grupo, TipoCuenta.GASTO, true)));
    }

    /** También al mover una cuenta existente debajo de la que cambia. */
    @RepeatedTest(RONDAS)
    void moverUnaCuentaFrenteAPadreQuePasaASerDeMovimiento() {
        String suelta = cuenta(grupo + ".7", "GASTO", true);
        Runnable mover = () -> cuentas.actualizar(suelta,
                new CuentaContableActualizarRequest(grupo, "x", TipoCuenta.GASTO, true), ACTOR);
        assertRechazo(ReglaNegocioException.class,
                cruzar(() -> editar(grupo, TipoCuenta.GASTO, true), mover));
        editar(grupo, TipoCuenta.GASTO, false);
        assertRechazo(ConflictoException.class, cruzar(mover, () -> editar(grupo, TipoCuenta.GASTO, true)));
    }

    @RepeatedTest(RONDAS)
    void reglaFrenteACuentaQueSeDesactiva() {
        assertRechazo(ReglaNegocioException.class,
                cruzar(() -> cuentas.cambiarActivo(caja, false, ACTOR), () -> crearRegla("PAGO", caja, ingreso)));
        cuentas.cambiarActivo(caja, true, ACTOR);
        assertRechazo(ConflictoException.class,
                cruzar(() -> crearRegla("PAGO", caja, ingreso), () -> cuentas.cambiarActivo(ingreso, false, ACTOR)));
    }

    @RepeatedTest(RONDAS)
    void editarReglaFrenteACuentaQueDejaDeSerDeMovimiento() {
        UUID regla = crearRegla("PAGO", caja, ingreso);
        Runnable cambiar = () -> reglas.actualizar(regla,
                new ReglaContableRequest("PAGO", null, bancos, ingreso), ACTOR);
        Runnable agrupar = () -> editar(bancos, TipoCuenta.ACTIVO, false);
        assertRechazo(ReglaNegocioException.class, cruzar(agrupar, cambiar));
        editar(bancos, TipoCuenta.ACTIVO, true);
        assertRechazo(ConflictoException.class, cruzar(cambiar, agrupar));
    }

    /** Aquí ya protegían las claves foráneas; ahora, además, la respuesta es la de la regla incumplida. */
    @RepeatedTest(RONDAS)
    void eliminarFrenteAReglaYSubcuenta() {
        assertRechazo(ConflictoException.class,
                cruzar(() -> crearRegla("PAGO", caja, ingreso), () -> cuentas.eliminar(caja, ACTOR)));
        assertRechazo(ReglaNegocioException.class,
                cruzar(() -> cuentas.eliminar(grupo, ACTOR), () -> crearSubcuenta(grupo + ".1")));
    }

    // ---------- Gastos y pagos frente a cambios de cuentas (A-08) ----------

    @RepeatedTest(RONDAS)
    void gastoFrenteACambiosDeSuCuenta() {
        crearRegla("GASTO", gasto2, caja);
        assertRechazo(ReglaNegocioException.class,
                cruzar(() -> cuentas.cambiarActivo(gasto, false, ACTOR), () -> registrarGasto(gasto)));
        cuentas.cambiarActivo(gasto, true, ACTOR);
        assertRechazo(ReglaNegocioException.class,
                cruzar(() -> editar(gasto, TipoCuenta.ACTIVO, true), () -> registrarGasto(gasto)));
        editar(gasto, TipoCuenta.GASTO, false);
        editar(gasto, TipoCuenta.GASTO, true);
        assertRechazo(ReglaNegocioException.class,
                cruzar(() -> editar(gasto, TipoCuenta.GASTO, false), () -> registrarGasto(gasto)));
        editar(gasto, TipoCuenta.GASTO, true);
        assertRechazo(ConflictoException.class,
                cruzar(() -> registrarGasto(gasto), () -> editar(gasto, TipoCuenta.GASTO, false)));
    }

    @RepeatedTest(RONDAS)
    void cambiarElTipoEsperaAlGastoEnCurso() {
        crearRegla("GASTO", gasto2, caja);
        assertRechazo(ConflictoException.class,
                cruzar(() -> registrarGasto(gasto), () -> editar(gasto, TipoCuenta.ACTIVO, true)));
    }

    /** La cuenta sale de la regla y se desactiva mientras el gasto todavía ve la regla anterior. */
    @RepeatedTest(RONDAS)
    void gastoFrenteALaCuentaDelHaberQueSeDesactiva() {
        UUID regla = crearRegla("GASTO", gasto2, caja);
        assertRechazo(ReglaNegocioException.class, cruzar(() -> {
            reglas.actualizar(regla, new ReglaContableRequest("GASTO", null, gasto2, bancos), ACTOR);
            cuentas.cambiarActivo(caja, false, ACTOR);
        }, () -> registrarGasto(gasto)));
    }

    @RepeatedTest(RONDAS)
    void pagoFrenteACambiosDeSusCuentas() throws Exception {
        UUID regla = crearRegla("PAGO", caja, ingreso);
        UUID reserva = reserva();
        assertRechazo(ConflictoException.class,
                cruzar(() -> pagar(reserva), () -> editar(caja, TipoCuenta.GASTO, true)));
        assertRechazo(ReglaNegocioException.class, cruzar(() -> {
            reglas.actualizar(regla, new ReglaContableRequest("PAGO", null, bancos, ingreso), ACTOR);
            cuentas.cambiarActivo(caja, false, ACTOR);
        }, () -> pagar(reserva)));
    }

    /** Bloqueo compartido: el segundo termina sin esperar a que el primero confirme. */
    @RepeatedTest(RONDAS)
    void pagosYGastosConLasMismasCuentasNoSeEsperan() throws Exception {
        crearRegla("PAGO", caja, ingreso);
        crearRegla("GASTO", gasto2, caja);
        UUID una = reserva();
        UUID otra = reserva();
        for (Cruce c : List.of(cruzar(() -> pagar(una), () -> pagar(otra)),
                cruzar(() -> registrarGasto(gasto), () -> registrarGasto(gasto)),
                cruzar(() -> pagar(una), () -> registrarGasto(gasto)))) {
            assertNull(c.error());
            assertFalse(c.espero());
        }
    }

    /** Operaciones que usan las mismas cuentas en órdenes opuestos: ninguna debe acabar en interbloqueo. */
    @RepeatedTest(RONDAS)
    void operacionesMezcladasSinInterbloqueos() throws Exception {
        crearRegla("PAGO", caja, ingreso);
        crearRegla("GASTO", gasto2, caja);
        UUID reserva = reserva();
        List<Runnable> tareas = new ArrayList<>();
        for (int i = 0; i < 3; i++) {
            tareas.add(() -> registrarGasto(gasto));
            tareas.add(() -> pagar(reserva));
            tareas.add(() -> reglas.crear(new ReglaContableRequest("PAGO", FormaPago.TARJETA, gasto, caja), ACTOR));
            tareas.add(() -> reglas.crear(new ReglaContableRequest("PAGO", FormaPago.TARJETA, caja, gasto), ACTOR));
        }
        tareas.add(() -> editar(gasto, TipoCuenta.GASTO, true));
        tareas.add(() -> editar(caja, TipoCuenta.ACTIVO, true));
        assertEquals(List.of(), aLaVez(tareas));
    }

    // ---------- Utilidades ----------

    /** Resultado de la segunda operación: su error, si lo hubo, y si tuvo que esperar a la primera. */
    private record Cruce(Throwable error, boolean espero) {
    }

    private static void assertRechazo(Class<? extends Exception> esperada, Cruce cruce) {
        assertTrue(cruce.error() != null, "La segunda operación no se rechazó");
        assertEquals(esperada, cruce.error().getClass(), () -> cruce.error().toString());
        assertTrue(cruce.espero());
    }

    /** Lanza la segunda operación con la primera hecha y sin confirmar; confirma cuando termina o espera. */
    private Cruce cruzar(Runnable primera, Runnable segunda) {
        AtomicBoolean espero = new AtomicBoolean();
        CompletableFuture<Throwable> futura = new TransactionTemplate(transacciones).execute(tx -> {
            primera.run();
            // Lo pendiente en JPA pasa a la base, como justo antes de confirmar.
            tx.flush();
            CompletableFuture<Throwable> f = CompletableFuture.supplyAsync(() -> error(segunda), hilo());
            long limite = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
            while (!f.isDone() && !espero.get()) {
                assertTrue(System.nanoTime() < limite, "La segunda operación ni terminó ni quedó en espera");
                espero.set(alguienEspera());
                pausa();
            }
            return f;
        });
        return new Cruce(futura.orTimeout(20, TimeUnit.SECONDS).join(), espero.get());
    }

    private boolean alguienEspera() {
        return jdbc.queryForObject("SELECT count(*) > 0 FROM pg_stat_activity WHERE wait_event_type = 'Lock' "
                + "AND datname = current_database()", Boolean.class);
    }

    private static void pausa() {
        try {
            Thread.sleep(5);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException(e);
        }
    }

    private static Executor hilo() {
        return tarea -> new Thread(tarea).start();
    }

    private static Throwable error(Runnable tarea) {
        try {
            tarea.run();
            return null;
        } catch (Exception e) {
            return e;
        }
    }

    /** Errores de las tareas, lanzadas a la vez y en orden aleatorio. */
    private static List<Throwable> aLaVez(List<Runnable> tareas) {
        Collections.shuffle(tareas);
        CountDownLatch salida = new CountDownLatch(1);
        List<CompletableFuture<Throwable>> futuras = tareas.stream().map(t -> CompletableFuture.supplyAsync(() -> {
            try {
                salida.await();
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return e;
            }
            return error(t);
        }, hilo())).toList();
        salida.countDown();
        return futuras.stream().map(f -> f.orTimeout(30, TimeUnit.SECONDS).join())
                .filter(Objects::nonNull).toList();
    }

    private String cuenta(String codigo, String tipo, boolean movimiento) {
        jdbc.update("INSERT INTO cuenta_contable (codigo, nombre, tipo, es_movimiento) VALUES (?, 'x', ?, ?)",
                codigo, tipo, movimiento);
        return codigo;
    }

    private UUID usuario(String perfil) {
        int n = SECUENCIA.incrementAndGet();
        return jdbc.queryForObject("INSERT INTO usuario (nombres, cedula, correo, usuario, clave_hash, perfil) "
                        + "VALUES ('Persona Ficticia', ?, 'x@example.com', ?, ?, ?) RETURNING id", UUID.class,
                String.format("%010d", n), "usuario" + n, CLAVE_HASH, perfil);
    }

    private List<UUID> administradoresActivos() {
        return jdbc.queryForList("SELECT id FROM usuario WHERE activo AND perfil = 'ADMINISTRADOR'", UUID.class);
    }

    private void cambiarPerfil(UUID id, Perfil perfil, UUID actor) {
        String[] datos = jdbc.queryForObject("SELECT cedula, usuario FROM usuario WHERE id = ?",
                (f, i) -> new String[]{f.getString(1), f.getString(2)}, id);
        usuarios.actualizar(id, new UsuarioActualizarRequest("Persona Ficticia", datos[0], "x@example.com", datos[1],
                null, perfil), actor);
    }

    private void editar(String codigo, TipoCuenta tipo, boolean movimiento) {
        cuentas.actualizar(codigo, new CuentaContableActualizarRequest(null, "x", tipo, movimiento), ACTOR);
    }

    private void crearSubcuenta(String codigo) {
        cuentas.crear(new CuentaContableCrearRequest(codigo, grupo, "x", TipoCuenta.GASTO, true), ACTOR);
    }

    private UUID crearRegla(String operacion, String debe, String haber) {
        return reglas.crear(new ReglaContableRequest(operacion, null, debe, haber), ACTOR).id();
    }

    private void registrarGasto(String cuenta) {
        gastos.registrar(new GastoRequest(LocalDate.of(2026, 12, 1), "x", "x", cuenta, BigDecimal.ONE,
                "F-" + SECUENCIA.incrementAndGet(), FormaPago.EFECTIVO), ACTOR);
    }

    private void pagar(UUID reserva) {
        pagos.registrar(reserva, new PagoRequest(FormaPago.EFECTIVO, BigDecimal.ONE, null), ACTOR);
    }

    private UUID insertar(String sql, Object... valores) {
        return jdbc.queryForObject(sql + " RETURNING id", UUID.class, valores);
    }

    private UUID reserva() throws Exception {
        String n = "S" + SECUENCIA.incrementAndGet();
        insertar("INSERT INTO parametro_hotel (usuario_id, vigente_desde, nombre_hotel, ruc, porcentaje_iva, "
                + "hora_check_in, hora_check_out, horas_sin_penalidad, porcentaje_penalidad, max_consumidor_final) "
                + "VALUES (?, clock_timestamp(), 'Hotel', '0190001237001', 15, '14:00', '12:00', 48, 50, 50)", ACTOR);
        UUID cliente = insertar("INSERT INTO cliente (tipo_identificacion, identificacion, nombres_razon_social, "
                + "nacionalidad, telefono, correo, direccion, consentimiento) VALUES ('PASAPORTE', ?, 'x', 'x', 'x', "
                + "'x@example.com', 'x', true)", n);
        UUID tipo = insertar("INSERT INTO tipo_habitacion (nombre, capacidad_maxima, descripcion) "
                + "VALUES (?, 2, 'x')", n);
        insertar("INSERT INTO tarifa (tipo_id, temporada, fecha_inicio, fecha_fin, precio_noche) "
                + "VALUES (?, 'x', '2030-01-01', '2030-12-31', 100)", tipo);
        UUID habitacion = insertar("INSERT INTO habitacion (tipo_id, numero, piso, estado) "
                + "VALUES (?, ?, 1, 'DISPONIBLE')", tipo, n);
        return UUID.fromString(JsonPath.read(mvc.perform(post("/api/v1/reservas")
                        .with(jwt().jwt(j -> j.subject(ACTOR.toString()))
                                .authorities(new SimpleGrantedAuthority("ROLE_ADMINISTRADOR")))
                        .contentType(MediaType.APPLICATION_JSON).content("""
                                {"clienteId":"%s","habitacionIds":["%s"],"fechaLlegada":"2030-05-01",
                                 "fechaSalida":"2030-05-02","adultos":1,"ninos":0,"canal":"MOSTRADOR"}"""
                                .formatted(cliente, habitacion)))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.data[0].id"));
    }
}
