package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.request.AgrupacionOcupacion;
import ec.edu.ups.sgrh.response.LibroDiarioResponse;
import ec.edu.ups.sgrh.response.OcupacionResponse;
import ec.edu.ups.sgrh.response.RegistroHuespedesResponse;

import java.time.LocalDate;

/**
 * Reportes de solo lectura (RF-26, RF-27, RF-28). Las dos fechas se incluyen, y el rango no pasa de
 * 366 días. No se paginan, para que los totales sean los de todo el reporte.
 */
public interface ReporteService {

    /** Asientos del rango con sus totales de debe y haber. */
    LibroDiarioResponse libroDiario(LocalDate desde, LocalDate hasta);

    /** Huéspedes cuyo check-in ocurrió en el rango, según el día del hotel. */
    RegistroHuespedesResponse registroHuespedes(LocalDate desde, LocalDate hasta);

    /**
     * Ocupación real por día o por mes; {@code hasta} no puede ser posterior a hoy. Las noches posteriores
     * a una salida anticipada no cuentan, ni en las ocupadas ni en los importes.
     */
    OcupacionResponse ocupacion(LocalDate desde, LocalDate hasta, AgrupacionOcupacion agrupacion);
}
