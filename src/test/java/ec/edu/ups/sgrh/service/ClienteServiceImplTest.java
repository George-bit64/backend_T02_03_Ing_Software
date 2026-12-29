package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.TipoIdentificacion;
import ec.edu.ups.sgrh.repository.ClienteRepository;
import ec.edu.ups.sgrh.request.ClienteRequest;
import ec.edu.ups.sgrh.response.ClienteResponse;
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
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ClienteServiceImplTest {

    private static final String CEDULA = "0102030400";

    private final UUID actor = UUID.randomUUID();

    private ClienteRepository repo;
    private RegistroBitacoraService bitacora;
    private ClienteServiceImpl service;

    @BeforeEach
    void preparar() {
        repo = mock(ClienteRepository.class);
        bitacora = mock(RegistroBitacoraService.class);
        service = new ClienteServiceImpl(repo, bitacora);
        when(repo.save(any(Cliente.class))).thenAnswer(inv -> {
            Cliente c = inv.getArgument(0);
            if (c.getId() == null) {
                c.setId(UUID.randomUUID());
            }
            return c;
        });
    }

    private static ClienteRequest request(TipoIdentificacion tipo, String identificacion) {
        return new ClienteRequest(tipo, identificacion, " Ana Prueba ", "Ecuatoriana", "0990000000",
                "ana.prueba@example.com", "Calle Ficticia 123", true);
    }

    private Cliente existente() {
        Cliente c = new Cliente();
        c.setId(UUID.randomUUID());
        c.setTipoIdentificacion(TipoIdentificacion.CEDULA);
        c.setIdentificacion(CEDULA);
        c.setNombresRazonSocial("Original");
        when(repo.findById(c.getId())).thenReturn(Optional.of(c));
        return c;
    }

    @Test
    void crearGuardaYRegistraBitacoraConElUuid() {
        ClienteResponse r = service.crear(request(TipoIdentificacion.CEDULA, CEDULA), actor);

        assertEquals(CEDULA, r.identificacion());
        assertEquals("Ana Prueba", r.nombresRazonSocial());
        assertTrue(r.consentimiento());
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "Cliente", r.id().toString());
    }

    @Test
    void pasaporteSeGuardaYSeComparaEnMayusculas() {
        assertEquals("AB123", service.crear(request(TipoIdentificacion.PASAPORTE, "ab123"), actor).identificacion());

        when(repo.existsByIdentificacion("AB123")).thenReturn(true);
        assertThrows(ConflictoException.class,
                () -> service.crear(request(TipoIdentificacion.PASAPORTE, "aB123"), actor));
    }

    @Test
    void identificacionInvalidaIncumpleReglaAlCrearYAlEditar() {
        Cliente c = existente();
        ClienteRequest invalido = request(TipoIdentificacion.CEDULA, "0102030405");

        ReglaNegocioException ex = assertThrows(ReglaNegocioException.class, () -> service.crear(invalido, actor));
        assertEquals("identificacion", ex.getCampo());
        assertFalse(ex.getMessage().contains("0102030405"));
        assertThrows(ReglaNegocioException.class, () -> service.actualizar(c.getId(), invalido, actor));

        assertEquals("Original", c.getNombresRazonSocial());
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void identificacionDuplicadaEsConflictoAlCrearYAlEditar() {
        Cliente c = existente();
        when(repo.existsByIdentificacion(CEDULA)).thenReturn(true);
        when(repo.existsByIdentificacionAndIdNot("0190001237001", c.getId())).thenReturn(true);

        ConflictoException ex = assertThrows(ConflictoException.class,
                () -> service.crear(request(TipoIdentificacion.CEDULA, CEDULA), actor));
        assertEquals("identificacion", ex.getCampo());
        assertThrows(ConflictoException.class,
                () -> service.actualizar(c.getId(), request(TipoIdentificacion.RUC, "0190001237001"), actor));
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void actualizarRectificaDatosYRegistraBitacora() {
        Cliente c = existente();

        ClienteResponse r = service.actualizar(c.getId(), request(TipoIdentificacion.RUC, "0102030400001"), actor);

        assertEquals("RUC", r.tipoIdentificacion());
        assertEquals("0102030400001", r.identificacion());
        assertEquals("Ana Prueba", r.nombresRazonSocial());
        verify(bitacora).registrar(actor, AccionBitacora.MODIFICAR, "Cliente", c.getId().toString());
    }

    @Test
    void listarFiltraSoloSiHayTextoYUsaOrdenFijo() {
        Cliente c = existente();
        PageRequest esperado = PageRequest.of(1, 5, Sort.by("nombresRazonSocial", "id"));
        PageRequest pedido = PageRequest.of(1, 5, Sort.by("telefono"));
        when(repo.findAll(esperado)).thenReturn(new PageImpl<>(List.of(c, c)));
        when(repo.buscar("orig", esperado)).thenReturn(new PageImpl<>(List.of(c)));

        assertEquals(2, service.listar(null, pedido).size());
        assertEquals(2, service.listar("  ", pedido).size());
        assertEquals(1, service.listar(" orig ", pedido).size());
    }

    @Test
    void clienteInexistenteNoSeEncuentra() {
        UUID id = UUID.randomUUID();
        assertThrows(RecursoNoEncontradoException.class, () -> service.obtener(id));
        assertThrows(RecursoNoEncontradoException.class,
                () -> service.actualizar(id, request(TipoIdentificacion.CEDULA, CEDULA), actor));
    }

    @Test
    void ningunToStringMuestraDatosPersonales() {
        ClienteRequest request = request(TipoIdentificacion.CEDULA, CEDULA);
        ClienteResponse response = service.crear(request, actor);
        Cliente entidad = existente();
        entidad.setCorreo("ana.prueba@example.com");

        for (Object o : List.of(request, response, entidad)) {
            for (String dato : List.of(CEDULA, "Ana", "Original", "0990000000", "example.com", "Ficticia")) {
                assertFalse(o.toString().contains(dato), o.getClass().getSimpleName());
            }
        }
    }

    @Test
    void obtenerDevuelveTodosLosDatosDelCliente() {
        Cliente c = existente();
        c.setNacionalidad("Ecuatoriana");
        c.setTelefono("0990000000");
        c.setCorreo("ana.prueba@example.com");
        c.setDireccion("Calle Ficticia 123");
        c.setConsentimiento(true);
        assertThat(service.obtener(c.getId())).isEqualTo(new ClienteResponse(c.getId(), "CEDULA", CEDULA, "Original",
                "Ecuatoriana", "0990000000", "ana.prueba@example.com", "Calle Ficticia 123", true));
        verifyNoInteractions(bitacora);
    }
}
