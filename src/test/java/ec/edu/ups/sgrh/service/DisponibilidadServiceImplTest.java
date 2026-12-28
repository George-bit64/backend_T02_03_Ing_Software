package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.EstadoHabitacion;
import ec.edu.ups.sgrh.model.Habitacion;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.Tarifa;
import ec.edu.ups.sgrh.model.TipoHabitacion;
import ec.edu.ups.sgrh.repository.HabitacionRepository;
import ec.edu.ups.sgrh.repository.ParametroHotelRepository;
import ec.edu.ups.sgrh.repository.TarifaRepository;
import ec.edu.ups.sgrh.response.DisponibilidadResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageRequest;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DisponibilidadServiceImplTest {

    private static final LocalDate LLEGADA = LocalDate.of(2027, 7, 10);
    private static final LocalDate SALIDA = LocalDate.of(2027, 7, 12);
    private static final Clock RELOJ =
            Clock.fixed(Instant.parse("2026-12-28T15:00:00Z"), ZoneId.of("America/Guayaquil"));

    private ParametroHotelRepository parametros;
    private DisponibilidadServiceImpl service;

    @BeforeEach
    void preparar() {
        HabitacionRepository habitaciones = mock(HabitacionRepository.class);
        TarifaRepository tarifas = mock(TarifaRepository.class);
        parametros = mock(ParametroHotelRepository.class);
        service = new DisponibilidadServiceImpl(habitaciones, tarifas, parametros, RELOJ);

        TipoHabitacion doble = tipo("Doble", 2);
        TipoHabitacion triple = tipo("Triple", 3);
        TipoHabitacion sinTarifa = tipo("Suite", 10);
        List<Habitacion> libres = List.of(habitacion("101", doble), habitacion("102", triple),
                habitacion("103", sinTarifa), habitacion("104", doble));
        when(habitaciones.buscarLibres(LLEGADA, SALIDA)).thenReturn(libres);
        when(tarifas.buscarParaEstadia(anyCollection(), eq(LLEGADA), eq(SALIDA))).thenReturn(List.of(
                tarifa(doble, 1, 10, "50.00"), tarifa(triple, 1, 31, "90.00"), tarifa(sinTarifa, 1, 10, "200.00"),
                tarifa(doble, 11, 31, "70.00")));
        ParametroHotel parametro = new ParametroHotel();
        parametro.setPorcentajeIva(new BigDecimal("15.00"));
        when(parametros.findFirstByVigenteDesdeLessThanEqualOrderByVigenteDesdeDesc(any()))
                .thenReturn(Optional.of(parametro));
    }

    private static TipoHabitacion tipo(String nombre, int capacidad) {
        TipoHabitacion t = new TipoHabitacion();
        t.setId(UUID.randomUUID());
        t.setNombre(nombre);
        t.setCapacidadMaxima(capacidad);
        return t;
    }

    private static Habitacion habitacion(String numero, TipoHabitacion tipo) {
        Habitacion h = new Habitacion();
        h.setId(UUID.randomUUID());
        h.setNumero(numero);
        h.setTipo(tipo);
        h.setEstado(EstadoHabitacion.DISPONIBLE);
        return h;
    }

    private static Tarifa tarifa(TipoHabitacion tipo, int inicio, int fin, String precio) {
        Tarifa t = new Tarifa();
        t.setTipo(tipo);
        t.setFechaInicio(LocalDate.of(2027, 7, inicio));
        t.setFechaFin(LocalDate.of(2027, 7, fin));
        t.setPrecioNoche(new BigDecimal(precio));
        return t;
    }

    private List<String> numeros(int huespedes, int pagina, int tamano) {
        return service.consultar(LLEGADA, SALIDA, huespedes, PageRequest.of(pagina, tamano)).stream()
                .map(DisponibilidadResponse::numero).toList();
    }

    @Test
    void muestraTambienLasPequenasYExcluyeLasQueNoTienenTodasLasTarifas() {
        assertEquals(List.of("101", "102", "104"), numeros(5, 0, 20));
        DisponibilidadResponse d = service.consultar(LLEGADA, SALIDA, 1, PageRequest.of(0, 20)).getFirst();
        assertEquals(List.of(new BigDecimal("50.00"), new BigDecimal("70.00")),
                d.noches().stream().map(n -> n.precio()).toList());
        assertEquals(new BigDecimal("120.00"), d.subtotal());
        assertEquals(new BigDecimal("18.00"), d.iva());
        assertEquals(new BigDecimal("138.00"), d.total());
    }

    @Test
    void siLaSumaDeCapacidadesNoAlcanzaLaListaEsVacia() {
        assertEquals(3, numeros(7, 0, 20).size());
        assertTrue(numeros(8, 0, 20).isEmpty());
    }

    @Test
    void paginaDespuesDeSumarTodasLasCapacidades() {
        assertEquals(List.of("104"), numeros(7, 1, 2));
        assertTrue(numeros(7, 5, 2).isEmpty());
    }

    @Test
    void fechasInvalidasOSinParametrosIncumplenRegla() {
        PageRequest pagina = PageRequest.of(0, 20);
        assertEquals("llegada", assertThrows(ReglaNegocioException.class, () -> service.consultar(
                LocalDate.of(2026, 12, 27), SALIDA, 1, pagina)).getCampo());
        assertEquals("salida", assertThrows(ReglaNegocioException.class,
                () -> service.consultar(LLEGADA, LLEGADA, 1, pagina)).getCampo());
        when(parametros.findFirstByVigenteDesdeLessThanEqualOrderByVigenteDesdeDesc(any()))
                .thenReturn(Optional.empty());
        assertThrows(ReglaNegocioException.class, () -> service.consultar(LLEGADA, SALIDA, 1, pagina));
    }
}
