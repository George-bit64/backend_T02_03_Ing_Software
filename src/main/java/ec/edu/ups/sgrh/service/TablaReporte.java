package ec.edu.ups.sgrh.service;

import java.time.LocalDate;
import java.util.List;

/**
 * Contenido de un reporte exportado, igual para PDF y Excel. Cada valor es {@code String}, {@code Integer},
 * {@code Long}, {@code BigDecimal} (2 decimales), {@code LocalDate}, {@code LocalDateTime} (hora del hotel),
 * {@code YearMonth} o nulo, y el archivo lo escribe según su tipo.
 *
 * @param totales una celda por columna, o menos si las últimas van vacías
 */
record TablaReporte(String titulo, String hotel, LocalDate desde, LocalDate hasta, List<Columna> columnas,
                    List<List<Object>> filas, List<Object> totales) {

    /** @param ancho en caracteres, aproximado */
    record Columna(String titulo, int ancho) {
    }

    /** Sin las filas: pueden contener datos personales (RNF-07). */
    @Override
    public String toString() {
        return "TablaReporte{titulo=" + titulo + ", filas=" + filas.size() + "}";
    }
}
