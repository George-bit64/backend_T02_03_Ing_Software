package ec.edu.ups.sgrh.integracion;

import com.jayway.jsonpath.JsonPath;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.DateUtil;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.util.TempFile;
import org.apache.poi.util.TempFileCreationStrategy;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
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
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;

import java.io.ByteArrayInputStream;
import java.io.File;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Exportación de los reportes (RF-29) contra PostgreSQL 16 real (Testcontainers): abre cada archivo y lo
 * compara con lo que devuelve la consulta normal.
 */
@SpringBootTest
@AutoConfigureMockMvc
@Testcontainers
@ExtendWith(OutputCaptureExtension.class)
class ExportacionReporteIntegracionTest {

    private static final String REPORTES = "/api/v1/reportes/";
    private static final String ID_ADMIN = "00000000-0000-0000-0000-000000000001";
    private static final AtomicInteger SECUENCIA = new AtomicInteger();
    private static final String XLSX = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final String MARZO = "desde=2026-03-01&hasta=2026-03-31";
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");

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
                + "VALUES (?::uuid, '2020-01-01Z', 'Hotel Ñandú', '0190001237001', 15, '14:00', '12:00', 48, 50, 50)",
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

    private void alojar(String asignada, String identificacion, String nombres, boolean titular) {
        jdbc.update("WITH h AS (INSERT INTO huesped (tipo_identificacion, identificacion, nombres, nacionalidad) "
                + "VALUES (?, ?, ?, 'Española') RETURNING id) INSERT INTO alojamiento "
                + "SELECT ?::uuid, id, ? FROM h", identificacion.length() == 10 ? "CEDULA" : "PASAPORTE",
                identificacion, nombres, asignada, titular);
    }

    private void gastoConAsiento(String fecha, String valor, String detalle) {
        new TransactionTemplate(transacciones).executeWithoutResult(e -> {
            UUID gasto = jdbc.queryForObject("INSERT INTO gasto (cuenta_codigo, fecha, proveedor, concepto, valor, "
                    + "numero_comprobante, forma_pago) VALUES ('5.1', ?::date, 'x', 'x', ?::numeric, ?, 'EFECTIVO') "
                    + "RETURNING id", UUID.class, fecha, valor, "F" + SECUENCIA.incrementAndGet());
            UUID asiento = jdbc.queryForObject("INSERT INTO asiento_contable (gasto_id, fecha, detalle) VALUES "
                    + "(?, ?::date, ?) RETURNING id", UUID.class, gasto, fecha, detalle);
            // El haber se inserta primero, para comprobar que el reporte ordena por orden de línea.
            jdbc.update("INSERT INTO linea_asiento VALUES (?, 2, '1.1', 0, ?::numeric)", asiento, valor);
            jdbc.update("INSERT INTO linea_asiento VALUES (?, 1, '5.1', ?::numeric, 0)", asiento, valor);
        });
    }

    private ResultActions pedir(String perfil, String reporte) throws Exception {
        return mvc.perform(autenticado(get(REPORTES + reporte), perfil));
    }

    private static MockHttpServletRequestBuilder autenticado(MockHttpServletRequestBuilder peticion, String perfil) {
        return peticion.with(jwt().jwt(j -> j.subject(ID_ADMIN))
                .authorities(new SimpleGrantedAuthority("ROLE_" + perfil)));
    }

    private MockHttpServletResponse exportar(String perfil, String reporte) throws Exception {
        return pedir(perfil, reporte).andExpect(status().isOk()).andReturn().getResponse();
    }

    /** El único elemento de data que devuelve la consulta normal. */
    private Map<String, Object> consulta(String reporte) throws Exception {
        return JsonPath.read(pedir("GERENTE", reporte).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(StandardCharsets.UTF_8), "$.data[0]");
    }

    // ---------- Lectura de los archivos ----------

