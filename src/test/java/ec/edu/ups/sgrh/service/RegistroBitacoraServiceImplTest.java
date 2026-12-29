package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.model.RegistroBitacora;
import ec.edu.ups.sgrh.model.Usuario;
import ec.edu.ups.sgrh.repository.RegistroBitacoraRepository;
import ec.edu.ups.sgrh.repository.UsuarioRepository;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneId;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** RNF-06: quién hizo qué, cuándo y sobre qué registro. */
class RegistroBitacoraServiceImplTest {

    private static final Clock RELOJ =
            Clock.fixed(Instant.parse("2026-12-29T03:00:00.123456789Z"), ZoneId.of("America/Guayaquil"));

    @Test
    void guardaTodosLosDatosConLaHoraDelHotelEnMicrosegundos() {
        RegistroBitacoraRepository registros = mock(RegistroBitacoraRepository.class);
        UsuarioRepository usuarios = mock(UsuarioRepository.class);
        Usuario usuario = new Usuario();
        UUID usuarioId = UUID.randomUUID();
        when(usuarios.getReferenceById(usuarioId)).thenReturn(usuario);

        new RegistroBitacoraServiceImpl(registros, usuarios, RELOJ)
                .registrar(usuarioId, AccionBitacora.CANCELAR, "Reserva", "id-1");

        ArgumentCaptor<RegistroBitacora> captor = ArgumentCaptor.forClass(RegistroBitacora.class);
        verify(registros).save(captor.capture());
        RegistroBitacora guardado = captor.getValue();
        assertThat(guardado.getUsuario()).isSameAs(usuario);
        assertThat(guardado).extracting(RegistroBitacora::getAccion, RegistroBitacora::getEntidad,
                RegistroBitacora::getIdEntidad).containsExactly("CANCELAR", "Reserva", "id-1");
        // PostgreSQL guarda microsegundos; isEqualTo compararía solo el instante y no la zona.
        assertThat(guardado.getFechaHora()).hasToString("2026-12-28T22:00:00.123456-05:00");
    }
}
