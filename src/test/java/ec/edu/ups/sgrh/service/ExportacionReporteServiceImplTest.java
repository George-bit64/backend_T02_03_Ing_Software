package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.repository.ParametroHotelRepository;
import ec.edu.ups.sgrh.request.AgrupacionOcupacion;
import ec.edu.ups.sgrh.request.FormatoExportacion;
import ec.edu.ups.sgrh.response.HuespedRegistradoResponse;
import ec.edu.ups.sgrh.response.LibroDiarioResponse;
import ec.edu.ups.sgrh.response.LineaDiarioResponse;
import ec.edu.ups.sgrh.response.OcupacionPeriodoResponse;
import ec.edu.ups.sgrh.response.OcupacionResponse;
import ec.edu.ups.sgrh.response.RegistroHuespedesResponse;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Los datos salen de ReporteService; aquí se comprueba cómo llegan al archivo (RF-29). */
class ExportacionReporteServiceImplTest {

    private static final Clock RELOJ =
            Clock.fixed(Instant.parse("2026-12-29T03:00:00Z"), ZoneId.of("America/Guayaquil"));
    private static final LocalDate DESDE = LocalDate.of(2026, 12, 1);
    private static final LocalDate HASTA = LocalDate.of(2026, 12, 28);

    private final ReporteService reportes = mock(ReporteService.class);
    private final ParametroHotelRepository parametros = mock(ParametroHotelRepository.class);
    private final ExportacionReporteServiceImpl service =
            new ExportacionReporteServiceImpl(reportes, parametros, RELOJ);

    @BeforeEach
    void preparar() {
        ParametroHotel vigente = new ParametroHotel();
        vigente.setNombreHotel("Hotel Andino");
        when(parametros.findFirstByVigenteDesdeLessThanEqualOrderByVigenteDesdeDesc(OffsetDateTime.now(RELOJ)))
                .thenReturn(Optional.of(vigente));
    }

    private static BigDecimal usd(String valor) {
        return new BigDecimal(valor);
    }

    /** Filas del Excel como se ven, con las celdas separadas por "|" y las vacías en blanco. */
    private static List<String> filas(byte[] archivo) throws IOException {
        DataFormatter formato = new DataFormatter(Locale.US);
        try (XSSFWorkbook libro = new XSSFWorkbook(new ByteArrayInputStream(archivo))) {
            XSSFSheet hoja = libro.getSheetAt(0);
            List<String> filas = new ArrayList<>();
            for (int i = 0; i <= hoja.getLastRowNum(); i++) {
                XSSFRow fila = hoja.getRow(i);
                List<String> celdas = new ArrayList<>();
                for (int c = 0; fila != null && c < fila.getLastCellNum(); c++) {
                    celdas.add(formato.formatCellValue(fila.getCell(c)));
                }
                filas.add(String.join("|", celdas));
            }
            return filas;
        }
    }

    private void conLibroDiario() {
        when(reportes.libroDiario(DESDE, HASTA)).thenReturn(new LibroDiarioResponse(DESDE, HASTA, List.of(
                new LineaDiarioResponse(HASTA, 125, "1.1.01", "Caja", "Pago RES-A", usd("59.00"), usd("0.00")),
                new LineaDiarioResponse(HASTA, 125, "4.1.01", "Hospedaje", "Pago RES-A", usd("0.00"), usd("59.00"))),
                usd("59.00"), usd("59.00")));
    }

    @Test
    void libroDiarioConSusLineasYTotalesEnSuColumna() throws IOException {
        conLibroDiario();
        assertThat(filas(service.libroDiario(DESDE, HASTA, FormatoExportacion.XLSX))).containsExactly(
                "Libro diario", "Hotel Andino", "Desde|01/12/2026|Hasta|28/12/2026", "",
                "Fecha|N.º de asiento|Cuenta|Nombre de la cuenta|Detalle|Debe (USD)|Haber (USD)",
                "28/12/2026|125|1.1.01|Caja|Pago RES-A|59.00|0.00",
                "28/12/2026|125|4.1.01|Hospedaje|Pago RES-A|0.00|59.00",
                "Total|||||59.00|59.00");
    }