    /** Valores de cada fila según el tipo real de la celda. Una fórmula hace fallar la prueba. */
    private static List<List<Object>> filasXlsx(byte[] archivo) throws IOException {
        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(archivo))) {
            assertEquals(1, libro.getNumberOfSheets());
            List<List<Object>> filas = new ArrayList<>();
            for (int i = 0; i <= libro.getSheetAt(0).getLastRowNum(); i++) {
                List<Object> valores = new ArrayList<>();
                if (libro.getSheetAt(0).getRow(i) != null) {
                    Row fila = libro.getSheetAt(0).getRow(i);
                    for (int j = 0; j < fila.getLastCellNum(); j++) {
                        valores.add(fila.getCell(j) == null ? null : valor(fila.getCell(j)));
                    }
                }
                filas.add(valores);
            }
            return filas;
        }
    }

    private static Object valor(Cell celda) {
        return switch (celda.getCellType()) {
            case STRING -> celda.getStringCellValue();
            case NUMERIC -> DateUtil.isCellDateFormatted(celda) ? celda.getLocalDateTimeCellValue()
                    : numero(celda.getNumericCellValue());
            default -> throw new AssertionError("Celda inesperada: " + celda.getCellType());
        };
    }

    private static BigDecimal numero(Object valor) {
        return new BigDecimal(valor.toString()).setScale(2);
    }

    /** Texto de todas las páginas, sin espacios: el extractor no los pone entre celdas contiguas. */
    private static String textoPdf(byte[] archivo) throws IOException {
        PdfReader lector = new PdfReader(archivo);
        try {
            StringBuilder texto = new StringBuilder();
            for (int i = 1; i <= lector.getNumberOfPages(); i++) {
                texto.append(new PdfTextExtractor(lector).getTextFromPage(i)).append(' ');
            }
            return texto.toString().replaceAll("\\s+", "");
        } finally {
            lector.close();
        }
    }

    /** Las filas aparecen completas y en ese orden. */
    private static void assertEnOrden(String texto, List<String> filas) {
        int desde = 0;
        for (String fila : filas) {
            String buscada = fila.replace(" ", "");
            int posicion = texto.indexOf(buscada, desde);
            assertTrue(posicion >= 0, () -> "Falta '" + fila + "'");
            desde = posicion + buscada.length();
        }
    }

    private static LocalDateTime fecha(Object iso) {
        return LocalDate.parse(iso.toString()).atStartOfDay();
    }

    private static LocalDateTime fechaHora(Object iso) {
        return iso == null ? null : OffsetDateTime.parse(iso.toString()).toLocalDateTime();
    }

    private static String dosDecimales(Object valor) {
        return numero(valor).toPlainString();
    }

    @SuppressWarnings("unchecked")
    private static List<Map<String, Object>> lista(Map<String, Object> dato, String campo) {
        return (List<Map<String, Object>>) dato.get(campo);
    }

    private static void assertCabecera(List<List<Object>> filas, String titulo, String desde, String hasta,
                                       String... columnas) {
        assertEquals(List.of(titulo), filas.get(0));
        assertEquals(List.of("Hotel Ñandú"), filas.get(1));
        assertEquals(List.of("Desde", fecha(desde), "Hasta", fecha(hasta)), filas.get(2));
        assertEquals(List.of(columnas), filas.get(4));
    }

    // ---------- Contenido igual al de la consulta ----------

    @Test
    void libroDiarioIgualALaConsulta() throws Exception {
        gastoConAsiento("2026-03-31", "1234567.89", "Reparación del baño");
        gastoConAsiento("2026-03-01", "0.10", "=1+1");
        gastoConAsiento("2026-03-01", "0.20", "@SUMA(A1)");
        gastoConAsiento("2026-04-01", "500", "Fuera del rango");
        Map<String, Object> dato = consulta("libro-diario?" + MARZO);
        List<Map<String, Object>> lineas = lista(dato, "lineas");
        assertEquals(6, lineas.size());

        MockHttpServletResponse xlsx = exportar("CONTADOR", "libro-diario/exportacion?formato=XLSX&" + MARZO);
        assertEquals(XLSX, xlsx.getContentType());
        assertEquals("attachment; filename=\"libro-diario_2026-03-01_2026-03-31.xlsx\"",
                xlsx.getHeader("Content-Disposition"));
        List<List<Object>> filas = filasXlsx(xlsx.getContentAsByteArray());
        assertCabecera(filas, "Libro diario", "2026-03-01", "2026-03-31", "Fecha", "N.º de asiento", "Cuenta",
                "Nombre de la cuenta", "Detalle", "Debe (USD)", "Haber (USD)");
        List<List<Object>> esperadas = new ArrayList<>();
        for (Map<String, Object> l : lineas) {
            esperadas.add(Arrays.asList(fecha(l.get("fecha")), numero(l.get("numeroAsiento")), l.get("cuentaCodigo"),
                    l.get("cuentaNombre"), l.get("detalle"), numero(l.get("debe")), numero(l.get("haber"))));
        }
        esperadas.add(Arrays.asList("Total", null, null, null, null, numero(dato.get("totalDebe")),
                numero(dato.get("totalHaber"))));
        assertEquals(esperadas, filas.subList(5, filas.size()));
        assertEquals("=1+1", filas.get(5).get(4), "texto, no fórmula");

        MockHttpServletResponse pdf = exportar("CONTADOR", "libro-diario/exportacion?formato=PDF&" + MARZO);
        assertEquals("application/pdf", pdf.getContentType());
        assertEquals("attachment; filename=\"libro-diario_2026-03-01_2026-03-31.pdf\"",
                pdf.getHeader("Content-Disposition"));
        List<String> textos = new ArrayList<>(List.of("Libro diario Hotel Ñandú Desde 01/03/2026 hasta 31/03/2026"));
        for (Map<String, Object> l : lineas) {
            textos.add(String.join(" ", FECHA.format(fecha(l.get("fecha"))), l.get("numeroAsiento").toString(),
                    l.get("cuentaCodigo").toString(), l.get("cuentaNombre").toString(), l.get("detalle").toString(),
                    dosDecimales(l.get("debe")), dosDecimales(l.get("haber"))));
        }
        textos.add("Total " + dosDecimales(dato.get("totalDebe")) + " " + dosDecimales(dato.get("totalHaber")));
        String texto = textoPdf(pdf.getContentAsByteArray());
        assertEnOrden(texto, textos);
        assertTrue(texto.contains("1234568.19") && texto.contains("Lavandería") && texto.contains("Haber(USD)"));
    }

    @Test
    void huespedesIgualesALaConsultaYSinDatosEnLosLogs(CapturedOutput salida) throws Exception {
        habitaciones("101", "102");
        String primera = reserva("FINALIZADA", "101", "2026-03-01", 2, "50", "2026-03-01T05:00:00Z",
                "2026-03-03T02:00:00Z");
        alojar(primera, "0102030400", "Íñigo Muñoz Güell", true);
        alojar(primera, "XK-77", "=HYPERLINK(1)", false);
        alojar(reserva("EN_CURSO", "102", "2026-03-31", 3, "50", "2026-04-01T04:59:59Z", null), "PL9",
                "Łukasz Дима 山", true);
        Map<String, Object> dato = consulta("huespedes?" + MARZO);
        List<Map<String, Object>> huespedes = lista(dato, "huespedes");
        assertEquals(3, huespedes.size());

        List<List<Object>> filas = filasXlsx(exportar("GERENTE", "huespedes/exportacion?formato=XLSX&" + MARZO)
                .getContentAsByteArray());
        assertCabecera(filas, "Registro de huéspedes", "2026-03-01", "2026-03-31", "Tipo de identificación",
                "Identificación", "Nombres", "Nacionalidad", "Habitación", "Entrada", "Salida", "Salida prevista");
        List<List<Object>> esperadas = new ArrayList<>();
        List<String> textos = new ArrayList<>();
        for (Map<String, Object> h : huespedes) {
            String tipo = "CEDULA".equals(h.get("tipoIdentificacion")) ? "Cédula" : "Pasaporte";
            esperadas.add(Arrays.asList(tipo, h.get("identificacion"), h.get("nombres"), h.get("nacionalidad"),
                    h.get("habitacion"), fechaHora(h.get("entrada")), fechaHora(h.get("salida")),
                    fecha(h.get("salidaPrevista"))));
            textos.add(String.join(" ", tipo, h.get("identificacion").toString(),
                    h.get("nombres").toString().replace('山', '?'), h.get("nacionalidad").toString(),
                    h.get("habitacion").toString(), FECHA_HORA.format(fechaHora(h.get("entrada"))))
                    + (h.get("salida") == null ? "" : " " + FECHA_HORA.format(fechaHora(h.get("salida"))))
                    + " " + FECHA.format(fecha(h.get("salidaPrevista"))));
        }
        esperadas.add(List.of("Total", numero(dato.get("total"))));
        textos.add("Total 3");
        assertEquals(esperadas, filas.subList(5, filas.size()));
        assertEnOrden(textoPdf(exportar("GERENTE", "huespedes/exportacion?formato=PDF&" + MARZO)
                .getContentAsByteArray()), textos);
        for (String privado : List.of("Muñoz", "0102030400", "HYPERLINK", "XK-77")) {
            assertFalse(salida.getAll().contains(privado), privado);
        }
    }

    @ParameterizedTest
    @CsvSource({"DIARIA, diaria, Fecha", "MENSUAL, mensual, Mes"})
    void ocupacionIgualALaConsulta(String agrupacion, String titulo, String columna) throws Exception {
        habitaciones("101", "102", "103");
        reserva("FINALIZADA", "101", "2026-03-30", 2, "100", "2026-03-30T20:00:00Z", "2026-04-01T15:00:00Z");
        reserva("EN_CURSO", "102", "2026-03-31", 2, "50.55", "2026-03-31T20:00:00Z", null);
        String parametros = "?desde=2026-03-30&hasta=2026-04-02&agrupacion=" + agrupacion;
        Map<String, Object> dato = consulta("ocupacion" + parametros);
        List<Map<String, Object>> periodos = lista(dato, "periodos");

        List<List<Object>> filas = filasXlsx(exportar("GERENTE", "ocupacion/exportacion" + parametros
                + "&formato=XLSX").getContentAsByteArray());
        assertCabecera(filas, "Registro de ocupación " + titulo, "2026-03-30", "2026-04-02", columna,
                "Noches ocupadas", "Noches disponibles", "Ocupación (%)", "Ingreso de las noches sin IVA (USD)",
                "Tarifa promedio (USD)", "Ingreso por habitación disponible (USD)");
        List<List<Object>> esperadas = new ArrayList<>();
        List<String> textos = new ArrayList<>();
        for (Map<String, Object> p : periodos) {
            String periodo = p.get("periodo").toString();
            LocalDateTime dia = fecha(periodo.length() == 7 ? periodo + "-01" : periodo);
            esperadas.add(filaOcupacion(dia, p));
            textos.add(textoOcupacion(periodo.length() == 7 ? FECHA.format(dia).substring(3) : FECHA.format(dia), p));
        }
        @SuppressWarnings("unchecked")
        Map<String, Object> total = (Map<String, Object>) dato.get("total");
        esperadas.add(filaOcupacion("Total", total));
        textos.add(textoOcupacion("Total", total));
        assertEquals(esperadas, filas.subList(5, filas.size()));
        assertEnOrden(textoPdf(exportar("GERENTE", "ocupacion/exportacion" + parametros + "&formato=PDF")
                .getContentAsByteArray()), textos);
        assertTrue(textos.getLast().endsWith("4 12 33.33 301.10 75.28 25.09"), textos.getLast());
    }

    private static List<Object> filaOcupacion(Object periodo, Map<String, Object> p) {
        return List.of(periodo, numero(p.get("ocupadas")), numero(p.get("disponibles")),
                numero(p.get("porcentajeOcupacion")), numero(p.get("ingresoNoches")), numero(p.get("tarifaPromedio")),
                numero(p.get("ingresoPorHabitacionDisponible")));
    }

    private static String textoOcupacion(String periodo, Map<String, Object> p) {
        return String.join(" ", periodo, p.get("ocupadas").toString(), p.get("disponibles").toString(),
                dosDecimales(p.get("porcentajeOcupacion")), dosDecimales(p.get("ingresoNoches")),
                dosDecimales(p.get("tarifaPromedio")), dosDecimales(p.get("ingresoPorHabitacionDisponible")));
    }

    /** RNF-12, y tipos de celda: lo que Excel muestra y lo que guarda. */
    @Test
    void lasCeldasTienenFormatoDeFechaYDeDosDecimales() throws Exception {
        gastoConAsiento("2026-03-05", "7", "x");
        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(exportar("GERENTE",
                "libro-diario/exportacion?formato=XLSX&" + MARZO).getContentAsByteArray()))) {
            Row fila = libro.getSheetAt(0).getRow(5);
            DataFormatter excel = new DataFormatter(Locale.US);
            assertEquals("05/03/2026", excel.formatCellValue(fila.getCell(0)));
            assertEquals("7.00", excel.formatCellValue(fila.getCell(5)));
            assertEquals(CellType.NUMERIC, fila.getCell(5).getCellType());
            assertEquals(CellType.STRING, fila.getCell(2).getCellType());
        }
    }

    // ---------- Reportes vacíos y varias páginas ----------

    @Test
    void unReporteSinFilasTieneEncabezadosYTotalesEnCero() throws Exception {
        String rango = "?desde=2026-01-01&hasta=2026-01-02";
        for (String[] caso : new String[][]{
                {"libro-diario/exportacion" + rango, "Haber (USD)", "Total 0.00 0.00", "6"},
                {"huespedes/exportacion" + rango, "Nacionalidad", "Total 0", "6"},
                {"ocupacion/exportacion" + rango + "&agrupacion=MENSUAL", "Noches ocupadas",
                        "Total 0 0 0.00 0.00 0.00 0.00", "7"}}) {
            List<List<Object>> filas = filasXlsx(exportar("GERENTE", caso[0] + "&formato=XLSX")
                    .getContentAsByteArray());
            assertEquals(Integer.parseInt(caso[3]), filas.size());
            assertTrue(filas.get(4).contains(caso[1]));
            assertEquals("Total", filas.getLast().getFirst());
            assertTrue(filas.getLast().stream().skip(1).allMatch(v -> v == null || numero(0).equals(v)));
            String pdf = textoPdf(exportar("GERENTE", caso[0] + "&formato=PDF").getContentAsByteArray());
            assertEnOrden(pdf, List.of(caso[1], caso[2]));
        }
    }

    /** 450 asientos: más de dos bloques de escritura, en varias páginas y con los encabezados repetidos. */
    @Test
    void unPdfDeVariasPaginasNoPierdeFilas() throws Exception {
        for (int i = 0; i < 450; i++) {
            gastoConAsiento("2026-03-10", "1.01", "Detalle-" + i + ".");
        }
        byte[] pdf = exportar("GERENTE", "libro-diario/exportacion?formato=PDF&" + MARZO).getContentAsByteArray();
        String texto = textoPdf(pdf);
        List<String> detalles = lista(consulta("libro-diario?" + MARZO), "lineas").stream()
                .map(l -> l.get("detalle").toString()).toList();
        assertEquals(900, detalles.size());
        assertEnOrden(texto, detalles);
        assertEquals(900, texto.split("Detalle-", -1).length - 1);
        assertTrue(texto.endsWith("Total454.50454.50"), texto.substring(texto.length() - 60));
        PdfReader lector = new PdfReader(pdf);
        assertTrue(lector.getNumberOfPages() > 10);
        assertEquals(lector.getNumberOfPages(), texto.split("Debe\\(USD\\)", -1).length - 1);
        lector.close();
    }

    /** POI puede usar archivos temporales: si los pidiera, los datos pasarían por el disco. */
    @Test
    void noSeCreanArchivosTemporales() throws Exception {
        gastoConAsiento("2026-03-05", "7", "x");
        TempFile.withStrategy(new TempFileCreationStrategy() {
            @Override
            public File createTempFile(String prefijo, String sufijo) {
                throw new AssertionError("archivo temporal");
            }

            @Override
            public File createTempDirectory(String prefijo) {
                throw new AssertionError("carpeta temporal");
            }
        }, () -> {
            try {
                return exportar("GERENTE", "libro-diario/exportacion?formato=XLSX&" + MARZO);
            } catch (Exception e) {
                throw new IllegalStateException(e);
            }
        });
    }

    // ---------- Errores, permisos y documentación ----------

    /** Con {@code Accept} de PDF o Excel, el error igual llega como ResponseRest en JSON. */
    @ParameterizedTest
    @CsvSource({
            "desde=2026-01-02&hasta=2026-01-01&formato=PDF,  422, hasta",
            "desde=2024-01-01&hasta=2025-01-01&formato=XLSX, 422, hasta",
            "desde=2026-01-01&formato=PDF,                   400, hasta",
            "desde=01/01/2026&hasta=2026-01-01&formato=PDF,  400, desde",
            "desde=2026-01-01&hasta=2026-01-01,              400, formato",
            "desde=2026-01-01&hasta=2026-01-01&formato=CSV,  400, formato"
    })
    void losErroresSonJson(String parametros, int estado, String campo) throws Exception {
        for (String reporte : List.of("libro-diario/exportacion?", "huespedes/exportacion?",
                "ocupacion/exportacion?agrupacion=DIARIA&")) {
            for (String acepta : List.of("application/pdf", XLSX, "*/*")) {
                mvc.perform(autenticado(get(REPORTES + reporte + parametros), "ADMINISTRADOR")
                                .header("Accept", acepta))
                        .andExpect(status().is(estado))
                        .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                        .andExpect(jsonPath("$.data.length()").value(0))
                        .andExpect(jsonPath("$.errors[0].codigo").value(estado))
                        .andExpect(jsonPath("$.errors[0].campo").value(campo));
            }
        }
    }

    @Test
    void laOcupacionNoAdmiteFechasFuturasNiFaltaDeAgrupacion() throws Exception {
        LocalDate manana = LocalDate.now(ZoneId.of("America/Guayaquil")).plusDays(1);
        String rango = "ocupacion/exportacion?formato=PDF&desde=2026-12-01&hasta=";
        pedir("GERENTE", rango + manana + "&agrupacion=DIARIA").andExpect(status().isUnprocessableContent())
                .andExpect(jsonPath("$.errors[0].campo").value("hasta"));
        pedir("GERENTE", rango + "2026-12-02").andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.errors[0].campo").value("agrupacion"));
    }

    @Test
    void sinParametrosDelHotelResponde422() throws Exception {
        jdbc.execute("TRUNCATE parametro_hotel CASCADE");
        pedir("GERENTE", "huespedes/exportacion?formato=PDF&" + MARZO).andExpect(status().isUnprocessableContent());
    }

    @ParameterizedTest
    @CsvSource({
            "ADMINISTRADOR, 200, 200, 200",
            "GERENTE,       200, 200, 200",
            "CONTADOR,      200, 403, 403",
            "RECEPCIONISTA, 403, 403, 403",
            "AMA_DE_LLAVES, 403, 403, 403"
    })
    void permisosPorPerfil(String perfil, int libroDiario, int huespedes, int ocupacion) throws Exception {
        for (String formato : List.of("PDF", "XLSX")) {
            String parametros = "/exportacion?formato=" + formato + "&" + MARZO;
            verificar(perfil, "libro-diario" + parametros, libroDiario);
            verificar(perfil, "huespedes" + parametros, huespedes);
            verificar(perfil, "ocupacion" + parametros + "&agrupacion=MENSUAL", ocupacion);
        }
    }

    private void verificar(String perfil, String reporte, int estado) throws Exception {
        ResultActions r = mvc.perform(autenticado(get(REPORTES + reporte), perfil).header("Accept",
                "application/pdf")).andExpect(status().is(estado));
        if (estado == 403) {
            r.andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
        }
        mvc.perform(get(REPORTES + reporte).header("Accept", "application/pdf")).andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.errors[0].mensaje").value("Acceso no autorizado"));
    }

    @Test
    void swaggerDocumentaLosDosFormatosYLosErrores() throws Exception {
        ResultActions docs = mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
        for (String reporte : List.of("libro-diario", "huespedes", "ocupacion")) {
            String respuestas = "$.paths['" + REPORTES + reporte + "/exportacion'].get.responses";
            docs.andExpect(jsonPath(respuestas + "['200'].content.length()").value(2))
                    .andExpect(jsonPath(respuestas + "['200'].content['application/pdf']").exists())
                    .andExpect(jsonPath(respuestas + "['200'].content['" + XLSX + "']").exists());
            for (String codigo : List.of("400", "401", "403", "422", "500")) {
                docs.andExpect(jsonPath(respuestas + "['" + codigo + "']").exists());
            }
        }
    }
}
