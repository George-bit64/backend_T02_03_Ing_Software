package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.model.EstadoFactura;
import ec.edu.ups.sgrh.model.EstadoReserva;
import ec.edu.ups.sgrh.repository.ClienteRepository;
import ec.edu.ups.sgrh.repository.ReservaHabitacionRepository;
import ec.edu.ups.sgrh.repository.ReservaRepository;
import ec.edu.ups.sgrh.response.HistorialClienteResponse;
import ec.edu.ups.sgrh.response.HistorialReservaResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/** Historial de reservas de un cliente (RF-07). */
class HistorialClienteServiceImplTest {

    private static final LocalDate LLEGADA = LocalDate.of(2026, 12, 20);

    private final UUID clienteId = UUID.randomUUID();
    private final ClienteRepository clientes = mock(ClienteRepository.class);
    private final ReservaRepository reservas = mock(ReservaRepository.class);
    private final ReservaHabitacionRepository asignadas = mock(ReservaHabitacionRepository.class);
    private final HistorialClienteServiceImpl service =
            new HistorialClienteServiceImpl(clientes, reservas, asignadas);

    private record Fila(UUID getId, String getCodigo, LocalDate getFechaLlegada, LocalDate getFechaSalida,
                        EstadoReserva getEstado, BigDecimal getFacturado)
            implements ReservaRepository.ReservaFacturada {
    }

    private record Totales(long getReservas, long getEnEstado, BigDecimal getFacturado)
            implements ReservaRepository.TotalesCliente {
    }

    private record Numero(UUID getReservaId, String getNumero) implements ReservaHabitacionRepository.NumeroAsignado {
    }

    @BeforeEach
    void preparar() {
        when(clientes.existsById(clienteId)).thenReturn(true);
    }

    private static Fila fila(String codigo, EstadoReserva estado, String facturado) {
        return new Fila(UUID.randomUUID(), codigo, LLEGADA, LLEGADA.plusDays(2), estado, new BigDecimal(facturado));
    }

    private void conDatos(int pagina, List<ReservaRepository.ReservaFacturada> filas, Totales totales) {
        when(reservas.buscarHistorial(clienteId, EstadoFactura.AUTORIZADA, PageRequest.of(pagina, 5)))
                .thenReturn(filas);
        when(reservas.sumarHistorial(clienteId, EstadoReserva.NO_SHOW, EstadoFactura.AUTORIZADA)).thenReturn(totales);
    }

    @Test
    void cadaReservaLlevaSusHabitacionesYLosTotalesSonDeTodoElHistorial() {
        Fila facturada = fila("RES-A", EstadoReserva.FINALIZADA, "230.00");
        Fila sinFactura = fila("RES-B", EstadoReserva.NO_SHOW, "0");
        conDatos(1, List.of(facturada, sinFactura), new Totales(12, 3, new BigDecimal("1500.50")));
        when(asignadas.buscarNumeros(List.of(facturada.getId(), sinFactura.getId()))).thenReturn(List.of(
                new Numero(facturada.getId(), "101"), new Numero(sinFactura.getId(), "101"),
                new Numero(facturada.getId(), "102")));

        // El orden pedido se ignora: siempre de la llegada más reciente a la más antigua.
        HistorialClienteResponse r = service.obtener(clienteId, PageRequest.of(1, 5, Sort.by("codigo")));

        assertThat(r).isEqualTo(new HistorialClienteResponse(List.of(
                new HistorialReservaResponse("RES-A", LLEGADA, LLEGADA.plusDays(2), List.of("101", "102"),
                        "FINALIZADA", new BigDecimal("230.00")),
                new HistorialReservaResponse("RES-B", LLEGADA, LLEGADA.plusDays(2), List.of("101"),
                        "NO_SHOW", new BigDecimal("0.00"))),
                12, 3, new BigDecimal("1500.50")));
    }

    /** Una página después de la última: sin filas, pero con los totales. */
    @Test
    void unaPaginaVaciaConservaLosTotalesYNoBuscaHabitaciones() {
        conDatos(9, List.of(), new Totales(12, 3, new BigDecimal("1500.50")));
        assertThat(service.obtener(clienteId, PageRequest.of(9, 5)))
                .isEqualTo(new HistorialClienteResponse(List.of(), 12, 3, new BigDecimal("1500.50")));
        verifyNoInteractions(asignadas);
    }

    @Test
    void unClienteSinReservasTieneTotalesEnCero() {
        conDatos(0, List.of(), new Totales(0, 0, BigDecimal.ZERO));
        assertThat(service.obtener(clienteId, PageRequest.of(0, 5)))
                .isEqualTo(new HistorialClienteResponse(List.of(), 0, 0, new BigDecimal("0.00")));
    }

    @Test
    void unClienteInexistenteNoSeEncuentra() {
        assertThatExceptionOfType(RecursoNoEncontradoException.class)
                .isThrownBy(() -> service.obtener(UUID.randomUUID(), PageRequest.of(0, 5)))
                .withMessage("El cliente no existe");
        verifyNoInteractions(reservas, asignadas);
    }
}
