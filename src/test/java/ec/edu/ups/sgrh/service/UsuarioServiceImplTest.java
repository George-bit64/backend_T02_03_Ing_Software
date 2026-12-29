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
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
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
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void usuarioDuplicadoDevuelveConflicto() {
        when(repo.existsByUsuario("mlopez")).thenReturn(true);
        ConflictoException ex = assertThrows(ConflictoException.class,
                () -> service.crear(crearRequest("ClaveSegura2026"), actor));
        assertEquals("usuario", ex.getCampo());
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);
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

    private static UsuarioActualizarRequest cambio(String clave, Perfil perfil) {
        return new UsuarioActualizarRequest(" María F. López ", " 0102030400 ", " nueva@hotel.ec ", " mflopez ",
                clave, perfil);
    }

    /** Al editar se busca el duplicado en los demás usuarios; el propio conserva sus datos. */
    @ParameterizedTest
    @ValueSource(strings = {"cedula", "usuario"})
    void editarConCedulaOUsuarioDeOtroEsConflictoYNoCambiaNada(String campo) {
        UUID id = UUID.randomUUID();
        Usuario u = existente(id);
        String hashAnterior = u.getClaveHash();
        when(repo.findById(id)).thenReturn(Optional.of(u));
        when(repo.existsByCedulaAndIdNot("0102030400", id)).thenReturn(campo.equals("cedula"));
        when(repo.existsByUsuarioAndIdNot("mflopez", id)).thenReturn(campo.equals("usuario"));

        assertThatExceptionOfType(ConflictoException.class)
                .isThrownBy(() -> service.actualizar(id, cambio("ClaveNueva2027", Perfil.GERENTE), actor))
                .satisfies(ex -> assertThat(ex.getCampo()).isEqualTo(campo));

        assertThat(u).extracting(Usuario::getNombres, Usuario::getCedula, Usuario::getUsuario, Usuario::getPerfil,
                        Usuario::getClaveHash)
                .containsExactly("María López", "0102030405", "mlopez", Perfil.RECEPCIONISTA, hashAnterior);
        verify(repo, never()).save(any());
        verifyNoInteractions(bitacora);
    }

    @Test
    void editarConUnaClaveValidaGuardaSoloSuHash() {
        UUID id = UUID.randomUUID();
        Usuario u = existente(id);
        when(repo.findById(id)).thenReturn(Optional.of(u));

        UsuarioResponse r = service.actualizar(id, cambio("ClaveNueva2027", Perfil.GERENTE), actor);

        assertThat(u.getClaveHash()).isNotEqualTo("ClaveNueva2027")
                .satisfies(hash -> assertThat(BCRYPT.matches("ClaveNueva2027", hash)).isTrue())
                .satisfies(hash -> assertThat(BCRYPT.matches("ClaveSegura2026", hash)).isFalse());
        assertThat(r).extracting(UsuarioResponse::nombres, UsuarioResponse::cedula, UsuarioResponse::correo,
                        UsuarioResponse::usuario, UsuarioResponse::perfil)
                .containsExactly("María F. López", "0102030400", "nueva@hotel.ec", "mflopez", "GERENTE");
        verify(repo).save(u);
        verify(bitacora).registrar(actor, AccionBitacora.MODIFICAR, "Usuario", id.toString());
    }

    /** RNF-04: el límite es 8 caracteres. */
    @Test
    void unaClaveDeOchoCaracteresExactosSeAcepta() {
        UUID id = UUID.randomUUID();
        Usuario u = existente(id);
        when(repo.findById(id)).thenReturn(Optional.of(u));
        service.actualizar(id, cambio("12345678", Perfil.GERENTE), actor);
        assertThat(BCRYPT.matches("12345678", u.getClaveHash())).isTrue();
    }

    /** A-07: si se leyera antes de bloquear, dos administradores podrían desactivarse entre sí. */
    @Test
    void alDesactivarBloqueaALosAdministradoresAntesDeLeerYGuardar() {
        UUID id = UUID.randomUUID();
        Usuario admin = administradorActivo(id);
        when(repo.countByPerfilAndActivoTrueAndIdNot(Perfil.ADMINISTRADOR, id)).thenReturn(1L);
        service.cambiarActivo(id, false, actor);
        verificarBloqueoAntesDeGuardar(id, admin);
    }

    @Test
    void alQuitarElPerfilDeAdministradorBloqueaAntesDeLeerYGuardar() {
        UUID id = UUID.randomUUID();
        Usuario admin = administradorActivo(id);
        when(repo.countByPerfilAndActivoTrueAndIdNot(Perfil.ADMINISTRADOR, id)).thenReturn(1L);
        service.actualizar(id, cambio(null, Perfil.GERENTE), actor);
        assertThat(admin.getPerfil()).isEqualTo(Perfil.GERENTE);
        verificarBloqueoAntesDeGuardar(id, admin);
    }

    private void verificarBloqueoAntesDeGuardar(UUID id, Usuario admin) {
        InOrder orden = inOrder(repo, bitacora);
        orden.verify(repo).bloquearActivosPorPerfil(Perfil.ADMINISTRADOR);
        orden.verify(repo).findById(id);
        orden.verify(repo).countByPerfilAndActivoTrueAndIdNot(Perfil.ADMINISTRADOR, id);
        orden.verify(repo).save(admin);
        orden.verify(bitacora).registrar(eq(actor), anyString(), eq("Usuario"), eq(id.toString()));
    }

    @Test
    void activarOSeguirComoAdministradorNoNecesitaElBloqueo() {
        UUID id = UUID.randomUUID();
        Usuario admin = administradorActivo(id);
        service.actualizar(id, cambio(null, Perfil.ADMINISTRADOR), actor);
        admin.setActivo(false);
        assertThat(service.cambiarActivo(id, true, actor).activo()).isTrue();
        verify(bitacora).registrar(actor, AccionBitacora.ACTIVAR, "Usuario", id.toString());
        verify(repo, never()).bloquearActivosPorPerfil(any());
    }

    /** El orden que pide el cliente se ignora: permitiría ordenar por columnas internas. */
    @Test
    void listarUsaOrdenFijoYDevuelveLosDatosDeCadaUsuario() {
        UUID id = UUID.randomUUID();
        when(repo.findAll(PageRequest.of(1, 5, Sort.by("usuario")))).thenReturn(new PageImpl<>(List.of(existente(id))));
        assertThat(service.listar(PageRequest.of(1, 5, Sort.by("claveHash")))).singleElement()
                .isEqualTo(new UsuarioResponse(id, "María López", "0102030405", "mlopez@hotel.ec", "mlopez",
                        "RECEPCIONISTA", true, 0, false));
    }
}
