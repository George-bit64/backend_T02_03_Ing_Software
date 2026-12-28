package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.NocheReserva;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.ReservaHabitacion;
import ec.edu.ups.sgrh.model.Tarifa;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.SortedMap;
import java.util.TreeMap;

import static ec.edu.ups.sgrh.config.ClockConfig.ZONA_HOTEL;

/**
 * Reglas y cálculos de una estadía, comunes a la disponibilidad y a la reserva. Es el único lugar
 * donde se calcula el IVA y se redondea: HALF_UP, 2 decimales.
 */
final class CalculadoraEstadia {

    private static final BigDecimal CIEN = new BigDecimal("100");

    /** Importes con 2 decimales; {@code total} es subtotal más IVA. */
    record Importes(BigDecimal subtotal, BigDecimal iva, BigDecimal total) {
    }

    private CalculadoraEstadia() {
    }

    /** RN-02: llegada no anterior a hoy y salida posterior a la llegada. */
    static void validarFechas(LocalDate llegada, LocalDate salida, LocalDate hoy, String campoLlegada,
                              String campoSalida) {
        if (llegada.isBefore(hoy)) {
            throw new ReglaNegocioException("La fecha de llegada no puede ser anterior a hoy", campoLlegada);
        }
        if (!salida.isAfter(llegada)) {
            throw new ReglaNegocioException("La fecha de salida debe ser posterior a la de llegada", campoSalida);
        }
    }

    /**
     * Precio de cada noche según la tarifa vigente en esa fecha (RN-01, RN-05). Se detiene en la
     * primera noche sin tarifa: si la última noche no está, la estadía no se puede reservar.
     *
     * @param tarifas tarifas de un solo tipo de habitación, en orden de fecha
     */
    static SortedMap<LocalDate, BigDecimal> preciosPorNoche(List<Tarifa> tarifas, LocalDate llegada,
                                                            LocalDate salida) {
        SortedMap<LocalDate, BigDecimal> precios = new TreeMap<>();
        LocalDate noche = llegada;
        for (Tarifa tarifa : tarifas) {
            if (tarifa.getFechaInicio().isAfter(noche)) {
                break;
            }
            while (noche.isBefore(salida) && !noche.isAfter(tarifa.getFechaFin())) {
                precios.put(noche, tarifa.getPrecioNoche());
                noche = noche.plusDays(1);
            }
        }
        return precios;
    }

    /**
     * Último instante para hacer el check-in: la hora de check-out del día siguiente a la llegada,
     * según los parámetros de la reserva (RF-17). El No-show (RF-16) debe usar este mismo límite.
     */
    static OffsetDateTime limiteCheckIn(Reserva reserva) {
        return reserva.getFechaLlegada().plusDays(1).atTime(reserva.getParametro().getHoraCheckOut())
                .atZone(ZONA_HOTEL).toOffsetDateTime();
    }

    /** En la hora exacta del límite todavía no ha vencido (RF-16, RF-17, RF-21). */
    static boolean plazoCheckInVencido(Reserva reserva, OffsetDateTime ahora) {
        return ahora.isAfter(limiteCheckIn(reserva));
    }

    /** Último instante para cancelar sin penalidad, con los parámetros de la reserva (RF-15). */
    static OffsetDateTime limiteSinPenalidad(Reserva reserva) {
        ParametroHotel parametro = reserva.getParametro();
        return reserva.getFechaLlegada().atTime(parametro.getHoraCheckIn()).atZone(ZONA_HOTEL)
                .toOffsetDateTime().minusHours(parametro.getHorasSinPenalidad());
    }

    /** Indica si todas las noches de la estadía tienen precio. */
    static boolean estaCompleta(SortedMap<LocalDate, BigDecimal> precios, LocalDate salida) {
        return !precios.isEmpty() && precios.lastKey().plusDays(1).equals(salida);
    }

    /** El IVA se calcula una sola vez, sobre la suma de los precios. */
    static Importes importes(Collection<BigDecimal> precios, BigDecimal porcentajeIva) {
        BigDecimal subtotal = redondear(precios.stream().reduce(BigDecimal.ZERO, BigDecimal::add));
        BigDecimal iva = porcentaje(subtotal, porcentajeIva);
        return new Importes(subtotal, iva, subtotal.add(iva));
    }

    /** Importes de todas las noches de las habitaciones de una reserva. */
    static Importes importesDe(Collection<ReservaHabitacion> asignadas, BigDecimal porcentajeIva) {
        return importes(asignadas.stream().flatMap(rh -> rh.getNoches().stream()).map(NocheReserva::getPrecio)
                .toList(), porcentajeIva);
    }

    /** RN-04: anticipo mínimo según los parámetros de la reserva, sobre el total con IVA. */
    static BigDecimal anticipoMinimo(BigDecimal total, ParametroHotel parametro) {
        return porcentaje(total, parametro.getPorcentajeAnticipo());
    }

    /** Porcentaje de un importe: sirve para el IVA, el anticipo mínimo y la penalidad. */
    static BigDecimal porcentaje(BigDecimal importe, BigDecimal porcentaje) {
        return redondear(importe.multiply(porcentaje).divide(CIEN));
    }

    /** Cociente con 2 decimales; cero si el divisor es cero. Para los promedios de la ocupación (RF-28). */
    static BigDecimal dividir(BigDecimal dividendo, long divisor) {
        return divisor == 0 ? redondear(BigDecimal.ZERO)
                : dividendo.divide(BigDecimal.valueOf(divisor), 2, RoundingMode.HALF_UP);
    }

    private static BigDecimal redondear(BigDecimal valor) {
        return valor.setScale(2, RoundingMode.HALF_UP);
    }
}
