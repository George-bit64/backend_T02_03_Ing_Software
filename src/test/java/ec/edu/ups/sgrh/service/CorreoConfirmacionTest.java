package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.integration.MensajeCorreo;
import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.Habitacion;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.Reserva;
import ec.edu.ups.sgrh.model.TipoHabitacion;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

/** Contenido del correo de confirmación (RF-13). */
class CorreoConfirmacionTest {

    private static void habitacion(Reserva reserva, String numero, String nombreTipo, String precio) {
        TipoHabitacion tipo = new TipoHabitacion();
        tipo.setNombre(nombreTipo);
        Habitacion habitacion = new Habitacion();
        habitacion.setNumero(numero);
        habitacion.setTipo(tipo);
        var asignada = reserva.agregarHabitacion(habitacion);
        asignada.agregarNoche(reserva.getFechaLlegada(), new BigDecimal(precio));
        asignada.agregarNoche(reserva.getFechaLlegada().plusDays(1), new BigDecimal(precio));
    }

    /** El plazo termina el 27/02/2030 a las 14:00: en ese instante todavía se puede cancelar sin penalidad. */
    @ParameterizedTest
    @CsvSource(delimiter = '|', value = {
            "2030-02-27T14:00:00-05:00 | Puede cancelar sin penalidad hasta el 27/02/2030 a las 14:00 (48 horas "
                    + "antes del check-in). Después, la penalidad es del 50 % de lo pagado.",
            "2030-02-27T14:00:01-05:00 | La cancelación tiene una penalidad del 50 % de lo pagado."
    })
    void incluyeTodosLosDatosDeLaReservaYLaPoliticaVigente(OffsetDateTime ahora, String politica) {
        ParametroHotel parametro = new ParametroHotel();
        parametro.setNombreHotel("Hotel\r\nAndino");
        parametro.setPorcentajeIva(new BigDecimal("15.00"));
        parametro.setHoraCheckIn(LocalTime.of(14, 0));
        parametro.setHorasSinPenalidad(48);
        parametro.setPorcentajePenalidad(new BigDecimal("50.00"));
        Cliente cliente = new Cliente();
        cliente.setCorreo("ana.prueba@example.com");
        cliente.setNombresRazonSocial("Persona Ficticia");
        Reserva reserva = new Reserva();
        reserva.setCodigo("RES-ABCD2345");
        reserva.setCliente(cliente);
        reserva.setParametro(parametro);
        reserva.setFechaLlegada(LocalDate.of(2030, 3, 1));
        reserva.setFechaSalida(LocalDate.of(2030, 3, 3));
        habitacion(reserva, "102", "Suite", "80.50");
        habitacion(reserva, "101", "Doble", "50.00");

        MensajeCorreo correo = CorreoConfirmacion.generar(reserva, reserva.getHabitaciones(), ahora);

        assertEquals("ana.prueba@example.com", correo.destinatario());
        assertEquals("Confirmación de la reserva RES-ABCD2345 - Hotel  Andino", correo.asunto());
        assertEquals("""
                Hotel  Andino

                Su reserva está confirmada.

                Código: RES-ABCD2345
                Llegada: 01/03/2030
                Salida: 03/03/2030
                Habitaciones: 101 (Doble), 102 (Suite)
                Total con IVA: USD 300.15

                Política de cancelación
                %s
                """.formatted(politica), correo.texto());
        assertFalse(correo.toString().contains("ana.prueba"));
        assertFalse(correo.toString().contains("RES-"));
    }
}
