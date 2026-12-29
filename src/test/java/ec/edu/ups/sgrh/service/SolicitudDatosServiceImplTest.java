package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.model.Cliente;
import ec.edu.ups.sgrh.model.EstadoSolicitud;
import ec.edu.ups.sgrh.model.SolicitudDatos;
import ec.edu.ups.sgrh.model.TipoSolicitud;
import ec.edu.ups.sgrh.repository.ClienteRepository;
import ec.edu.ups.sgrh.repository.SolicitudDatosRepository;
import ec.edu.ups.sgrh.request.SolicitudDatosRequest;
import ec.edu.ups.sgrh.response.SolicitudDatosResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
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

class SolicitudDatosServiceImplTest {

    /** 29/12 en UTC, pero todavía 28/12 en el hotel. */
    private static final Clock RELOJ =
            Clock.fixed(Instant.parse("2026-12-29T03:00:00Z"), ZoneId.of("America/Guayaquil"));

    private final UUID actor = UUID.randomUUID();
    private final UUID clienteId = UUID.randomUUID();

    private SolicitudDatosRepository repo;
    private ClienteRepository clientes;
    private RegistroBitacoraService bitacora;
    private SolicitudDatosServiceImpl service;

    @BeforeEach
    void preparar() {
        repo = mock(SolicitudDatosRepository.class);
        clientes = mock(ClienteRepository.class);
        bitacora = mock(RegistroBitacoraService.class);
        service = new SolicitudDatosServiceImpl(repo, clientes, bitacora, RELOJ);
        when(clientes.findById(clienteId)).thenReturn(Optional.of(new Cliente()));
        when(repo.save(any(SolicitudDatos.class))).thenAnswer(inv -> {
            SolicitudDatos s = inv.getArgument(0);
            if (s.getId() == null) {
                s.setId(UUID.randomUUID());
            }
            return s;
        });
    }

    private SolicitudDatos existente(EstadoSolicitud estado) {
        SolicitudDatos s = new SolicitudDatos();
        s.setId(UUID.randomUUID());
        s.setTipo(TipoSolicitud.ELIMINACION);
        s.setFecha(LocalDate.of(2026, 12, 1));
        s.setEstado(estado);
        when(repo.findByIdAndClienteId(s.getId(), clienteId)).thenReturn(Optional.of(s));
        return s;
    }

    @Test
    void registrarEliminacionQuedaPendienteYNoTocaAlCliente() {
        SolicitudDatosResponse r = service.registrar(clienteId, new SolicitudDatosRequest(TipoSolicitud.ELIMINACION),
                actor);

        assertEquals("PENDIENTE", r.estado());
        assertEquals("ELIMINACION", r.tipo());
        assertEquals(LocalDate.of(2026, 12, 28), r.fecha());
        assertEquals(clienteId, r.clienteId());
        verify(clientes, never()).save(any());
        verify(clientes, never()).delete(any());
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "SolicitudDatos", r.id().toString());
    }

    @Test
    void atenderCambiaElEstadoYRegistraBitacora() {
        SolicitudDatos s = existente(EstadoSolicitud.PENDIENTE);

        assertEquals("ATENDIDA", service.atender(clienteId, s.getId(), actor).estado());

        verify(clientes, never()).delete(any());
        verify(bitacora).registrar(actor, AccionBitacora.MODIFICAR, "SolicitudDatos", s.getId().toString());
    }

    @Test
    void atenderDosVecesEsConflicto() {
        SolicitudDatos s = existente(EstadoSolicitud.ATENDIDA);

        assertThrows(ConflictoException.class, () -> service.atender(clienteId, s.getId(), actor));
        verifyNoInteractions(bitacora);
    }

    @Test
    void clienteOSolicitudInexistenteNoSeEncuentra() {
        UUID otro = UUID.randomUUID();
        SolicitudDatos s = existente(EstadoSolicitud.PENDIENTE);

        assertThrows(RecursoNoEncontradoException.class,
                () -> service.registrar(otro, new SolicitudDatosRequest(TipoSolicitud.RECTIFICACION), actor));
        assertThrows(RecursoNoEncontradoException.class, () -> service.listar(otro, PageRequest.of(0, 20)));
        assertThrows(RecursoNoEncontradoException.class, () -> service.atender(otro, s.getId(), actor));
        verifyNoInteractions(bitacora);
    }

    @Test
    void listarDevuelveLasDelClienteDeLaMasRecienteALaMasAntigua() {
        SolicitudDatos s = existente(EstadoSolicitud.ATENDIDA);
        when(clientes.existsById(clienteId)).thenReturn(true);
        when(repo.findByClienteId(clienteId, PageRequest.of(1, 5, Sort.by(Sort.Order.desc("fecha"),
                Sort.Order.asc("id"))))).thenReturn(new PageImpl<>(List.of(s)));
        assertThat(service.listar(clienteId, PageRequest.of(1, 5, Sort.by("estado")))).containsExactly(
                new SolicitudDatosResponse(s.getId(), clienteId, "ELIMINACION", LocalDate.of(2026, 12, 1),
                        "ATENDIDA"));
    }
}
