package ec.edu.ups.sgrh.service;

import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCell;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFRow;
import org.apache.poi.xssf.usermodel.XSSFSheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;

/**
 * Reporte en Excel (RF-29). Los textos se escriben siempre como texto: uno que empiece por "=" no se
 * convierte en fórmula. No usa SXSSF, porque escribe archivos temporales con los datos en el disco.
 */
final class ReporteXlsx {

    private static final int FILA_ENCABEZADOS = 4;
    private static final int UNIDADES_POR_CARACTER = 256;

    /** Estilos de un tipo de fila; un libro admite un número limitado, así que se comparten. */
    private record Estilos(CellStyle texto, CellStyle entero, CellStyle decimal, CellStyle fecha,
                           CellStyle fechaHora, CellStyle mes) {

        static Estilos crear(XSSFWorkbook libro, XSSFFont fuente) {
            return new Estilos(estilo(libro, fuente, "General"), estilo(libro, fuente, "0"),
                    estilo(libro, fuente, "0.00"), estilo(libro, fuente, "dd/mm/yyyy"),
                    estilo(libro, fuente, "dd/mm/yyyy hh:mm"), estilo(libro, fuente, "mm/yyyy"));
        }

        private static CellStyle estilo(XSSFWorkbook libro, XSSFFont fuente, String formato) {
            CellStyle estilo = libro.createCellStyle();
            estilo.setDataFormat(libro.createDataFormat().getFormat(formato));
            estilo.setFont(fuente);
            return estilo;
        }
    }

    private ReporteXlsx() {
    }

    static byte[] generar(TablaReporte tabla) {
        try (XSSFWorkbook libro = new XSSFWorkbook(); ByteArrayOutputStream salida = new ByteArrayOutputStream()) {
            XSSFFont negrita = libro.createFont();
            negrita.setBold(true);
            Estilos normales = Estilos.crear(libro, libro.getFontAt(0));
            Estilos destacados = Estilos.crear(libro, negrita);
            CellStyle encabezado = libro.createCellStyle();
            encabezado.cloneStyleFrom(destacados.texto());
            encabezado.setWrapText(true);
            encabezado.setVerticalAlignment(VerticalAlignment.CENTER);

            XSSFSheet hoja = libro.createSheet(tabla.titulo());
            escribir(hoja, 0, List.of(tabla.titulo()), destacados);
            escribir(hoja, 1, List.of(tabla.hotel()), destacados);
            escribir(hoja, 2, List.of("Desde", tabla.desde(), "Hasta", tabla.hasta()), normales);
            List<Object> titulos = new ArrayList<>();
            for (int i = 0; i < tabla.columnas().size(); i++) {
                titulos.add(tabla.columnas().get(i).titulo());
                hoja.setColumnWidth(i, tabla.columnas().get(i).ancho() * UNIDADES_POR_CARACTER);
            }
            escribir(hoja, FILA_ENCABEZADOS, titulos, destacados).forEach(c -> c.setCellStyle(encabezado));
            int fila = FILA_ENCABEZADOS + 1;
            for (List<Object> valores : tabla.filas()) {
                escribir(hoja, fila++, valores, normales);
            }
            escribir(hoja, fila, tabla.totales(), destacados);

            // Los encabezados siguen a la vista al bajar y se repiten en cada página impresa.
            hoja.createFreezePane(0, FILA_ENCABEZADOS + 1);
            hoja.setRepeatingRows(new CellRangeAddress(FILA_ENCABEZADOS, FILA_ENCABEZADOS, -1, -1));
            hoja.getPrintSetup().setLandscape(true);
            hoja.setFitToPage(true);
            hoja.getPrintSetup().setFitHeight((short) 0);
            libro.write(salida);
            return salida.toByteArray();
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo generar el archivo de Excel", e);
        }
    }

    private static XSSFRow escribir(XSSFSheet hoja, int numero, List<Object> valores, Estilos estilos) {
        XSSFRow fila = hoja.createRow(numero);
        for (int i = 0; i < valores.size(); i++) {
            if (valores.get(i) != null) {
                escribir(fila.createCell(i), valores.get(i), estilos);
            }
        }
        return fila;
    }

    private static void escribir(XSSFCell celda, Object valor, Estilos estilos) {
        switch (valor) {
            case LocalDate fecha -> {
                celda.setCellValue(fecha);
                celda.setCellStyle(estilos.fecha());
            }
            case LocalDateTime fechaHora -> {
                celda.setCellValue(fechaHora);
                celda.setCellStyle(estilos.fechaHora());
            }
            case YearMonth mes -> {
                celda.setCellValue(mes.atDay(1));
                celda.setCellStyle(estilos.mes());
            }
            case BigDecimal importe -> {
                // Excel solo guarda números de coma flotante; con 2 decimales y 12 cifras no hay pérdida.
                celda.setCellValue(importe.doubleValue());
                celda.setCellStyle(estilos.decimal());
            }
            case Number entero -> {
                celda.setCellValue(entero.longValue());
                celda.setCellStyle(estilos.entero());
            }
            default -> {
                celda.setCellValue(valor.toString());
                celda.setCellStyle(estilos.texto());
            }
        }
    }
}
