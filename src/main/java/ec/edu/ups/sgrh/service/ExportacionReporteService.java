package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.AgrupacionOcupacion;
import ec.edu.ups.sgrh.request.FormatoExportacion;

import java.time.LocalDate;

/**
 * Exportación de los reportes a PDF y Excel (RF-29). Usa los datos de {@link ReporteService}, con sus
 * mismas validaciones, filas, orden y totales. Los archivos se crean en memoria y no se guardan.
 */
public interface ExportacionReporteService {

    byte[] libroDiario(LocalDate desde, LocalDate hasta, FormatoExportacion formato);

    byte[] registroHuespedes(LocalDate desde, LocalDate hasta, FormatoExportacion formato);

    byte[] ocupacion(LocalDate desde, LocalDate hasta, AgrupacionOcupacion agrupacion, FormatoExportacion formato);
}
