package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.Perfil;
import ec.edu.ups.sgrh.model.Usuario;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface UsuarioRepository extends JpaRepository<Usuario, UUID> {

    Optional<Usuario> findByUsuario(String usuario);

    boolean existsByCedula(String cedula);

    boolean existsByUsuario(String usuario);

    boolean existsByCedulaAndIdNot(String cedula, UUID id);

    boolean existsByUsuarioAndIdNot(String usuario, UUID id);

    /** Cuenta los usuarios activos con un perfil, sin contar el indicado. */
    long countByPerfilAndActivoTrueAndIdNot(Perfil perfil, UUID id);

    /**
     * Bloquea los usuarios activos con un perfil hasta el fin de la transacción, siempre en orden de id
     * para evitar interbloqueos (A-07).
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select u from Usuario u where u.perfil = :perfil and u.activo = true order by u.id")
    List<Usuario> bloquearActivosPorPerfil(@Param("perfil") Perfil perfil);

    /**
     * Suma un intento fallido de forma atómica, sin pasar del máximo, para que dos intentos
     * simultáneos no se pierdan.
     */
    @Modifying(clearAutomatically = true, flushAutomatically = true)
    @Query("update Usuario u set u.intentosFallidos = u.intentosFallidos + 1 "
            + "where u.id = :id and u.intentosFallidos < :maximo")
    int incrementarIntentosFallidos(@Param("id") UUID id, @Param("maximo") int maximo);
}
