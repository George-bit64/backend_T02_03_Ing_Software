package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.model.TipoHabitacion;
import ec.edu.ups.sgrh.repository.TipoHabitacionRepository;
import ec.edu.ups.sgrh.request.TipoHabitacionRequest;
import ec.edu.ups.sgrh.response.TipoHabitacionResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class TipoHabitacionServiceImplTest {

    private final UUID actor = UUID.randomUUID();
    private final UUID id = UUID.randomUUID();

    private TipoHabitacionRepository repo;
    private RegistroBitacoraService bitacora;
    private TipoHabitacionServiceImpl service;
    private TipoHabitacion existente;

    @BeforeEach
    void preparar() {
        repo = mock(TipoHabitacionRepository.class);
        bitacora = mock(RegistroBitacoraService.class);
        service = new TipoHabitacionServiceImpl(repo, bitacora);
        existente = new TipoHabitacion();
        existente.setId(id);
        existente.setNombre("Simple");
        when(repo.findById(id)).thenReturn(Optional.of(existente));
        when(repo.save(any(TipoHabitacion.class))).thenAnswer(inv -> {
            TipoHabitacion t = inv.getArgument(0);
            if (t.getId() == null) {
                t.setId(UUID.randomUUID());
            }
            return t;
        });
    }

    private static TipoHabitacionRequest request(String nombre) {
        return new TipoHabitacionRequest(nombre, 2, " Dos camas ");
    }

    @Test
    void crearYEditarGuardanYRegistranBitacora() {
        TipoHabitacionResponse creado = service.crear(request(" Doble "), actor);
        assertEquals("Doble", creado.nombre());
        assertEquals("Dos camas", creado.descripcion());
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "TipoHabitacion", creado.id().toString());

        assertEquals("Triple", service.actualizar(id, request("Triple"), actor).nombre());
        verify(bitacora).registrar(actor, AccionBitacora.MODIFICAR, "TipoHabitacion", id.toString());
    }

    @Test
    void nombreDuplicadoEsConflictoAlCrearYAlEditar() {
        when(repo.existsByNombreIgnoreCase("Doble")).thenReturn(true);
        when(repo.existsByNombreIgnoreCaseAndIdNot("Doble", id)).thenReturn(true);

        assertEquals("nombre", assertThrows(ConflictoException.class,
                () -> service.crear(request("Doble "), actor)).getCampo());
        assertThrows(ConflictoException.class, () -> service.actualizar(id, request("Doble"), actor));

        assertEquals("Simple", existente.getNombre());
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void listarUsaOrdenFijoYObtenerExigeQueExista() {
        when(repo.findAll(PageRequest.of(0, 5, Sort.by("nombre")))).thenReturn(new PageImpl<>(List.of(existente)));

        assertEquals(1, service.listar(PageRequest.of(0, 5, Sort.by("otro"))).size());
        assertEquals(id, service.obtener(id).id());
        assertThrows(RecursoNoEncontradoException.class, () -> service.obtener(UUID.randomUUID()));
    }

    @Test
    void obtenerYListarDevuelvenTodosLosDatosDelTipo() {
        existente.setCapacidadMaxima(1);
        existente.setDescripcion("Una cama");
        when(repo.findAll(PageRequest.of(1, 5, Sort.by("nombre")))).thenReturn(new PageImpl<>(List.of(existente)));
        TipoHabitacionResponse esperado = new TipoHabitacionResponse(id, "Simple", 1, "Una cama");
        assertThat(service.obtener(id)).isEqualTo(esperado);
        assertThat(service.listar(PageRequest.of(1, 5, Sort.by("capacidadMaxima")))).containsExactly(esperado);
    }
}
