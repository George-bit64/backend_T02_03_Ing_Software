package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.model.TipoIdentificacion;
import ec.edu.ups.sgrh.repository.HabitacionRepository;
import ec.edu.ups.sgrh.repository.HuespedRepository;
import ec.edu.ups.sgrh.repository.LineaAsientoRepository;
import ec.edu.ups.sgrh.repository.ReservaHabitacionRepository;
import ec.edu.ups.sgrh.request.AgrupacionOcupacion;
import ec.edu.ups.sgrh.response.HuespedRegistradoResponse;
import ec.edu.ups.sgrh.response.LibroDiarioResponse;
import ec.edu.ups.sgrh.response.LineaDiarioResponse;
import ec.edu.ups.sgrh.response.OcupacionPeriodoResponse;
import ec.edu.ups.sgrh.response.RegistroHuespedesResponse;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.EnumSet;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ReporteServiceImplTest {

    /** 29/12 en UTC, pero todavía 28/12 en el hotel. */
    private static final Clock RELOJ =
            Clock.fixed(Instant.parse("2026-12-29T03:00:00Z"), ZoneId.of("America/Guayaquil"));
    private static final LocalDate HOY = LocalDate.of(2026, 12, 28);

    private final LineaAsientoRepository lineas = mock(LineaAsientoRepository.class);
    private final HuespedRepository huespedes = mock(HuespedRepository.class);
    private final ReservaHabitacionRepository noches = mock(ReservaHabitacionRepository.class);
    private final HabitacionRepository habitaciones = mock(HabitacionRepository.class);
    private final ReporteServiceImpl service = new ReporteServiceImpl(lineas, huespedes, noches, habitaciones, RELOJ);

    private record Dia(LocalDate getFecha, long getNoches, BigDecimal getIngreso)
            implements ReservaHabitacionRepository.OcupacionDiaria {
    }

    private static void rechaza(Executable reporte) {
        assertEquals("hasta", assertThrows(ReglaNegocioException.class, reporte).getCampo());
    }

    @Test
    void elRangoTieneOrdenYHasta366Dias() {
        LocalDate desde = LocalDate.of(2024, 1, 1);
        for (LocalDate hasta : List.of(desde.minusDays(1), desde.plusDays(366))) {
            rechaza(() -> service.libroDiario(desde, hasta));
            rechaza(() -> service.registroHuespedes(desde, hasta));
            rechaza(() -> service.ocupacion(desde, hasta, AgrupacionOcupacion.DIARIA));
        }
        verifyNoInteractions(lineas, huespedes, noches, habitaciones);
        LocalDate ultimo = desde.plusDays(365);
        assertDoesNotThrow(() -> service.libroDiario(desde, ultimo));
        assertDoesNotThrow(() -> service.registroHuespedes(desde, ultimo));
        assertEquals(366, service.ocupacion(desde, ultimo, AgrupacionOcupacion.DIARIA).periodos().size());
        assertEquals(12, service.ocupacion(desde, ultimo, AgrupacionOcupacion.MENSUAL).periodos().size());
    }

    @Test
    void laOcupacionLlegaHastaHoyEnElHotel() {
        assertDoesNotThrow(() -> service.ocupacion(HOY, HOY, AgrupacionOcupacion.DIARIA));
        rechaza(() -> service.ocupacion(HOY, HOY.plusDays(1), AgrupacionOcupacion.DIARIA));
        verify(noches).sumarOcupacion(HOY, HOY, EnumSet.of(EstadoReserva.EN_CURSO, EstadoReserva.FINALIZADA),
                "America/Guayaquil");
    }

    @Test
    void elDiaDeEntradaEsElDelHotel() {
        service.registroHuespedes(HOY, HOY);
        verify(huespedes).buscarRegistro(OffsetDateTime.parse("2026-12-28T00:00:00-05:00"),
                OffsetDateTime.parse("2026-12-29T00:00:00-05:00"));
    }

    /** Dos días: 1 de 3 habitaciones a 100.00, y 3 de 3 por 200.01. */
    @Test
    void elTotalSeCalculaSobreLasSumasYNoPromediandoLasFilas() {
        when(habitaciones.count()).thenReturn(3L);
        when(noches.sumarOcupacion(HOY.minusDays(1), HOY, EnumSet.of(EstadoReserva.EN_CURSO,
                EstadoReserva.FINALIZADA), "America/Guayaquil")).thenReturn(List.of(new Dia(HOY, 3, new BigDecimal("200.01")),
                new Dia(HOY.minusDays(1), 1, new BigDecimal("100.00"))));
        var r = service.ocupacion(HOY.minusDays(1), HOY, AgrupacionOcupacion.DIARIA);
        assertEquals(List.of("2026-12-27 1/3 33.33 100.00 100.00 33.33", "2026-12-28 3/3 100.00 200.01 66.67 66.67"),
                r.periodos().stream().map(ReporteServiceImplTest::fila).toList());
        // Promediando las filas, la tarifa sería 83.34.
        assertEquals("null 4/6 66.67 300.01 75.00 50.00", fila(r.total()));
    }

    @Test
    void sinHabitacionesLosDivisoresCeroDanCero() {
        var r = service.ocupacion(HOY, HOY, AgrupacionOcupacion.MENSUAL);
        assertEquals("2026-12 0/0 0.00 0.00 0.00 0.00", fila(r.periodos().getFirst()));
        assertEquals("null 0/0 0.00 0.00 0.00 0.00", fila(r.total()));
    }

    private static String fila(OcupacionPeriodoResponse p) {
        return p.periodo() + " " + p.ocupadas() + "/" + p.disponibles() + " " + p.porcentajeOcupacion() + " "
                + p.ingresoNoches() + " " + p.tarifaPromedio() + " " + p.ingresoPorHabitacionDisponible();
    }

    private record Linea(LocalDate getFecha, Integer getNumero, String getCuentaCodigo, String getCuentaNombre,
                         String getDetalle, BigDecimal getDebe, BigDecimal getHaber)
            implements LineaAsientoRepository.LineaDiario {
    }

    private record Alojado(TipoIdentificacion getTipoIdentificacion, String getIdentificacion, String getNombres,
                           String getNacionalidad, String getHabitacion, OffsetDateTime getEntrada,
                           OffsetDateTime getSalida, LocalDate getSalidaPrevista)
            implements HuespedRepository.HuespedAlojado {
    }

    @Test
    void elLibroDiarioConservaElOrdenYSumaDebeYHaber() {
        BigDecimal cero = new BigDecimal("0.00");
        BigDecimal valor = new BigDecimal("20.10");
        BigDecimal otro = new BigDecimal("0.95");
        when(lineas.buscarLibroDiario(HOY.minusDays(1), HOY)).thenReturn(List.of(
                new Linea(HOY, 7, "1.1", "Caja", "Pago", valor, cero),
                new Linea(HOY, 7, "4.1", "Hospedaje", "Pago", cero, valor),
                new Linea(HOY, 8, "5.1", "Limpieza", "Gasto", otro, cero)));
        // La última línea no tiene su par: así se nota si los dos totales salen de la misma columna.
        assertThat(service.libroDiario(HOY.minusDays(1), HOY)).isEqualTo(new LibroDiarioResponse(HOY.minusDays(1),
                HOY, List.of(new LineaDiarioResponse(HOY, 7, "1.1", "Caja", "Pago", valor, cero),
                new LineaDiarioResponse(HOY, 7, "4.1", "Hospedaje", "Pago", cero, valor),
                new LineaDiarioResponse(HOY, 8, "5.1", "Limpieza", "Gasto", otro, cero)),
                new BigDecimal("21.05"), valor));
    }

    @Test
    void unLibroDiarioSinAsientosTieneTotalesEnCero() {
        assertThat(service.libroDiario(HOY, HOY)).isEqualTo(new LibroDiarioResponse(HOY, HOY, List.of(),
                new BigDecimal("0.00"), new BigDecimal("0.00")));
    }

    /** Las horas salen en la zona del hotel; quien sigue alojado no tiene salida real, pero sí prevista. */
    @Test
    void elRegistroDeHuespedesMuestraLasHorasDelHotel() {
        OffsetDateTime entrada = OffsetDateTime.parse("2026-12-29T02:30:00Z");
        when(huespedes.buscarRegistro(any(), any())).thenReturn(List.of(
                new Alojado(TipoIdentificacion.CEDULA, "ID-1", "Persona Uno", "Ecuatoriana", "101", entrada,
                        OffsetDateTime.parse("2026-12-29T04:59:00Z"), HOY.plusDays(1)),
                new Alojado(TipoIdentificacion.PASAPORTE, "ID-2", "Persona Dos", "Peruana", "102", entrada, null,
                        HOY.plusDays(3))));
        OffsetDateTime enHotel = OffsetDateTime.parse("2026-12-28T21:30:00-05:00");
        assertThat(service.registroHuespedes(HOY, HOY)).isEqualTo(new RegistroHuespedesResponse(HOY, HOY, List.of(
                new HuespedRegistradoResponse("CEDULA", "ID-1", "Persona Uno", "Ecuatoriana", "101", enHotel,
                        OffsetDateTime.parse("2026-12-28T23:59:00-05:00"), HOY.plusDays(1)),
                new HuespedRegistradoResponse("PASAPORTE", "ID-2", "Persona Dos", "Peruana", "102", enHotel, null,
                        HOY.plusDays(3))), 2));
    }
}
