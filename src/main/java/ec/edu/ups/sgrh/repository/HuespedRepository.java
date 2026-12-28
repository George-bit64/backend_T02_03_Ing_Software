package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.Huesped;
import ec.edu.ups.sgrh.model.TipoIdentificacion;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Collection;
import java.util.List;
import java.util.UUID;

public interface HuespedRepository extends JpaRepository<Huesped, UUID> {

    /** Fila del registro de huéspedes. */
    interface HuespedAlojado {

        TipoIdentificacion getTipoIdentificacion();

        String getIdentificacion();

        String getNombres();

        String getNacionalidad();

        String getHabitacion();

        OffsetDateTime getEntrada();

        OffsetDateTime getSalida();

        LocalDate getSalidaPrevista();
    }

    /** Huéspedes con check-in desde {@code inicio} y antes de {@code fin}, en una sola consulta (RF-27). */
    @Query("""
            select h.tipoIdentificacion as tipoIdentificacion, h.identificacion as identificacion,
                   h.nombres as nombres, h.nacionalidad as nacionalidad, hab.numero as habitacion,
                   r.checkIn as entrada, r.checkOut as salida, r.fechaSalida as salidaPrevista
            from Alojamiento a join a.huesped h join a.reservaHabitacion rh join rh.habitacion hab
                 join rh.reserva r
            where r.checkIn >= :inicio and r.checkIn < :fin
            order by r.checkIn, hab.numero, a.esTitular desc, h.identificacion
            """)
    List<HuespedAlojado> buscarRegistro(@Param("inicio") OffsetDateTime inicio, @Param("fin") OffsetDateTime fin);

    /** Huéspedes con esos números, en una sola consulta; el tipo se compara después. */
    List<Huesped> findByIdentificacionIn(Collection<String> identificaciones);
}