    /** Las horas llegan en UTC y se muestran en la zona del hotel, donde todavía es el día anterior. */
    @Test
    void huespedesConHoraDelHotelYSalidaVaciaSiSiguenAlojados() throws IOException {
        when(reportes.registroHuespedes(DESDE, HASTA)).thenReturn(new RegistroHuespedesResponse(DESDE, HASTA, List.of(
                new HuespedRegistradoResponse("CEDULA", "0102030400", "Ana Ejemplo", "Ecuatoriana", "101",
                        OffsetDateTime.parse("2026-12-28T03:00:00Z"), null, LocalDate.of(2026, 12, 30)),
                new HuespedRegistradoResponse("PASAPORTE", "AB1", "Luis Ejemplo", "Peruana", "102",
                        OffsetDateTime.parse("2026-12-20T20:10:00Z"), OffsetDateTime.parse("2026-12-22T16:20:00Z"),
                        LocalDate.of(2026, 12, 22))), 2));
        assertThat(filas(service.registroHuespedes(DESDE, HASTA, FormatoExportacion.XLSX)))
                .startsWith("Registro de huéspedes")
                .endsWith("Cédula|0102030400|Ana Ejemplo|Ecuatoriana|101|27/12/2026 22:00||30/12/2026",
                        "Pasaporte|AB1|Luis Ejemplo|Peruana|102|20/12/2026 15:10|22/12/2026 11:20|22/12/2026",
                        "Total|2");
    }

    @ParameterizedTest
    @CsvSource({
            "DIARIA,  2026-12-28, Registro de ocupación diaria,  Fecha, 28/12/2026",
            "MENSUAL, 2026-12,    Registro de ocupación mensual, Mes,   12/2026"
    })
    void ocupacionSegunSuAgrupacion(AgrupacionOcupacion agrupacion, String periodo, String titulo, String columna,
                                    String mostrado) throws IOException {
        when(reportes.ocupacion(DESDE, HASTA, agrupacion)).thenReturn(new OcupacionResponse(DESDE, HASTA,
                agrupacion.name(),
                List.of(new OcupacionPeriodoResponse(periodo, 1, 3, usd("33.33"), usd("100.00"), usd("100.00"),
                        usd("33.33"))),
                new OcupacionPeriodoResponse(null, 4, 6, usd("66.67"), usd("300.01"), usd("75.00"), usd("50.00"))));

        List<String> filas = filas(service.ocupacion(DESDE, HASTA, agrupacion, FormatoExportacion.XLSX));

        assertThat(filas).startsWith(titulo).endsWith(mostrado + "|1|3|33.33|100.00|100.00|33.33",
                "Total|4|6|66.67|300.01|75.00|50.00");
        assertThat(filas.get(4)).startsWith(columna + "|Noches ocupadas|Noches disponibles|Ocupación (%)");
    }

    @Test
    void elFormatoDecideElTipoDeArchivo() {
        conLibroDiario();
        assertThat(service.libroDiario(DESDE, HASTA, FormatoExportacion.PDF))
                .startsWith("%PDF-".getBytes(StandardCharsets.US_ASCII));
        // Un XLSX es un ZIP.
        assertThat(service.libroDiario(DESDE, HASTA, FormatoExportacion.XLSX))
                .startsWith("PK".getBytes(StandardCharsets.US_ASCII));
    }

    @ParameterizedTest
    @EnumSource(FormatoExportacion.class)
    void sinParametrosDelHotelNoSeExporta(FormatoExportacion formato) {
        conLibroDiario();
        when(parametros.findFirstByVigenteDesdeLessThanEqualOrderByVigenteDesdeDesc(OffsetDateTime.now(RELOJ)))
                .thenReturn(Optional.empty());
        assertThatExceptionOfType(ReglaNegocioException.class)
                .isThrownBy(() -> service.libroDiario(DESDE, HASTA, formato))
                .withMessage("No hay parámetros del hotel configurados");
    }

    @Test
    void unRangoRechazadoPorElReporteConservaSuError() {
        ReglaNegocioException error = new ReglaNegocioException("Rango inválido", "hasta");
        when(reportes.registroHuespedes(HASTA, DESDE)).thenThrow(error);
        assertThatExceptionOfType(ReglaNegocioException.class)
                .isThrownBy(() -> service.registroHuespedes(HASTA, DESDE, FormatoExportacion.PDF)).isSameAs(error);
        verify(reportes).registroHuespedes(HASTA, DESDE);
        verifyNoInteractions(parametros);
    }
}
