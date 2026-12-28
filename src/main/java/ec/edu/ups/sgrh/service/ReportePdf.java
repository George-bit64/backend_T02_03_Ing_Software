package ec.edu.ups.sgrh.service;

import org.openpdf.text.Document;
import org.openpdf.text.Element;
import org.openpdf.text.Font;
import org.openpdf.text.PageSize;
import org.openpdf.text.Paragraph;
import org.openpdf.text.Phrase;
import org.openpdf.text.pdf.BaseFont;
import org.openpdf.text.pdf.PdfPCell;
import org.openpdf.text.pdf.PdfPTable;
import org.openpdf.text.pdf.PdfWriter;

import java.awt.Color;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.YearMonth;
import java.time.format.DateTimeFormatter;
import java.util.List;

/**
 * Reporte en PDF (RF-29). Incrusta Liberation Sans, que viene con OpenPDF y cubre los alfabetos latino,
 * griego y cirílico: las fuentes propias del PDF omiten sin avisar las letras que no tienen.
 */
final class ReportePdf {

    private static final String FUENTE = "font-fallback/LiberationSans-Regular.ttf";
    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy HH:mm");
    private static final DateTimeFormatter MES = DateTimeFormatter.ofPattern("MM/yyyy");
    private static final Color GRIS = new Color(225, 225, 225);
    private static final float MARGEN = 28;
    private static final float ALTURA_MINIMA = 14;
    /** Filas que se acumulan antes de pasarlas al documento, para no retener toda la tabla en memoria. */
    private static final int FILAS_POR_BLOQUE = 200;

    private final TablaReporte tabla;
    private final BaseFont base;
    private final Font normal;

    private ReportePdf(TablaReporte tabla) throws IOException {
        this.tabla = tabla;
        this.base = BaseFont.createFont(FUENTE, BaseFont.IDENTITY_H, BaseFont.EMBEDDED);
        this.normal = new Font(base, 8);
    }

    static byte[] generar(TablaReporte tabla) {
        try {
            return new ReportePdf(tabla).escribir();
        } catch (IOException e) {
            throw new IllegalStateException("No se pudo generar el archivo PDF", e);
        }
    }

    private byte[] escribir() {
        ByteArrayOutputStream salida = new ByteArrayOutputStream();
        Document documento = new Document(PageSize.A4.rotate(), MARGEN, MARGEN, MARGEN, MARGEN);
        PdfWriter.getInstance(documento, salida);
        documento.addTitle(tabla.titulo());
        documento.open();
        documento.add(new Paragraph(texto(tabla.titulo()), new Font(base, 15)));
        documento.add(new Paragraph(texto(tabla.hotel()), new Font(base, 11)));
        documento.add(new Paragraph("Desde " + texto(tabla.desde()) + " hasta " + texto(tabla.hasta()), normal));

        PdfPTable cuadro = new PdfPTable(anchos());
        cuadro.setWidthPercentage(100);
        cuadro.setSpacingBefore(8);
        cuadro.setHeaderRows(1);
        cuadro.setComplete(false);
        tabla.columnas().forEach(c -> cuadro.addCell(celda(c.titulo(), GRIS)));
        int escritas = 0;
        for (List<Object> fila : tabla.filas()) {
            agregar(cuadro, fila, null);
            if (++escritas % FILAS_POR_BLOQUE == 0) {
                documento.add(cuadro);
            }
        }
        agregar(cuadro, tabla.totales(), GRIS);
        cuadro.setComplete(true);
        documento.add(cuadro);
        documento.close();
        return salida.toByteArray();
    }

    private float[] anchos() {
        float[] anchos = new float[tabla.columnas().size()];
        for (int i = 0; i < anchos.length; i++) {
            anchos[i] = tabla.columnas().get(i).ancho();
        }
        return anchos;
    }

    private void agregar(PdfPTable cuadro, List<Object> valores, Color fondo) {
        for (int i = 0; i < tabla.columnas().size(); i++) {
            cuadro.addCell(celda(i < valores.size() ? valores.get(i) : null, fondo));
        }
    }

    private PdfPCell celda(Object valor, Color fondo) {
        PdfPCell celda = new PdfPCell(new Phrase(texto(valor), normal));
        celda.setHorizontalAlignment(valor instanceof Number ? Element.ALIGN_RIGHT : Element.ALIGN_LEFT);
        celda.setBackgroundColor(fondo);
        celda.setMinimumHeight(ALTURA_MINIMA);
        return celda;
    }

    private String texto(Object valor) {
        return switch (valor) {
            case null -> "";
            case LocalDate fecha -> FECHA.format(fecha);
            case LocalDateTime fechaHora -> FECHA_HORA.format(fechaHora);
            case YearMonth mes -> MES.format(mes);
            case BigDecimal importe -> importe.toPlainString();
            default -> imprimible(valor.toString());
        };
    }

    /** Un carácter que la fuente no tiene se ve como "?", en lugar de desaparecer. */
    private String imprimible(String texto) {
        StringBuilder salida = new StringBuilder();
        texto.codePoints().forEach(c -> salida.appendCodePoint(
                Character.isWhitespace(c) ? ' ' : base.charExists(c) ? c : '?'));
        return salida.toString();
    }
}
