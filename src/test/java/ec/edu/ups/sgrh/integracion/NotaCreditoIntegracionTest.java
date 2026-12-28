package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import ec.edu.ups.sgrh.integration.PasarelaSRI;
import ec.edu.ups.sgrh.integration.RespuestaSRI;
import ec.edu.ups.sgrh.model.EstadoFactura;
import ec.edu.ups.sgrh.repository.RegistroBitacoraRepository;
import ec.edu.ups.sgrh.service.RegistroBitacoraService;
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
import org.springframework.test.context.bean.override.mockito.MockitoSpyBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.nullValue;
import static org.hamcrest.Matchers.startsWith;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doCallRealMethod;
import static org.mockito.Mockito.doReturn;
import static org.mockito.Mockito.doThrow;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Anulación de facturas con nota de crédito (RF-22) contra PostgreSQL 16 real (Testcontainers). El SRI
 * simulado autoriza salvo que la prueba indique otra cosa. Cada noche cuesta 115.00 con IVA.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class NotaCreditoIntegracionTest {

    private static final String RESERVAS = "/api/v1/reservas";
    private static final String FACTURAS = "/api/v1/facturas";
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

    @MockitoSpyBean
    private PasarelaSRI sri;

    @MockitoSpyBean
    private RegistroBitacoraService bitacora;

    private String clienteId;
    private String habitacionId;

    @BeforeEach
    void preparar() {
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

    private void sriResponde(RespuestaSRI respuesta) {
        doReturn(respuesta).when(sri).enviar(any());
    }

    private String texto(String sql, Object... args) {
        return jdbc.queryForObject(sql, String.class, args);
    }

    private static String ruta(String facturaId) {
        return FACTURAS + "/" + facturaId + "/nota-credito";
    }

    private ResultActions anular(String facturaId, String motivo) throws Exception {
        return enviar(post(ruta(facturaId)), "CONTADOR", "{\"motivo\":\"" + motivo + "\"}");
    }

    private ResultActions reenviar(String facturaId) throws Exception {
        return enviar(post(ruta(facturaId) + "/reenvio"), "CONTADOR", "");
    }

    /** Estado de la factura, estado de su nota y si la nota tiene número de autorización. */
    private String estados(String facturaId) {
        return texto("SELECT concat_ws(' ', f.estado, n.estado, "
                + "CASE WHEN n.id IS NOT NULL THEN (n.numero_autorizacion IS NOT NULL)::text END) "
                + "FROM factura f LEFT JOIN nota_credito n ON n.factura_id = f.id WHERE f.id = ?::uuid", facturaId);
    }

    private String notaId(String facturaId) {
        return texto("SELECT id FROM nota_credito WHERE factura_id = ?::uuid", facturaId);
    }

    /** Lo que una anulación no debe cambiar (P-07b). */
    private String contabilidad() {
        return texto("SELECT concat_ws('|', (SELECT count(*) FROM asiento_contable), (SELECT count(*) FROM ingreso), "
                + "(SELECT string_agg(p::text, ';' ORDER BY id) FROM pago p))");
    }

    // ---------- Anulación ----------

    @Test
    void anulaLaFacturaPermiteEmitirOtraYDejaDeContarEnElHistorial(CapturedOutput salida) throws Exception {
        String reservaId = reserva(1, "FINALIZADA");
        String pago = insertar("INSERT INTO pago (reserva_id, usuario_id, forma_pago, valor, fecha, referencia) "
                + "VALUES ('" + reservaId + "', '" + ID_ADMIN + "', 'EFECTIVO', 115, now(), '') RETURNING id");
        String contabilidad = contabilidad();
        assertTrue(contabilidad.contains(pago));
        String id = JsonPath.read(emitir(reservaId, "{}").andReturn().getResponse().getContentAsString(),
                "$.data[0].id");
        String numero = texto("SELECT numero FROM factura WHERE id = ?::uuid", id);
        facturado(115.00);

        anular(id, "  Motivo confidencial  ").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].facturaId").value(id))
                .andExpect(jsonPath("$.data[0].estado").value("AUTORIZADA"))
                .andExpect(jsonPath("$.data[0].estadoFactura").value("ANULADA"))
                .andExpect(jsonPath("$.data[0].motivo").value("Motivo confidencial"))
                .andExpect(jsonPath("$.data[0].numeroAutorizacion", startsWith("SIMULADO-")));
        assertEquals("ANULADA AUTORIZADA true", estados(id));
        assertEquals(List.of("CREAR", "AUTORIZAR"), acciones("NotaCredito", notaId(id)));
        assertEquals(List.of("CREAR", "AUTORIZAR", "ANULAR"), acciones("Factura", id));
        facturado(0.00);

        String nueva = emitir(reservaId, "{}").andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();
        assertEquals("001-001-%09d".formatted(Integer.parseInt(numero.substring(8)) + 1),
                JsonPath.read(nueva, "$.data[0].numero"));
        facturado(115.00);
        assertEquals("ANULADA AUTORIZADA true", estados(id));
        assertEquals(contabilidad, contabilidad());
        mvc.perform(get(ruta(JsonPath.read(nueva, "$.data[0].id"))).with(perfil("CONTADOR")))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errors[0].mensaje").value("La factura no tiene nota de crédito"));
        for (String privado : List.of("confidencial", "Ficticia", "PRIVADO", "<comprobante")) {
            assertFalse(salida.getAll().contains(privado), privado);
        }
    }

    private void facturado(double valor) throws Exception {
        mvc.perform(get("/api/v1/clientes/" + clienteId + "/historial").with(perfil("GERENTE")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].reservas[0].valorFacturado").value(valor))
                .andExpect(jsonPath("$.data[0].totalFacturado").value(valor));
    }

    @ParameterizedTest
    @EnumSource(value = EstadoFactura.class, names = "AUTORIZADA", mode = EnumSource.Mode.EXCLUDE)
    void soloSeAnulaUnaFacturaAutorizada(EstadoFactura estado) throws Exception {
        String id = insertar("INSERT INTO factura (reserva_id, numero, fecha_emision, subtotal, iva, total, estado, "
                + "xml_firmado, numero_autorizacion) VALUES ('" + reserva(1, "FINALIZADA") + "', '002-001-"
                + "%09d".formatted(SECUENCIA.incrementAndGet()) + "', now(), 100, 15, 115, '" + estado
                + "', 'x', 'AUT') RETURNING id");
        anular(id, "x").andExpect(status().isConflict())
                .andExpect(jsonPath("$.errors[0].mensaje", containsString(estado.name())));
        assertEquals(estado.name(), estados(id));
        reenviar(id).andExpect(status().isNotFound());
    }

    @Test
    void elMotivoEsObligatorioYLaFacturaDebeExistir() throws Exception {
        String id = factura();
        for (String cuerpo : List.of("{}", "{\"motivo\":\"   \"}", "{\"motivo\":\"" + "x".repeat(501) + "\"}")) {
            enviar(post(ruta(id)), "CONTADOR", cuerpo).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].campo").value("motivo"));
        }
        assertEquals("AUTORIZADA", estados(id));
        anular("no-es-un-id", "x").andExpect(status().isBadRequest());
        anular(UUID.randomUUID().toString(), "x").andExpect(status().isNotFound())
                .andExpect(jsonPath("$.errors[0].mensaje").value("La factura no existe"));
    }

    /** RF-22: no existen rutas para editar ni eliminar. */
    @Test
    void laFacturaNoSeEditaNiSeElimina() throws Exception {
        String id = factura();
        for (String ruta : List.of(FACTURAS + "/" + id, ruta(id))) {
            enviar(put(ruta), "ADMINISTRADOR", "{}").andExpect(status().isMethodNotAllowed());
            enviar(delete(ruta), "ADMINISTRADOR", "").andExpect(status().isMethodNotAllowed());
        }
        assertEquals("AUTORIZADA", estados(id));
    }

    // ---------- Resultados del SRI y reenvío ----------

    /** DA-02: otra conexión ya ve la nota mientras se llama al SRI, y la factura sigue AUTORIZADA. */
    @Test
    void sinRespuestaQuedaPendienteYElReenvioUsaLaMismaNota() throws Exception {
        String id = factura();
        List<String> xml = new CopyOnWriteArrayList<>();
        AtomicReference<String> vista = new AtomicReference<>();
        doAnswer(inv -> {
            xml.add(inv.getArgument(0));
            vista.set(CompletableFuture.supplyAsync(() -> estados(id)).get(10, TimeUnit.SECONDS));
            throw new IllegalStateException("sin conexión");
        }).when(sri).enviar(any());
        anular(id, "Motivo").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].estado").value("PENDIENTE_ENVIO"))
                .andExpect(jsonPath("$.data[0].estadoFactura").value("AUTORIZADA"))
                .andExpect(jsonPath("$.data[0].numeroAutorizacion").value(nullValue()));
        assertEquals("AUTORIZADA PENDIENTE_ENVIO false", vista.get());
        String nota = notaId(id);
        anular(id, "Otro").andExpect(status().isConflict());
        reenviar(id).andExpect(status().isOk()).andExpect(jsonPath("$.data[0].estado").value("PENDIENTE_ENVIO"));
        assertEquals("AUTORIZADA PENDIENTE_ENVIO false", estados(id));

        doAnswer(inv -> {
            xml.add(inv.getArgument(0));
            return RespuestaSRI.autorizada("AUT");
        }).when(sri).enviar(any());
        reenviar(id).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].id").value(nota))
                .andExpect(jsonPath("$.data[0].motivo").value("Motivo"))
                .andExpect(jsonPath("$.data[0].estadoFactura").value("ANULADA"));
        assertEquals("ANULADA AUTORIZADA true", estados(id));
        assertEquals(3, xml.size());
        assertEquals(1, xml.stream().distinct().count(), "el mismo comprobante en cada envío");
        reenviar(id).andExpect(status().isConflict());
        assertEquals(List.of("CREAR", "REENVIAR", "REENVIAR", "AUTORIZAR"), acciones("NotaCredito", nota));
    }

    @Test
    void unaRechazadaNoAnulaYSePuedeReenviar() throws Exception {
        String id = factura();
        sriResponde(RespuestaSRI.rechazada("Rechazo de prueba"));
        anular(id, "x").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].estado").value("RECHAZADA"))
                .andExpect(jsonPath("$.data[0].motivoRechazo").value("Rechazo de prueba"));
        assertEquals("AUTORIZADA RECHAZADA false", estados(id));
        anular(id, "x").andExpect(status().isConflict());
        mvc.perform(get(ruta(id)).with(perfil("RECEPCIONISTA"))).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].estado").value("RECHAZADA"))
                .andExpect(jsonPath("$.data[0].motivoRechazo").value(nullValue()));
        sriResponde(RespuestaSRI.sinRespuesta());
        reenviar(id).andExpect(status().isOk()).andExpect(jsonPath("$.data[0].estado").value("PENDIENTE_ENVIO"));
        sriResponde(RespuestaSRI.autorizada("AUT"));
        reenviar(id).andExpect(status().isOk());
        assertEquals("ANULADA AUTORIZADA true", estados(id));
        assertEquals(List.of("CREAR", "RECHAZAR", "REENVIAR", "REENVIAR", "AUTORIZAR"),
                acciones("NotaCredito", notaId(id)));
    }

    /** Falla el registro de la anulación, con el SRI ya autorizado: no cambia ni la nota ni la factura. */
    @Test
    void laNotaYLaFacturaCambianJuntasONoCambian() throws Exception {
        String id = factura();
        doThrow(new IllegalStateException("x")).when(bitacora).registrar(any(), eq("ANULAR"), any(), any());
        anular(id, "x").andExpect(status().isCreated())
                .andExpect(jsonPath("$.data[0].estado").value("PENDIENTE_ENVIO"));
        assertEquals("AUTORIZADA PENDIENTE_ENVIO false", estados(id));
        doCallRealMethod().when(bitacora).registrar(any(), any(), any(), any());
        reenviar(id).andExpect(status().isOk());
        assertEquals("ANULADA AUTORIZADA true", estados(id));
    }

    // ---------- Simultaneidad ----------

    private Supplier<Integer> codigo(Callable<ResultActions> peticion) {
        return () -> {
            try {
                return peticion.call().andReturn().getResponse().getStatus();
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        };
    }

    @Test
    void dosAnulacionesSimultaneasCreanUnaSolaNota() throws Exception {
        for (int ronda = 0; ronda < 5; ronda++) {
            String id = factura();
            Supplier<Integer> anulacion = codigo(() -> anular(id, "x"));
            assertEquals(List.of(201, 409), aLaVez(List.of(anulacion, anulacion)).stream().sorted().toList());
            assertEquals("1", texto("SELECT count(*) FROM nota_credito WHERE factura_id = ?::uuid", id));
            assertEquals("ANULADA AUTORIZADA true", estados(id));
            assertEquals(1, acciones("Factura", id).stream().filter("ANULAR"::equals).count());
        }
    }

    @Test
    void dosReenviosSimultaneosAnulanUnaSolaVez() throws Exception {
        for (int ronda = 0; ronda < 5; ronda++) {
            String id = factura();
            sriResponde(RespuestaSRI.sinRespuesta());
            anular(id, "x").andExpect(status().isCreated());
            AtomicInteger envios = new AtomicInteger();
            doAnswer(inv -> {
                envios.incrementAndGet();
                Thread.sleep(50);
                return RespuestaSRI.autorizada("AUT");
            }).when(sri).enviar(any());
            Supplier<Integer> reenvio = codigo(() -> reenviar(id));
            List<Integer> codigos = aLaVez(List.of(reenvio, reenvio));
            assertTrue(codigos.contains(200) && codigos.stream().allMatch(c -> c == 200 || c == 409),
                    codigos::toString);
            assertEquals(1, envios.get());
            assertEquals("ANULADA AUTORIZADA true", estados(id));
            assertEquals(1, acciones("Factura", id).stream().filter("ANULAR"::equals).count());
        }
    }

    // ---------- Permisos y documentación ----------

    @ParameterizedTest
    @CsvSource({
            // emitir, consultar, reenviar; 404 significa que pasó la seguridad
            "ADMINISTRADOR, 404, 404, 404",
            "CONTADOR,      404, 404, 404",
            "RECEPCIONISTA, 403, 404, 403",
            "GERENTE,       403, 403, 403",
            "AMA_DE_LLAVES, 403, 403, 403"
    })
    void permisosPorPerfil(String perfil, int emitir, int consultar, int reenviar) throws Exception {
        String ruta = ruta(UUID.randomUUID().toString());
        enviar(post(ruta), perfil, "{\"motivo\":\"x\"}").andExpect(status().is(emitir));
        mvc.perform(get(ruta).with(perfil(perfil))).andExpect(status().is(consultar));
        enviar(post(ruta + "/reenvio"), perfil, "").andExpect(status().is(reenviar));
        mvc.perform(get(ruta)).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
    }

    @Test
    void swaggerDocumentaLosEndpoints() throws Exception {
        String base = "$.paths['" + FACTURAS + "/{id}/nota-credito";
        ResultActions docs = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        for (String codigo : List.of("201", "400", "401", "403", "404", "409", "500")) {
            docs.andExpect(jsonPath(base + "'].post.responses['" + codigo + "']").exists());
        }
        for (String codigo : List.of("200", "400", "401", "403", "404", "500")) {
            docs.andExpect(jsonPath(base + "'].get.responses['" + codigo + "']").exists());
            docs.andExpect(jsonPath(base + "/reenvio'].post.responses['" + codigo + "']").exists());
        }
        docs.andExpect(jsonPath(base + "/reenvio'].post.responses['409']").exists());
    }
}
