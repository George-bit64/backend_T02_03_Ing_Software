package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.exception.ConflictoException;
import ec.edu.ups.sgrh.exception.RecursoNoEncontradoException;
import ec.edu.ups.sgrh.exception.ReglaNegocioException;
import ec.edu.ups.sgrh.model.Perfil;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.UsuarioRepository;
import ec.edu.ups.sgrh.request.UsuarioActualizarRequest;
import ec.edu.ups.sgrh.request.UsuarioCrearRequest;
import ec.edu.ups.sgrh.response.UsuarioResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class UsuarioServiceImplTest {

    private static final PasswordEncoder BCRYPT = new BCryptPasswordEncoder(4);
    private final UUID actor = UUID.randomUUID();

    private UsuarioRepository repo;
    private RegistroBitacoraService bitacora;
    private UsuarioServiceImpl service;

    @BeforeEach
    void preparar() {
        repo = mock(UsuarioRepository.class);
        bitacora = mock(RegistroBitacoraService.class);
        service = new UsuarioServiceImpl(repo, BCRYPT, bitacora);
        when(repo.save(any(Usuario.class))).thenAnswer(inv -> {
            Usuario u = inv.getArgument(0);
            if (u.getId() == null) {
                u.setId(UUID.randomUUID());
            }
            return u;
        });
    }

    private static UsuarioCrearRequest crearRequest(String clave) {
        return new UsuarioCrearRequest("María López", "0102030405", "mlopez@hotel.ec", "mlopez", clave,
                Perfil.RECEPCIONISTA);
    }

    private static Usuario existente(UUID id) {
        Usuario u = new Usuario();
        u.setId(id);
        u.setNombres("María López");
        u.setCedula("0102030405");
        u.setCorreo("mlopez@hotel.ec");
        u.setUsuario("mlopez");
        u.setClaveHash(BCRYPT.encode("ClaveSegura2026"));
        u.setPerfil(Perfil.RECEPCIONISTA);
        return u;
    }

    @Test
    void crearGuardaHashBcryptYRegistraBitacora() {
        UsuarioResponse r = service.crear(crearRequest("ClaveSegura2026"), actor);

        ArgumentCaptor<Usuario> captor = ArgumentCaptor.forClass(Usuario.class);
        verify(repo).save(captor.capture());
        Usuario guardado = captor.getValue();
        assertNotEquals("ClaveSegura2026", guardado.getClaveHash());
        assertTrue(BCRYPT.matches("ClaveSegura2026", guardado.getClaveHash()));
        assertTrue(guardado.isActivo());
        assertEquals(0, guardado.getIntentosFallidos());
        assertEquals("RECEPCIONISTA", r.perfil());
        assertFalse(guardado.toString().contains(guardado.getClaveHash()));
        verify(bitacora).registrar(actor, AccionBitacora.CREAR, "Usuario", r.id().toString());
    }

    @Test
    void claveDeMenosDeOchoCaracteresSeRechaza() {
        ReglaNegocioException ex = assertThrows(ReglaNegocioException.class,
                () -> service.crear(crearRequest("corta1"), actor));
        assertEquals("clave", ex.getCampo());
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void cedulaDuplicadaDevuelveConflicto() {
        when(repo.existsByCedula("0102030405")).thenReturn(true);
        ConflictoException ex = assertThrows(ConflictoException.class,
                () -> service.crear(crearRequest("ClaveSegura2026"), actor));
        assertEquals("cedula", ex.getCampo());
    }

    @Test
    void usuarioDuplicadoDevuelveConflicto() {
        when(repo.existsByUsuario("mlopez")).thenReturn(true);
        ConflictoException ex = assertThrows(ConflictoException.class,
                () -> service.crear(crearRequest("ClaveSegura2026"), actor));
        assertEquals("usuario", ex.getCampo());
    }

    @Test
    void actualizarConClaveCortaSeRechazaYSinClaveConservaLaActual() {
        UUID id = UUID.randomUUID();
        Usuario u = existente(id);
        String hashAnterior = u.getClaveHash();
        when(repo.findById(id)).thenReturn(Optional.of(u));

        assertThrows(ReglaNegocioException.class, () -> service.actualizar(id,
                new UsuarioActualizarRequest("María López", "0102030405", "m@hotel.ec", "mlopez", "1234567",
                        Perfil.GERENTE), actor));

        UsuarioResponse r = service.actualizar(id, new UsuarioActualizarRequest("María F. López", "0102030405",
                "m@hotel.ec", "mlopez", null, Perfil.GERENTE), actor);
        assertEquals("GERENTE", r.perfil());
        assertEquals(hashAnterior, u.getClaveHash());
        verify(bitacora).registrar(actor, AccionBitacora.MODIFICAR, "Usuario", id.toString());
    }

    @Test
    void desactivarYDesbloquearQuedanEnBitacora() {
        UUID id = UUID.randomUUID();
        Usuario u = existente(id);
        u.setIntentosFallidos(Usuario.MAX_INTENTOS_FALLIDOS);
        when(repo.findById(id)).thenReturn(Optional.of(u));

        assertTrue(service.obtener(id).bloqueado());
        UsuarioResponse desbloqueado = service.desbloquear(id, actor);
        assertFalse(desbloqueado.bloqueado());
        assertEquals(0, desbloqueado.intentosFallidos());
        verify(bitacora).registrar(actor, AccionBitacora.DESBLOQUEAR, "Usuario", id.toString());

        assertFalse(service.cambiarActivo(id, false, actor).activo());
        verify(bitacora).registrar(actor, AccionBitacora.DESACTIVAR, "Usuario", id.toString());
    }

    private Usuario administradorActivo(UUID id) {
        Usuario u = existente(id);
        u.setPerfil(Perfil.ADMINISTRADOR);
        u.setActivo(true);
        when(repo.findById(id)).thenReturn(Optional.of(u));
        return u;
    }

    @Test
    void elUltimoAdministradorNoSeDesactiva() {
        UUID id = UUID.randomUUID();
        Usuario admin = administradorActivo(id);
        when(repo.countByPerfilAndActivoTrueAndIdNot(Perfil.ADMINISTRADOR, id)).thenReturn(0L);

        assertThrows(ConflictoException.class, () -> service.cambiarActivo(id, false, id));
        assertTrue(admin.isActivo());
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void elUltimoAdministradorNoCambiaDePerfil() {
        UUID id = UUID.randomUUID();
        Usuario admin = administradorActivo(id);
        when(repo.countByPerfilAndActivoTrueAndIdNot(Perfil.ADMINISTRADOR, id)).thenReturn(0L);

        assertThrows(ConflictoException.class, () -> service.actualizar(id, new UsuarioActualizarRequest(
                "Admin", "0102030405", "a@hotel.ec", "mlopez", null, Perfil.GERENTE), actor));
        assertEquals(Perfil.ADMINISTRADOR, admin.getPerfil());
        verify(repo, never()).save(any());
    }

    @Test
    void conOtroAdministradorActivoSiSePuedeDesactivar() {
        UUID id = UUID.randomUUID();
        administradorActivo(id);
        when(repo.countByPerfilAndActivoTrueAndIdNot(Perfil.ADMINISTRADOR, id)).thenReturn(1L);

        assertFalse(service.cambiarActivo(id, false, actor).activo());
        verify(bitacora).registrar(actor, AccionBitacora.DESACTIVAR, "Usuario", id.toString());
    }

    @Test
    void elUsuarioSistemaNoSeModifica() {
        Usuario sistema = existente(Usuario.ID_SISTEMA);
        sistema.setActivo(false);
        when(repo.findById(Usuario.ID_SISTEMA)).thenReturn(Optional.of(sistema));

        assertThrows(ConflictoException.class, () -> service.actualizar(Usuario.ID_SISTEMA,
                new UsuarioActualizarRequest("Sistema", "0000000002", "s@hotel.ec", "sistema", "ClaveNueva2026",
                        Perfil.ADMINISTRADOR), actor));
        assertThrows(ConflictoException.class, () -> service.cambiarActivo(Usuario.ID_SISTEMA, true, actor));
        assertThrows(ConflictoException.class, () -> service.desbloquear(Usuario.ID_SISTEMA, actor));
        assertFalse(sistema.isActivo());
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void usuarioInexistenteDevuelveNoEncontrado() {
        UUID id = UUID.randomUUID();
        when(repo.findById(id)).thenReturn(Optional.empty());
        assertThrows(RecursoNoEncontradoException.class, () -> service.desbloquear(id, actor));
        verify(bitacora, never()).registrar(any(), anyString(), anyString(), anyString());
    }
}
