package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.EstadoHabitacion;
import ec.edu.ups.sgrh.model.Habitacion;
import ec.edu.ups.sgrh.model.TipoHabitacion;
import ec.edu.ups.sgrh.repository.HabitacionRepository;
import ec.edu.ups.sgrh.repository.TipoHabitacionRepository;
import ec.edu.ups.sgrh.request.HabitacionRequest;
import ec.edu.ups.sgrh.response.HabitacionResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class HabitacionServiceImplTest {

    private final UUID actor = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();
    private final UUID tipoId = UUID.randomUUID();

    private HabitacionRepository repo;
    private RegistroBitacoraService bitacora;
    private HabitacionServiceImpl service;
    private Habitacion existente;

    @BeforeEach
    void preparar() {
        repo = mock(HabitacionRepository.class);
        TipoHabitacionRepository tipos = mock(TipoHabitacionRepository.class);
        bitacora = mock(RegistroBitacoraService.class);
        service = new HabitacionServiceImpl(repo, tipos, bitacora);
        TipoHabitacion tipo = new TipoHabitacion();
        tipo.setId(tipoId);
        when(tipos.findById(tipoId)).thenReturn(Optional.of(tipo));
        existente = new Habitacion();
        existente.setId(id);
        existente.setTipo(tipo);
        existente.setNumero("101");
        existente.setEstado(EstadoHabitacion.DISPONIBLE);
        when(repo.findById(id)).thenReturn(Optional.of(existente));
        when(repo.buscarConBloqueo(id)).thenReturn(Optional.of(existente));
        when(repo.save(any(Habitacion.class))).thenAnswer(inv -> {
            Habitacion h = inv.getArgument(0);
            if (h.getId() == null) {
                h.setId(UUID.randomUUID());
            }
            return h;
        });
    }

    @Test
    void crearQuedaDisponibleYRegistraBitacora() {
        HabitacionResponse r = service.crear(new HabitacionRequest(tipoId, " 201 ", 2), actor);

        assertEquals("201", r.numero());
        assertEquals("DISPONIBLE", r.estado());
        assertEquals(tipoId, r.tipoId());
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "Habitacion", r.id().toString());
    }

    @ParameterizedTest
    @EnumSource(EstadoHabitacion.class)
    void editarNoCambiaElEstado(EstadoHabitacion estado) {
        existente.setEstado(estado);

        HabitacionResponse r = service.actualizar(id, new HabitacionRequest(tipoId, "102", 1), actor);

        assertEquals("102", r.numero());
        assertEquals(estado.name(), r.estado());
        verify(bitacora).registrar(actor, AccionBitacora.MODIFICAR, "Habitacion", id.toString());
    }

    @Test
    void numeroDuplicadoOTipoInexistenteSeRechazan() {
        when(repo.existsByNumero("101")).thenReturn(true);
        when(repo.existsByNumeroAndIdNot("201", id)).thenReturn(true);
        HabitacionRequest sinTipo = new HabitacionRequest(UUID.randomUUID(), "301", 3);

        assertEquals("numero", assertThrows(ConflictoException.class,
                () -> service.crear(new HabitacionRequest(tipoId, "101", 1), actor)).getCampo());
        assertThrows(ConflictoException.class,
                () -> service.actualizar(id, new HabitacionRequest(tipoId, "201", 1), actor));
        assertEquals("tipoId", assertThrows(ReglaNegocioException.class,
                () -> service.crear(sinTipo, actor)).getCampo());
        assertThrows(ReglaNegocioException.class, () -> service.actualizar(id, sinTipo, actor));

        assertEquals("101", existente.getNumero());
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void mantenimientoIdaYVueltaRegistraCadaCambio() {
        assertEquals("MANTENIMIENTO", service.cambiarMantenimiento(id, true, actor).estado());
        assertEquals("DISPONIBLE", service.cambiarMantenimiento(id, false, actor).estado());

        verify(bitacora).registrar(actor, AccionBitacora.INICIAR_MANTENIMIENTO, "Habitacion", id.toString());
        verify(bitacora).registrar(actor, AccionBitacora.TERMINAR_MANTENIMIENTO, "Habitacion", id.toString());
    }

    @ParameterizedTest
    @CsvSource({"OCUPADA,true", "EN_LIMPIEZA,true", "MANTENIMIENTO,true",
            "OCUPADA,false", "EN_LIMPIEZA,false", "DISPONIBLE,false"})
    void otrasTransicionesSonConflicto(EstadoHabitacion estado, boolean mantenimiento) {
        existente.setEstado(estado);

        assertThrows(ConflictoException.class, () -> service.cambiarMantenimiento(id, mantenimiento, actor));

        assertEquals(estado, existente.getEstado());
        verifyNoInteractions(bitacora);
    }

    @Test
    void listarAplicaFiltrosYOrdenFijo() {
        PageRequest pagina = PageRequest.of(0, 5, Sort.by("piso", "numero"));
        when(repo.buscar(null, null, pagina)).thenReturn(new PageImpl<>(List.of(existente, existente)));
        when(repo.buscar(tipoId, EstadoHabitacion.OCUPADA, pagina)).thenReturn(new PageImpl<>(List.of(existente)));

        assertEquals(2, service.listar(null, null, PageRequest.of(0, 5)).size());
        assertEquals(1, service.listar(tipoId, "OCUPADA", PageRequest.of(0, 5, Sort.by("otro"))).size());
    }

    @Test
    void habitacionInexistenteNoSeEncuentra() {
        UUID otra = UUID.randomUUID();
        assertThrows(RecursoNoEncontradoException.class, () -> service.obtener(otra));
        assertThrows(RecursoNoEncontradoException.class, () -> service.cambiarMantenimiento(otra, true, actor));
    }

    @ParameterizedTest
    @EnumSource(EstadoHabitacion.class)
    void soloTerminaLaLimpiezaDeUnaHabitacionEnLimpieza(EstadoHabitacion estado) {
        existente.setEstado(estado);
        when(repo.buscarConBloqueo(id)).thenReturn(Optional.of(existente));
        when(repo.save(existente)).thenReturn(existente);
        if (estado == EstadoHabitacion.EN_LIMPIEZA) {
            assertEquals("DISPONIBLE", service.terminarLimpieza(id, actor).estado());
            verify(bitacora).registrar(actor, AccionBitacora.TERMINAR_LIMPIEZA, "Habitacion", id.toString());
        } else {
            assertThrows(ConflictoException.class, () -> service.terminarLimpieza(id, actor));
            assertEquals(estado, existente.getEstado());
        }
    }

    @Test
    void obtenerDevuelveTodosLosDatosDeLaHabitacion() {
        existente.setPiso(1);
        existente.setEstado(EstadoHabitacion.MANTENIMIENTO);
        assertThat(service.obtener(id)).isEqualTo(new HabitacionResponse(id, tipoId, "101", 1, "MANTENIMIENTO"));
        verifyNoInteractions(bitacora);
    }

    /** Un check-in simultáneo también cambia el estado: se lee con la fila ya bloqueada. */
    @Test
    void cambiarDeEstadoBloqueaLaHabitacionAntesDeGuardar() {
        service.cambiarMantenimiento(id, true, actor);
        existente.setEstado(EstadoHabitacion.EN_LIMPIEZA);
        service.terminarLimpieza(id, actor);
        InOrder orden = inOrder(repo, bitacora);
        for (String accion : List.of(AccionBitacora.INICIAR_MANTENIMIENTO, AccionBitacora.TERMINAR_LIMPIEZA)) {
            orden.verify(repo).buscarConBloqueo(id);
            orden.verify(repo).save(existente);
            orden.verify(bitacora).registrar(actor, accion, "Habitacion", id.toString());
        }
        verify(repo, never()).findById(any());
    }

    @Test
    void terminarLaLimpiezaDeUnaHabitacionInexistenteNoSeEncuentra() {
        assertThatExceptionOfType(RecursoNoEncontradoException.class)
                .isThrownBy(() -> service.terminarLimpieza(UUID.randomUUID(), actor))
                .withMessage("La habitación no existe");
        verifyNoInteractions(bitacora);
    }
}
