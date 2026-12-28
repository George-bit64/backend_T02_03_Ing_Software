package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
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
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.hamcrest.Matchers.contains;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Integración del Módulo 11 contra PostgreSQL 16 real (Testcontainers): los tres reportes. Los datos se
 * insertan con SQL para fijar fechas y horas pasadas, y cada prueba empieza con las tablas vacías.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class Modulo11IntegracionTest {

    private static final String REPORTES = "/api/v1/reportes/";
    private static final String ID_ADMIN = "00000000-0000-0000-0000-000000000001";
    private static final AtomicInteger SECUENCIA = new AtomicInteger();
    /** RNF-02. */
    private static final long LIMITE_MS = 10_000;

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

    @BeforeEach
    void preparar() {
        jdbc.execute("TRUNCATE reserva, habitacion, tipo_habitacion, huesped, cliente, parametro_hotel, gasto, "
                + "cuenta_contable CASCADE");
        jdbc.update("INSERT INTO parametro_hotel (usuario_id, vigente_desde, nombre_hotel, ruc, porcentaje_iva, "
                + "hora_check_in, hora_check_out, horas_sin_penalidad, porcentaje_penalidad, max_consumidor_final) "
                + "VALUES (?::uuid, '2020-01-01Z', 'Hotel', '0190001237001', 15, '14:00', '12:00', 48, 50, 50)",
                ID_ADMIN);
        jdbc.update("INSERT INTO cliente (tipo_identificacion, identificacion, nombres_razon_social, nacionalidad, "
                + "telefono, correo, direccion, consentimiento) VALUES ('PASAPORTE', 'CLI', 'x', 'x', 'x', "
                + "'x@example.com', 'x', true)");
        jdbc.update("INSERT INTO tipo_habitacion (nombre, capacidad_maxima, descripcion) VALUES ('Doble', 2, 'x')");
        jdbc.update("INSERT INTO cuenta_contable (codigo, nombre, tipo, es_movimiento) VALUES "
                + "('1.1', 'Caja', 'ACTIVO', true), ('5.1', 'Lavandería', 'GASTO', true)");
    }

    private void habitaciones(String... numeros) {
        for (String numero : numeros) {
            jdbc.update("INSERT INTO habitacion (tipo_id, numero, piso, estado) SELECT id, ?, 1, 'DISPONIBLE' "
                    + "FROM tipo_habitacion", numero);
        }
    }

    /** Reserva de una habitación, inactiva para poder repetir fechas. Devuelve el id de reserva_habitacion. */
    private String reserva(String estado, String habitacion, String llegada, int noches, String precio,
                           String checkIn, String checkOut) {
        String id = jdbc.queryForObject("INSERT INTO reserva (cliente_id, usuario_id, parametro_id, codigo, "
                + "fecha_llegada, fecha_salida, adultos, ninos, canal, estado, observaciones, check_in, check_out) "
                + "SELECT c.id, ?::uuid, p.id, ?, ?::date, ?::date + ?, 1, 0, 'MOSTRADOR', ?, '', ?::timestamptz, "
                + "?::timestamptz FROM cliente c, parametro_hotel p RETURNING id", UUID.class, ID_ADMIN,
                "R" + SECUENCIA.incrementAndGet(), llegada, llegada, noches, estado, checkIn, checkOut).toString();
        String asignada = jdbc.queryForObject("INSERT INTO reserva_habitacion (reserva_id, habitacion_id, "
                + "fecha_llegada, fecha_salida, activa) SELECT r.id, h.id, r.fecha_llegada, r.fecha_salida, false "
                + "FROM reserva r, habitacion h WHERE r.id = ?::uuid AND h.numero = ? RETURNING id", UUID.class, id,
                habitacion).toString();
        jdbc.update("INSERT INTO noche_reserva SELECT ?::uuid, ?::date + n, ?::numeric FROM generate_series(0, ?) n",
                asignada, llegada, precio, noches - 1);
        return asignada;
    }

    private void alojar(String asignada, String identificacion, boolean titular) {
        jdbc.update("WITH h AS (INSERT INTO huesped (tipo_identificacion, identificacion, nombres, nacionalidad) "
                + "VALUES ('PASAPORTE', ?, 'Nombre Reservado', 'Peruana') RETURNING id) INSERT INTO alojamiento "
                + "SELECT ?::uuid, id, ? FROM h", identificacion, asignada, titular);
    }

    private void gastoConAsiento(String fecha, String valor) {
        new TransactionTemplate(transacciones).executeWithoutResult(e -> {
            UUID gasto = jdbc.queryForObject("INSERT INTO gasto (cuenta_codigo, fecha, proveedor, concepto, valor, "
                    + "numero_comprobante, forma_pago) VALUES ('5.1', ?::date, 'x', 'x', ?::numeric, ?, 'EFECTIVO') "
                    + "RETURNING id", UUID.class, fecha, valor, "F" + SECUENCIA.incrementAndGet());
            UUID asiento = jdbc.queryForObject("INSERT INTO asiento_contable (gasto_id, fecha, detalle) VALUES "
                    + "(?, ?::date, 'Gasto de prueba') RETURNING id", UUID.class, gasto, fecha);
            // El haber se inserta primero, para comprobar que el reporte ordena por orden de línea.
            jdbc.update("INSERT INTO linea_asiento VALUES (?, 2, '1.1', 0, ?::numeric)", asiento, valor);
            jdbc.update("INSERT INTO linea_asiento VALUES (?, 1, '5.1', ?::numeric, 0)", asiento, valor);
        });
    }

    private ResultActions pedir(String perfil, String reporte) throws Exception {
        return mvc.perform(get(REPORTES + reporte).with(jwt().jwt(j -> j.subject(ID_ADMIN))
                .authorities(new SimpleGrantedAuthority("ROLE_" + perfil))));
    }

    private String cuerpo(String perfil, String reporte) throws Exception {
        return pedir(perfil, reporte).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8);
    }

    // ---------- Libro diario ----------

    @Test
    void libroDiarioOrdenadoConTotalesCuadradosYFechasIncluidas() throws Exception {
        gastoConAsiento("2026-03-31", "10.10");
        gastoConAsiento("2026-03-01", "20.20");
        gastoConAsiento("2026-03-01", "0.05");
        gastoConAsiento("2026-02-28", "500");
        gastoConAsiento("2026-04-01", "500");
        pedir("CONTADOR", "libro-diario?desde=2026-03-01&hasta=2026-03-31").andExpect(status().isOk())
                .andExpect(jsonPath("$.data.length()").value(1))
                .andExpect(jsonPath("$.data[0].lineas[*].fecha", contains("2026-03-01", "2026-03-01", "2026-03-01",
                        "2026-03-01", "2026-03-31", "2026-03-31")))
                .andExpect(jsonPath("$.data[0].lineas[*].debe", contains(20.20, 0.0, 0.05, 0.0, 10.10, 0.0)))
                .andExpect(jsonPath("$.data[0].lineas[*].haber", contains(0.0, 20.20, 0.0, 0.05, 0.0, 10.10)))
                .andExpect(jsonPath("$.data[0].lineas[0].cuentaCodigo").value("5.1"))
                .andExpect(jsonPath("$.data[0].lineas[0].cuentaNombre").value("Lavandería"))
                .andExpect(jsonPath("$.data[0].lineas[0].detalle").value("Gasto de prueba"))
                .andExpect(jsonPath("$.data[0].totalDebe").value(30.35))
                .andExpect(jsonPath("$.data[0].totalHaber").value(30.35));
        List<Integer> numeros = JsonPath.read(cuerpo("GERENTE",
                "libro-diario?desde=2026-03-01&hasta=2026-03-01"), "$.data[0].lineas[*].numeroAsiento");
        assertEquals(numeros.stream().sorted().toList(), numeros);
        assertEquals(2, numeros.stream().distinct().count());
    }

    // ---------- Huéspedes ----------

    /** El hotel está en UTC-5: marzo va del 01/03 a las 05:00 al 01/04 a las 05:00, en UTC. */
    @Test
    void huespedesSegunLaFechaDeEntradaEnElHotel(CapturedOutput salida) throws Exception {
        habitaciones("101", "102");
        alojar(reserva("FINALIZADA", "101", "2026-02-28", 1, "50", "2026-03-01T04:59:59Z", "2026-03-01T15:00:00Z"),
                "ANTES", true);
        String primera = reserva("FINALIZADA", "101", "2026-02-28", 2, "50", "2026-03-01T05:00:00Z",
                "2026-03-03T02:00:00Z");
        alojar(primera, "ACOMPANANTE", false);
        alojar(primera, "TITULAR", true);
        alojar(reserva("EN_CURSO", "102", "2026-03-31", 3, "50", "2026-04-01T04:59:59Z", null), "ULTIMO", true);
        alojar(reserva("EN_CURSO", "101", "2026-04-01", 1, "50", "2026-04-01T05:00:00Z", null), "DESPUES", true);
        reserva("CONFIRMADA", "102", "2026-03-10", 1, "50", null, null);

        pedir("GERENTE", "huespedes?desde=2026-03-01&hasta=2026-03-31").andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].total").value(3))
                .andExpect(jsonPath("$.data[0].huespedes[*].identificacion",
                        contains("TITULAR", "ACOMPANANTE", "ULTIMO")))
                .andExpect(jsonPath("$.data[0].huespedes[*].habitacion", contains("101", "101", "102")))
                .andExpect(jsonPath("$.data[0].huespedes[*].entrada", contains("2026-03-01T00:00:00-05:00",
                        "2026-03-01T00:00:00-05:00", "2026-03-31T23:59:59-05:00")))
                .andExpect(jsonPath("$.data[0].huespedes[*].salida", contains("2026-03-02T21:00:00-05:00",
                        "2026-03-02T21:00:00-05:00", null)))
                .andExpect(jsonPath("$.data[0].huespedes[2].salidaPrevista").value("2026-04-03"))
                .andExpect(jsonPath("$.data[0].huespedes[0].tipoIdentificacion").value("PASAPORTE"))
                .andExpect(jsonPath("$.data[0].huespedes[0].nombres").value("Nombre Reservado"))
                .andExpect(jsonPath("$.data[0].huespedes[0].nacionalidad").value("Peruana"));
        assertFalse(salida.getAll().contains("Reservado"));
        assertFalse(salida.getAll().contains("ACOMPANANTE"));
    }

    // ---------- Ocupación ----------

    /**
     * Tres habitaciones, una de ellas en mantenimiento, del 30/03 al 02/04. Noches que cuentan: 30/03
     * (100.00), 31/03 (100.00 y 50.55) y 01/04 (50.55). Resultados calculados a mano.
     */
    @Test
    void ocupacionCalculadaAMano() throws Exception {
        habitaciones("101", "102", "103");
        jdbc.update("UPDATE habitacion SET estado = 'MANTENIMIENTO' WHERE numero = '103'");
        reserva("FINALIZADA", "101", "2026-03-30", 2, "100", "2026-03-30T20:00:00Z", "2026-04-01T15:00:00Z");
        reserva("EN_CURSO", "102", "2026-03-31", 2, "50.55", "2026-03-31T20:00:00Z", null);
        // Fuera del rango por ambos lados.
        reserva("FINALIZADA", "103", "2026-03-28", 2, "900", "2026-03-28T20:00:00Z", "2026-03-30T15:00:00Z");
        reserva("EN_CURSO", "101", "2026-04-03", 1, "900", "2026-04-03T20:00:00Z", null);
        for (String estado : List.of("PENDIENTE", "CONFIRMADA", "CANCELADA", "NO_SHOW")) {
            reserva(estado, "103", "2026-03-30", 4, "900", null, null);
        }
        String rango = "ocupacion?desde=2026-03-30&hasta=2026-04-02&agrupacion=";
        String diaria = cuerpo("GERENTE", rango + "DIARIA");
        assertEquals(List.of("2026-03-30 1/3 33.33 100.0 100.0 33.33", "2026-03-31 2/3 66.67 150.55 75.28 50.18",
                "2026-04-01 1/3 33.33 50.55 50.55 16.85", "2026-04-02 0/3 0.0 0.0 0.0 0.0"), filas(diaria));
        assertEquals("null 4/12 33.33 301.1 75.28 25.09", fila(JsonPath.read(diaria, "$.data[0].total")));

        String mensual = cuerpo("ADMINISTRADOR", rango + "MENSUAL");
        assertEquals(List.of("2026-03 3/6 50.0 250.55 83.52 41.76", "2026-04 1/6 16.67 50.55 50.55 8.43"),
                filas(mensual));
        assertEquals("null 4/12 33.33 301.1 75.28 25.09", fila(JsonPath.read(mensual, "$.data[0].total")));
    }

    /** Una habitación reservada del 01/03 al 04/03 (tres noches a 100.00), con distintas salidas. */
    @ParameterizedTest
    @CsvSource({
            "2026-03-04T15:00:00Z, 1 1 1, 3/4 75.0 300.0 100.0 75.0",
            "2026-03-06T15:00:00Z, 1 1 1, 3/4 75.0 300.0 100.0 75.0",
            "2026-03-02T15:00:00Z, 1 0 0, 1/4 25.0 100.0 100.0 25.0",
            // 02/03 a las 23:59:59 y 03/03 a las 00:00 en el hotel, ambas del 03/03 en UTC.
            "2026-03-03T04:59:59Z, 1 0 0, 1/4 25.0 100.0 100.0 25.0",
            "2026-03-03T05:00:00Z, 1 1 0, 2/4 50.0 200.0 100.0 50.0",
            "2026-03-01T22:00:00Z, 0 0 0, 0/4 0.0 0.0 0.0 0.0"
    })
    void soloCuentanLasNochesAnterioresAlCheckOut(String checkOut, String ocupadas, String total) throws Exception {
        habitaciones("101");
        reserva("FINALIZADA", "101", "2026-03-01", 3, "100", "2026-03-01T20:00:00Z", checkOut);
        String json = cuerpo("GERENTE", "ocupacion?desde=2026-03-01&hasta=2026-03-04&agrupacion=DIARIA");
        assertEquals(List.of((ocupadas + " 0").split(" ")), JsonPath.<List<Integer>>read(json,
                "$.data[0].periodos[*].ocupadas").stream().map(String::valueOf).toList());
        assertEquals("null " + total, fila(JsonPath.read(json, "$.data[0].total")));
        assertEquals(3, jdbc.queryForObject("SELECT count(*) FROM noche_reserva", Integer.class));
    }

    /** Sale el 02/03, dos días antes; otro la ocupa el mismo 02/03 y uno más entra y sale el 04/03. */
    @Test
    void laHabitacionRevendidaNoSuperaElCienPorCiento() throws Exception {
        habitaciones("101");
        reserva("FINALIZADA", "101", "2026-03-01", 3, "100", "2026-03-01T20:00:00Z", "2026-03-02T15:00:00Z");
        reserva("FINALIZADA", "101", "2026-03-02", 2, "80", "2026-03-02T20:00:00Z", "2026-03-04T15:00:00Z");
        reserva("FINALIZADA", "101", "2026-03-04", 1, "70", "2026-03-04T17:00:00Z", "2026-03-04T20:00:00Z");
        reserva("EN_CURSO", "101", "2026-03-04", 1, "60", "2026-03-04T22:00:00Z", null);
        String json = cuerpo("GERENTE", "ocupacion?desde=2026-03-01&hasta=2026-03-04&agrupacion=DIARIA");
        assertEquals(List.of("2026-03-01 1/1 100.0 100.0 100.0 100.0", "2026-03-02 1/1 100.0 80.0 80.0 80.0",
                "2026-03-03 1/1 100.0 80.0 80.0 80.0", "2026-03-04 1/1 100.0 60.0 60.0 60.0"), filas(json));
        assertEquals("null 4/4 100.0 320.0 80.0 80.0", fila(JsonPath.read(json, "$.data[0].total")));
    }

    private static List<String> filas(String json) {
        List<Map<String, Object>> periodos = JsonPath.read(json, "$.data[0].periodos");
        return periodos.stream().map(Modulo11IntegracionTest::fila).toList();
    }

    private static String fila(Map<String, Object> p) {
        return p.get("periodo") + " " + p.get("ocupadas") + "/" + p.get("disponibles") + " "
                + p.get("porcentajeOcupacion") + " " + p.get("ingresoNoches") + " " + p.get("tarifaPromedio") + " "
                + p.get("ingresoPorHabitacionDisponible");
    }

    // ---------- Rangos ----------

    @Test
    void unRangoSinDatosDevuelveTotalesEnCero() throws Exception {
        String rango = "?desde=2026-01-01&hasta=2026-01-02";
        pedir("CONTADOR", "libro-diario" + rango).andExpect(status().isOk())
                .andExpect(jsonPath("$.data[0].lineas.length()").value(0))
                .andExpect(jsonPath("$.data[0].totalDebe").value(0.00))
                .andExpect(jsonPath("$.data[0].totalHaber").value(0.00));
        pedir("GERENTE", "huespedes" + rango).andExpect(jsonPath("$.data[0].total").value(0));
        String ocupacion = cuerpo("GERENTE", "ocupacion" + rango + "&agrupacion=DIARIA");
        assertEquals(List.of("2026-01-01 0/0 0.0 0.0 0.0 0.0", "2026-01-02 0/0 0.0 0.0 0.0 0.0"), filas(ocupacion));
    }

    @ParameterizedTest
    @CsvSource({
            "desde=2026-01-02&hasta=2026-01-01, 422, hasta",
            "desde=2024-01-01&hasta=2025-01-01, 422, hasta",
            "desde=2024-01-01&hasta=2024-12-31, 200,",
            "desde=2026-01-01,                  400, hasta",
            "hasta=2026-01-01,                  400, desde",
            "desde=01/01/2026&hasta=2026-01-01, 400, desde"
    })
    void rangosInvalidos(String rango, int estado, String campo) throws Exception {
        for (String reporte : List.of("libro-diario?", "huespedes?", "ocupacion?agrupacion=MENSUAL&")) {
            ResultActions r = pedir("ADMINISTRADOR", reporte + rango).andExpect(status().is(estado));
            if (campo != null) {
                r.andExpect(jsonPath("$.errors[0].campo").value(campo));
            }
        }
    }

    @Test
    void laOcupacionExigeAgrupacionYNoAdmiteFechasFuturas() throws Exception {
        LocalDate manana = LocalDate.now(ZoneId.of("America/Guayaquil")).plusDays(1);
        String rango = "ocupacion?desde=" + manana.minusDays(1) + "&hasta=";
        pedir("GERENTE", rango + manana.minusDays(1) + "&agrupacion=DIARIA").andExpect(status().isOk());
        pedir("GERENTE", rango + manana + "&agrupacion=DIARIA").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("hasta"));
        for (String agrupacion : List.of("", "&agrupacion=SEMANAL")) {
            pedir("GERENTE", rango + manana.minusDays(1) + agrupacion).andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.errors[0].campo").value("agrupacion"));
        }
    }

    // ---------- Rendimiento (RNF-02) ----------

    /**
     * Año 2024 completo con 80 habitaciones siempre ocupadas: 14 640 reservas de dos noches, 29 280
     * huéspedes y 14 640 asientos.
     */
    @Test
    void reportesSobreDoceMesesDeDatosEnMenosDeDiezSegundos() throws Exception {
        generarAnio();
        assertEquals("29280 29280 29280", jdbc.queryForObject("SELECT concat_ws(' ', (SELECT count(*) FROM "
                + "noche_reserva), (SELECT count(*) FROM alojamiento), (SELECT count(*) FROM linea_asiento))",
                String.class));
        StringBuilder tiempos = new StringBuilder("Tiempos de los reportes:");
        for (String rango : List.of("desde=2024-05-01&hasta=2024-05-31", "desde=2024-01-01&hasta=2024-12-31")) {
            String libro = medir(tiempos, "libro-diario?" + rango);
            double debe = JsonPath.<Number>read(libro, "$.data[0].totalDebe").doubleValue();
            assertEquals(debe, JsonPath.<Number>read(libro, "$.data[0].totalHaber").doubleValue());
            assertTrue(debe > 0);
            medir(tiempos, "huespedes?" + rango);
            medir(tiempos, "ocupacion?agrupacion=DIARIA&" + rango);
            String mensual = medir(tiempos, "ocupacion?agrupacion=MENSUAL&" + rango);
            assertEquals(100.0, JsonPath.<Number>read(mensual, "$.data[0].total.porcentajeOcupacion").doubleValue());
        }
        // RNF-02 limita los reportes mensuales. El año completo (29 280 filas) solo se mide.
        for (String formato : List.of("PDF", "XLSX")) {
            for (String reporte : List.of("libro-diario", "huespedes")) {
                String exportacion = reporte + "/exportacion?formato=" + formato + "&desde=2024-";
                medir(tiempos, exportacion + "05-01&hasta=2024-05-31");
                medir(tiempos, exportacion + "01-01&hasta=2024-12-31", Long.MAX_VALUE);
            }
        }
        System.out.println(tiempos);
    }

    private String medir(StringBuilder tiempos, String reporte) throws Exception {
        return medir(tiempos, reporte, LIMITE_MS);
    }

    private String medir(StringBuilder tiempos, String reporte, long limite) throws Exception {
        long inicio = System.nanoTime();
        String respuesta = cuerpo("GERENTE", reporte);
        long ms = (System.nanoTime() - inicio) / 1_000_000;
        tiempos.append(String.format("%n  %5d ms  %s", ms, reporte));
        assertTrue(ms < limite, reporte + ": " + ms + " ms");
        return respuesta;
    }

    private void generarAnio() {
        jdbc.update("INSERT INTO habitacion (tipo_id, numero, piso, estado) SELECT t.id, 'H' || n, 1, 'DISPONIBLE' "
                + "FROM tipo_habitacion t, generate_series(1, 80) n");
        jdbc.update("INSERT INTO reserva (cliente_id, usuario_id, parametro_id, codigo, fecha_llegada, fecha_salida, "
                + "adultos, ninos, canal, estado, observaciones, check_in, check_out) SELECT c.id, ?::uuid, p.id, "
                + "'H' || h || '-' || d, f, f + 2, 2, 0, 'MOSTRADOR', 'FINALIZADA', '', f + time '15:00', "
                + "f + 2 + time '11:00' FROM cliente c, parametro_hotel p, generate_series(1, 80) h, "
                + "generate_series(0, 182) d, LATERAL (SELECT date '2024-01-01' + d * 2 AS f) x", ID_ADMIN);
        jdbc.update("INSERT INTO reserva_habitacion (reserva_id, habitacion_id, fecha_llegada, fecha_salida, activa) "
                + "SELECT r.id, h.id, r.fecha_llegada, r.fecha_salida, false FROM reserva r JOIN habitacion h "
                + "ON h.numero = split_part(r.codigo, '-', 1)");
        jdbc.update("INSERT INTO noche_reserva SELECT id, fecha_llegada + n, 80 FROM reserva_habitacion, "
                + "generate_series(0, 1) n");
        jdbc.update("INSERT INTO huesped (tipo_identificacion, identificacion, nombres, nacionalidad) SELECT "
                + "'PASAPORTE', r.codigo || '-' || n, 'x', 'x' FROM reserva r, generate_series(1, 2) n");
        jdbc.update("INSERT INTO alojamiento SELECT rh.id, hu.id, n = 1 FROM reserva r JOIN reserva_habitacion rh "
                + "ON rh.reserva_id = r.id CROSS JOIN generate_series(1, 2) n JOIN huesped hu "
                + "ON hu.identificacion = r.codigo || '-' || n");
        jdbc.update("INSERT INTO gasto (cuenta_codigo, fecha, proveedor, concepto, valor, numero_comprobante, "
                + "forma_pago) SELECT '5.1', fecha_llegada, 'x', 'x', 184, codigo, 'EFECTIVO' FROM reserva");
        new TransactionTemplate(transacciones).executeWithoutResult(e -> {
            jdbc.update("INSERT INTO asiento_contable (gasto_id, fecha, detalle) SELECT id, fecha, "
                    + "numero_comprobante FROM gasto");
            jdbc.update("INSERT INTO linea_asiento SELECT a.id, n, CASE n WHEN 1 THEN '5.1' ELSE '1.1' END, "
                    + "CASE n WHEN 1 THEN 184 ELSE 0 END, CASE n WHEN 1 THEN 0 ELSE 184 END "
                    + "FROM asiento_contable a, generate_series(1, 2) n");
        });
        jdbc.execute("ANALYZE");
    }

    // ---------- Permisos y documentación ----------

    @ParameterizedTest
    @CsvSource({
            "ADMINISTRADOR, 200, 200, 200",
            "GERENTE,       200, 200, 200",
            "CONTADOR,      200, 403, 403",
            "RECEPCIONISTA, 403, 403, 403",
            "AMA_DE_LLAVES, 403, 403, 403"
    })
    void permisosPorPerfil(String perfil, int libroDiario, int huespedes, int ocupacion) throws Exception {
        String rango = "?desde=2026-01-01&hasta=2026-01-31";
        verificar(perfil, "libro-diario" + rango, libroDiario);
        verificar(perfil, "huespedes" + rango, huespedes);
        verificar(perfil, "ocupacion" + rango + "&agrupacion=MENSUAL", ocupacion);
        mvc.perform(get(REPORTES + "libro-diario" + rango)).andExpect(status().isUnauthorized());
    }

    private void verificar(String perfil, String reporte, int estado) throws Exception {
        ResultActions r = pedir(perfil, reporte).andExpect(status().is(estado));
        if (estado == 403) {
            r.andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
        }
    }

    @Test
    void swaggerDocumentaLosReportes() throws Exception {
        ResultActions docs = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        for (String reporte : List.of("libro-diario", "huespedes", "ocupacion")) {
            docs.andExpect(jsonPath("$.paths['" + REPORTES + reporte + "'].get.responses['422']").exists());
        }
    }
}
