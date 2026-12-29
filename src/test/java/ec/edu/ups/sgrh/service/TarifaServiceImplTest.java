package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.Tarifa;
import ec.edu.ups.sgrh.model.TipoHabitacion;
import ec.edu.ups.sgrh.repository.TarifaRepository;
import ec.edu.ups.sgrh.repository.TipoHabitacionRepository;
import ec.edu.ups.sgrh.request.TarifaRequest;
import ec.edu.ups.sgrh.response.TarifaResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TarifaServiceImplTest {

    private static final LocalDate INICIO = LocalDate.of(2027, 7, 1);
    private static final LocalDate FIN = LocalDate.of(2027, 7, 31);

    private final UUID actor = UUID.randomUUID();
    private final UUID tipoId = UUID.randomUUID();

    private TarifaRepository repo;
    private RegistroBitacoraService bitacora;
    private TarifaServiceImpl service;

    @BeforeEach
    void preparar() {
        repo = mock(TarifaRepository.class);
        TipoHabitacionRepository tipos = mock(TipoHabitacionRepository.class);
        bitacora = mock(RegistroBitacoraService.class);
        service = new TarifaServiceImpl(repo, tipos, bitacora);
        TipoHabitacion tipo = new TipoHabitacion();
        tipo.setId(tipoId);
        when(tipos.findById(tipoId)).thenReturn(Optional.of(tipo));
        when(repo.save(any(Tarifa.class))).thenAnswer(inv -> {
            Tarifa t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId(UUID.randomUUID());
            }
            return t;
        });
    }

    private TarifaRequest request(LocalDate inicio, LocalDate fin) {
        return new TarifaRequest(tipoId, " Alta ", inicio, fin, new BigDecimal("85.5"));
    }

    private Tarifa existente() {
        Tarifa t = new Tarifa();
        t.setId(UUID.randomUUID());
        when(repo.findById(t.getId())).thenReturn(Optional.of(t));
        return t;
    }

    @Test
    void crearGuardaPrecioConDosDecimalesYRegistraBitacora() {
        TarifaResponse r = service.crear(request(INICIO, FIN), actor);

        assertEquals(new BigDecimal("85.50"), r.precioNoche());
        assertEquals("Alta", r.temporada());
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "Tarifa", r.id().toString());
    }

    @Test
    void unSoloDiaEsValidoYFinAnteriorAlInicioNo() {
        assertEquals(INICIO, service.crear(request(INICIO, INICIO), actor).fechaFin());

        ReglaNegocioException ex = assertThrows(ReglaNegocioException.class,
                () -> service.crear(request(INICIO, INICIO.minusDays(1)), actor));
        assertEquals("fechaFin", ex.getCampo());
    }

    @Test
    void tipoInexistenteIncumpleRegla() {
        TarifaRequest request = new TarifaRequest(UUID.randomUUID(), "Alta", INICIO, FIN, BigDecimal.TEN);
        assertEquals("tipoId", assertThrows(ReglaNegocioException.class,
                () -> service.crear(request, actor)).getCampo());
    }

    @Test
    void superponerseConOtraEsConflictoPeroConsigoMismaNo() {
        Tarifa tarifa = existente();
        UUID otra = UUID.randomUUID();
        when(repo.buscarSuperpuestas(tipoId, INICIO, FIN)).thenReturn(List.of(otra, tarifa.getId()));

        assertEquals("fechaInicio", assertThrows(ConflictoException.class,
                () -> service.crear(request(INICIO, FIN), actor)).getCampo());
        assertThrows(ConflictoException.class, () -> service.actualizar(tarifa.getId(), request(INICIO, FIN), actor));
        assertNull(tarifa.getFechaInicio());
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);

        when(repo.buscarSuperpuestas(tipoId, INICIO, FIN)).thenReturn(List.of(tarifa.getId()));
        assertEquals(FIN, service.actualizar(tarifa.getId(), request(INICIO, FIN), actor).fechaFin());
        verify(bitacora).registrar(actor, AccionBitacora.MODIFICAR, "Tarifa", tarifa.getId().toString());
    }

    @Test
    void listarUsaOrdenFijoYObtenerExigeQueExista() {
        when(repo.buscar(tipoId, PageRequest.of(0, 5, Sort.by("tipo.nombre", "fechaInicio"))))
                .thenReturn(new PageImpl<>(List.of()));

        assertEquals(0, service.listar(tipoId, PageRequest.of(0, 5, Sort.by("otro"))).size());
        assertThrows(RecursoNoEncontradoException.class, () -> service.obtener(UUID.randomUUID()));
    }

    @Test
    void obtenerYListarDevuelvenTodosLosDatosDeLaTarifa() {
        TipoHabitacion tipo = new TipoHabitacion();
        tipo.setId(tipoId);
        Tarifa t = existente();
        t.setTipo(tipo);
        t.setTemporada("Alta");
        t.setFechaInicio(INICIO);
        t.setFechaFin(FIN);
        t.setPrecioNoche(new BigDecimal("85.50"));
        when(repo.buscar(null, PageRequest.of(1, 5, Sort.by("tipo.nombre", "fechaInicio"))))
                .thenReturn(new PageImpl<>(List.of(t)));
        TarifaResponse esperada =
                new TarifaResponse(t.getId(), tipoId, "Alta", INICIO, FIN, new BigDecimal("85.50"));
        assertThat(service.obtener(t.getId())).isEqualTo(esperada);
        assertThat(service.listar(null, PageRequest.of(1, 5, Sort.by("precioNoche")))).containsExactly(esperada);
    }

    /** Todo se valida antes de tocar la entidad: JPA guardaría los cambios aunque se rechace. */
    @Test
    void unaEdicionRechazadaNoCambiaLaTarifa() {
        Tarifa t = existente();
        t.setTemporada("Baja");
        t.setPrecioNoche(new BigDecimal("40.00"));
        TarifaRequest sinTipo = new TarifaRequest(UUID.randomUUID(), "Alta", INICIO, FIN, BigDecimal.TEN);
        for (TarifaRequest invalida : List.of(sinTipo, request(FIN, INICIO))) {
            assertThatExceptionOfType(ReglaNegocioException.class)
                    .isThrownBy(() -> service.actualizar(t.getId(), invalida, actor));
        }
        assertThat(t).extracting(Tarifa::getTemporada, Tarifa::getPrecioNoche, Tarifa::getFechaInicio)
                .containsExactly("Baja", new BigDecimal("40.00"), null);
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);
    }
}
