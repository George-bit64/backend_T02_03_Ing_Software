package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.integration.MensajeCorreo;
import ec.edu.ups.sgrh.model.Habitacion;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.ReservaHabitacion;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Collection;
import java.util.Comparator;
import java.util.stream.Collectors;

import static ec.edu.ups.sgrh.config.ClockConfig.ZONA_HOTEL;

/**
 * Contenido del correo de confirmación (RF-13), con los datos actuales de la reserva y sus propios
 * parámetros.
 */
final class CorreoConfirmacion {

    private static final DateTimeFormatter FECHA = DateTimeFormatter.ofPattern("dd/MM/yyyy");
    private static final DateTimeFormatter FECHA_HORA = DateTimeFormatter.ofPattern("dd/MM/yyyy 'a las' HH:mm");

    private CorreoConfirmacion() {
    }

    /** @param ahora momento del envío: decide si todavía se puede ofrecer la cancelación sin penalidad */
    static MensajeCorreo generar(Reserva reserva, Collection<ReservaHabitacion> asignadas, OffsetDateTime ahora) {
        ParametroHotel parametro = reserva.getParametro();
        // Sin saltos de línea: el nombre también va en el asunto.
        String hotel = parametro.getNombreHotel().replaceAll("\\p{Cntrl}", " ").strip();
        String habitaciones = asignadas.stream().map(ReservaHabitacion::getHabitacion)
                .sorted(Comparator.comparing(Habitacion::getNumero))
                .map(h -> h.getNumero() + " (" + h.getTipo().getNombre() + ")")
                .collect(Collectors.joining(", "));
        BigDecimal total = CalculadoraEstadia.importesDe(asignadas, parametro.getPorcentajeIva()).total();
        String texto = """
                %s

                Su reserva está confirmada.

                Código: %s
                Llegada: %s
                Salida: %s
                Habitaciones: %s
                Total con IVA: USD %s

                Política de cancelación
                %s
                """.formatted(hotel, reserva.getCodigo(), FECHA.format(reserva.getFechaLlegada()),
                FECHA.format(reserva.getFechaSalida()), habitaciones, total.toPlainString(), politica(reserva, ahora));
        return new MensajeCorreo(reserva.getCliente().getCorreo(),
                "Confirmación de la reserva " + reserva.getCodigo() + " - " + hotel, texto);
    }

    /** Igual que al cancelar (RF-15): en la hora exacta del límite todavía no hay penalidad. */
    private static String politica(Reserva reserva, OffsetDateTime ahora) {
        ParametroHotel parametro = reserva.getParametro();
        String penalidad = parametro.getPorcentajePenalidad().stripTrailingZeros().toPlainString();
        OffsetDateTime limite = CalculadoraEstadia.limiteSinPenalidad(reserva);
        if (ahora.isAfter(limite)) {
            return "La cancelación tiene una penalidad del " + penalidad + " % de lo pagado.";
        }
        return "Puede cancelar sin penalidad hasta el " + FECHA_HORA.format(limite.atZoneSameInstant(ZONA_HOTEL))
                + " (" + parametro.getHorasSinPenalidad() + " horas antes del check-in). Después, la penalidad es del "
                + penalidad + " % de lo pagado.";
    }
}
