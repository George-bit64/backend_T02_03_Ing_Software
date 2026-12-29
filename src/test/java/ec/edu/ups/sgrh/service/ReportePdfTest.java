package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.service.TablaReporte.Columna;
import org.junit.jupiter.api.Test;
import org.openpdf.text.pdf.PdfReader;
import org.openpdf.text.pdf.parser.PdfTextExtractor;

import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;

/** Contenido del archivo PDF (RF-29, RNF-12). */
class ReportePdfTest {

    private static TablaReporte tabla(List<List<Object>> filas, List<Object> totales) {
        return new TablaReporte("Reporte", "Hotel Andino", LocalDate.of(2026, 12, 1), LocalDate.of(2026, 12, 28),
                List.of(new Columna("Primera", 20), new Columna("Segunda", 20), new Columna("Tercera", 20)),
                filas, totales);
    }

    /** Texto de cada página, sin espacios: el extractor no los conserva de forma estable. */
    private static List<String> paginas(TablaReporte tabla) throws IOException {
        PdfReader lector = new PdfReader(ReportePdf.generar(tabla));
        try {
            List<String> paginas = new ArrayList<>();
            for (int i = 1; i <= lector.getNumberOfPages(); i++) {
                paginas.add(new PdfTextExtractor(lector).getTextFromPage(i).replaceAll("\\s+", ""));
            }
            return paginas;
        } finally {
            lector.close();
        }
    }

    @Test
    void escribeTituloHotelRangoEncabezadosFilasYTotalesEnOrden() throws IOException {
        List<List<Object>> filas = List.of(
                List.of(LocalDate.of(2026, 12, 5), LocalDateTime.of(2026, 12, 6, 15, 10), YearMonth.of(2026, 11)),
                List.of(new BigDecimal("1234.50"), 77, "Ñandú"));
        List<String> paginas = paginas(tabla(filas, List.of("Total", new BigDecimal("0.00"))));

        assertThat(paginas).hasSize(1);
        assertThat(paginas.getFirst()).containsSubsequence("Reporte", "HotelAndino",
                "Desde01/12/2026hasta28/12/2026", "Primera", "Segunda", "Tercera",
                "05/12/2026", "06/12/202615:10", "11/2026", "1234.50", "77", "Ñandú", "Total", "0.00");
    }

    @Test
    void unValorNuloVaVacioYUnCaracterSinLetraEnLaFuenteSeVeComoInterrogacion() throws IOException {
        List<List<Object>> filas = List.of(Arrays.asList(null, "Ana漢Ruiz", "Uno\nDos"));
        assertThat(paginas(tabla(filas, List.of("Total"))).getFirst())
                .contains("Ana?Ruiz", "UnoDos").doesNotContain("null", "漢");
    }

    /** Las filas pasan al documento en bloques de 200: ninguna se pierde ni se repite entre bloques. */
    @Test
    void unReporteLargoConservaTodasLasFilasYRepiteLosEncabezados() throws IOException {
        List<List<Object>> filas = IntStream.rangeClosed(1, 401)
                .mapToObj(i -> List.<Object>of("F" + (1000 + i) + ";", "x", "y")).toList();
        List<String> paginas = paginas(tabla(filas, List.of("Total")));

        assertThat(paginas).hasSizeGreaterThan(1).allSatisfy(p -> assertThat(p).containsOnlyOnce("Segunda"));
        String texto = String.join("", paginas);
        for (List<Object> fila : filas) {
            assertThat(texto).containsOnlyOnce(fila.getFirst().toString());
        }
        assertThat(texto).containsSubsequence("F1001;", "F1200;", "F1201;", "F1401;", "Total");
    }
}
