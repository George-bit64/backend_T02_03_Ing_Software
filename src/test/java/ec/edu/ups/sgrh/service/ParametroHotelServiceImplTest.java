package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.model.ParametroHotel;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.ParametroHotelRepository;
import ec.edu.ups.sgrh.repository.UsuarioRepository;
import ec.edu.ups.sgrh.request.ParametroHotelRequest;
import ec.edu.ups.sgrh.response.ParametroHotelResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ParametroHotelServiceImplTest {

    private static final ZoneId ZONA = ZoneId.of("America/Guayaquil");
    private final Instant ahora = Instant.parse("2026-12-21T23:30:00Z");
    private final UUID actor = UUID.randomUUID();

    private ParametroHotelRepository repo;
    private UsuarioRepository usuarioRepo;
    private RegistroBitacoraService bitacora;
    private ParametroHotelServiceImpl service;

    @BeforeEach
    void preparar() {
        repo = mock(ParametroHotelRepository.class);
        usuarioRepo = mock(UsuarioRepository.class);
        bitacora = mock(RegistroBitacoraService.class);
        Usuario admin = new Usuario();
        admin.setId(actor);
        when(usuarioRepo.getReferenceById(actor)).thenReturn(admin);
        when(repo.save(any(ParametroHotel.class))).thenAnswer(inv -> {
            ParametroHotel p = inv.getArgument(0);
            p.setId(UUID.randomUUID());
            return p;
        });
        service = new ParametroHotelServiceImpl(repo, usuarioRepo, bitacora, Clock.fixed(ahora, ZONA));
    }

    private static ParametroHotelRequest request(BigDecimal anticipo) {
        return new ParametroHotelRequest("Hotel Andino", "0190012345001", new BigDecimal("15"),
                LocalTime.of(14, 0), LocalTime.of(12, 0), 48, new BigDecimal("50"), anticipo,
                new BigDecimal("50"));
    }

    @Test
    void cadaCambioCreaUnaVersionNuevaVigenteDesdeAhora() {
        ParametroHotelResponse r = service.crearVersion(request(new BigDecimal("40")), actor);

        ArgumentCaptor<ParametroHotel> captor = ArgumentCaptor.forClass(ParametroHotel.class);
        verify(repo).save(captor.capture());
        ParametroHotel guardado = captor.getValue();
        assertEquals(OffsetDateTime.ofInstant(ahora, ZONA), guardado.getVigenteDesde());
        assertEquals(actor, r.usuarioId());
        assertEquals(new BigDecimal("15.00"), r.porcentajeIva());
        assertEquals(new BigDecimal("40.00"), r.porcentajeAnticipo());
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "ParametroHotel", r.id().toString());
        // Nunca se modifica una versión existente: solo se inserta.
        verify(repo, never()).findById(any());
    }

    @Test
    void anticipoOmitidoUsaTreintaPorCiento() {
        ParametroHotelResponse r = service.crearVersion(request(null), actor);
        assertEquals(new BigDecimal("30.00"), r.porcentajeAnticipo());
    }

    @Test
    void vigenteEsLaVersionMasRecienteHastaAhora() {
        ParametroHotel p = new ParametroHotel();
        p.setId(UUID.randomUUID());
        p.setUsuario(usuarioRepo.getReferenceById(actor));
        p.setVigenteDesde(OffsetDateTime.ofInstant(ahora.minusSeconds(60), ZONA));
        when(repo.findFirstByVigenteDesdeLessThanEqualOrderByVigenteDesdeDesc(OffsetDateTime.ofInstant(ahora, ZONA)))
                .thenReturn(Optional.of(p));
        assertEquals(p.getId(), service.obtenerVigente().id());
    }

    @Test
    void sinParametrosDevuelveNoEncontrado() {
        when(repo.findFirstByVigenteDesdeLessThanEqualOrderByVigenteDesdeDesc(any())).thenReturn(Optional.empty());
        assertThrows(RecursoNoEncontradoException.class, () -> service.obtenerVigente());
    }

    @Test
    void historialDevuelveTodasLasVersiones() {
        ParametroHotel v1 = version("30.00", 7200);
        ParametroHotel v2 = version("40.00", 60);
        when(repo.findAllByOrderByVigenteDesdeDesc(PageRequest.of(1, 20))).thenReturn(new PageImpl<>(List.of(v2, v1)));
        assertThat(service.listarHistorial(PageRequest.of(1, 20, Sort.by("ruc"))))
                .extracting(ParametroHotelResponse::id, ParametroHotelResponse::porcentajeAnticipo,
                        ParametroHotelResponse::vigenteDesde)
                .containsExactly(tuple(v2.getId(), new BigDecimal("40.00"), v2.getVigenteDesde()),
                        tuple(v1.getId(), new BigDecimal("30.00"), v1.getVigenteDesde()));
    }

    private ParametroHotel version(String anticipo, long segundosAtras) {
        ParametroHotel p = new ParametroHotel();
        p.setId(UUID.randomUUID());
        p.setUsuario(usuarioRepo.getReferenceById(actor));
        p.setPorcentajeAnticipo(new BigDecimal(anticipo));
        p.setVigenteDesde(OffsetDateTime.ofInstant(ahora.minusSeconds(segundosAtras), ZONA));
        return p;
    }
}
