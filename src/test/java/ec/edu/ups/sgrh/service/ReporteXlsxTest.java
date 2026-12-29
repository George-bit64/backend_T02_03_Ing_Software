package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.service.TablaReporte.Columna;
import org.apache.poi.ss.usermodel.CellType;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.Arrays;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/** Formato del archivo de Excel (RF-29, RNF-12). */
class ReporteXlsxTest {

    private static final LocalDate DESDE = LocalDate.of(2026, 12, 1);
    private static final LocalDate HASTA = LocalDate.of(2026, 12, 28);
    private static final int ENCABEZADOS = 4;

    private static TablaReporte tabla(List<List<Object>> filas, List<Object> totales) {
        return new TablaReporte("Reporte", "Hotel Andino", DESDE, HASTA,
                List.of(new Columna("Uno", 12), new Columna("Dos", 30)), filas, totales);
    }

    private static XSSFWorkbook abrir(TablaReporte tabla) throws IOException {
        return new XSSFWorkbook(new ByteArrayInputStream(ReporteXlsx.generar(tabla)));
    }

    private static void esNumero(XSSFCell celda, String formato) {
        assertThat(celda.getCellType()).isEqualTo(CellType.NUMERIC);
        assertThat(celda.getCellStyle().getDataFormatString()).isEqualTo(formato);
    }

    @Test
    void escribeTituloHotelRangoYEncabezadosFijos() throws IOException {
        try (XSSFWorkbook libro = abrir(tabla(List.of(), List.of("Total")))) {
            XSSFSheet hoja = libro.getSheet("Reporte");
            assertThat(hoja.getRow(0).getCell(0).getStringCellValue()).isEqualTo("Reporte");
            assertThat(hoja.getRow(1).getCell(0).getStringCellValue()).isEqualTo("Hotel Andino");
            XSSFRow rango = hoja.getRow(2);
            assertThat(rango.getCell(0).getStringCellValue()).isEqualTo("Desde");
            assertThat(rango.getCell(1).getLocalDateTimeCellValue()).isEqualTo(DESDE.atStartOfDay());
            assertThat(rango.getCell(3).getLocalDateTimeCellValue()).isEqualTo(HASTA.atStartOfDay());
            XSSFRow encabezado = hoja.getRow(ENCABEZADOS);
            assertThat(List.of(encabezado.getCell(0).getStringCellValue(), encabezado.getCell(1).getStringCellValue()))
                    .containsExactly("Uno", "Dos");
            assertThat(encabezado.getCell(0).getCellStyle().getFont().getBold()).isTrue();
            assertThat(hoja.getColumnWidth(1)).isEqualTo(30 * 256);
            assertThat(hoja.getPaneInformation().getHorizontalSplitPosition()).isEqualTo((short) (ENCABEZADOS + 1));
            // Sin filas, los totales van justo debajo de los encabezados.
            assertThat(hoja.getRow(ENCABEZADOS + 1).getCell(0).getStringCellValue()).isEqualTo("Total");
            assertThat(hoja.getLastRowNum()).isEqualTo(ENCABEZADOS + 1);
        }
    }

    @Test
    void cadaTipoDeValorTieneSuTipoDeCeldaYSuFormato() throws IOException {
        LocalDateTime entrada = LocalDateTime.of(2026, 12, 28, 15, 10);
        List<List<Object>> filas = List.of(List.of(DESDE, entrada), List.of(YearMonth.of(2026, 12), 7),
                List.of(new BigDecimal("1234.50"), 9_000_000_000L));
        try (XSSFWorkbook libro = abrir(tabla(filas, List.of("Total", new BigDecimal("0.00"))))) {
            XSSFSheet hoja = libro.getSheetAt(0);
            XSSFRow fechas = hoja.getRow(ENCABEZADOS + 1);
            esNumero(fechas.getCell(0), "dd/mm/yyyy");
            assertThat(fechas.getCell(0).getLocalDateTimeCellValue()).isEqualTo(DESDE.atStartOfDay());
            esNumero(fechas.getCell(1), "dd/mm/yyyy hh:mm");
            assertThat(fechas.getCell(1).getLocalDateTimeCellValue()).isEqualTo(entrada);
            XSSFRow mesYEntero = hoja.getRow(ENCABEZADOS + 2);
            esNumero(mesYEntero.getCell(0), "mm/yyyy");
            assertThat(mesYEntero.getCell(0).getLocalDateTimeCellValue()).isEqualTo(DESDE.atStartOfDay());
            esNumero(mesYEntero.getCell(1), "0");
            assertThat(mesYEntero.getCell(1).getNumericCellValue()).isEqualTo(7);
            XSSFRow importes = hoja.getRow(ENCABEZADOS + 3);
            esNumero(importes.getCell(0), "0.00");
            assertThat(importes.getCell(0).getNumericCellValue()).isEqualTo(1234.5);
            assertThat(importes.getCell(1).getNumericCellValue()).isEqualTo(9_000_000_000d);
            XSSFCell total = hoja.getRow(ENCABEZADOS + 4).getCell(1);
            esNumero(total, "0.00");
            assertThat(total.getCellStyle().getFont().getBold()).isTrue();
        }
    }

    @Test
    void unTextoQueEmpiezaPorIgualNoEsUnaFormulaYUnNuloDejaLaCeldaVacia() throws IOException {
        List<List<Object>> filas = List.of(Arrays.asList(null, "=HYPERLINK(\"http://x\")"));
        try (XSSFWorkbook libro = abrir(tabla(filas, List.of("Total")))) {
            XSSFRow fila = libro.getSheetAt(0).getRow(ENCABEZADOS + 1);
            assertThat(fila.getCell(0)).isNull();
            assertThat(fila.getCell(1).getCellType()).isEqualTo(CellType.STRING);
            assertThat(fila.getCell(1).getStringCellValue()).isEqualTo("=HYPERLINK(\"http://x\")");
        }
    }

    /** RNF-07: las filas pueden tener datos personales. */
    @Test
    void elToStringDeLaTablaNoMuestraSusFilas() {
        assertThat(tabla(List.of(List.of("Dato privado", "x")), List.of()))
                .hasToString("TablaReporte{titulo=Reporte, filas=1}");
    }
}
