package ec.edu.ups.sgrh.service;

import ec.edu.ups.sgrh.model.RegistroBitacora;
import ec.edu.ups.sgrh.repository.RegistroBitacoraRepository;
import ec.edu.ups.sgrh.repository.UsuarioRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.UUID;

@Service
public class RegistroBitacoraServiceImpl implements RegistroBitacoraService {

    private final RegistroBitacoraRepository registroBitacoraRepository;
    private final UsuarioRepository usuarioRepository;
    private final Clock clock;

    public RegistroBitacoraServiceImpl(RegistroBitacoraRepository registroBitacoraRepository,
                                       UsuarioRepository usuarioRepository, Clock clock) {
        this.registroBitacoraRepository = registroBitacoraRepository;
        this.usuarioRepository = usuarioRepository;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void registrar(UUID usuarioId, String accion, String entidad, String idEntidad) {
        RegistroBitacora registro = new RegistroBitacora();
        registro.setUsuario(usuarioRepository.getReferenceById(usuarioId));
        registro.setFechaHora(OffsetDateTime.now(clock).truncatedTo(ChronoUnit.MICROS));
        registro.setAccion(accion);
        registro.setEntidad(entidad);
        registro.setIdEntidad(idEntidad);
        registroBitacoraRepository.save(registro);
    }
}
