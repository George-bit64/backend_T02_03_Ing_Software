package ec.edu.ups.sgrh.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

/**
 * Huésped alojado en una habitación de la reserva (RF-17). Cada reserva tiene un solo titular.
 */
@Entity
@Table(name = "alojamiento")
@IdClass(AlojamientoId.class)
public class Alojamiento {

    @Id
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reserva_habitacion_id", nullable = false)
    private ReservaHabitacion reservaHabitacion;

    @Id
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "huesped_id", nullable = false)
    private Huesped huesped;

    @Column(name = "es_titular", nullable = false)
    private boolean esTitular;

    protected Alojamiento() {
    }

    Alojamiento(ReservaHabitacion reservaHabitacion, Huesped huesped, boolean esTitular) {
        this.reservaHabitacion = reservaHabitacion;
        this.huesped = huesped;
        this.esTitular = esTitular;
    }

    public ReservaHabitacion getReservaHabitacion() {
        return reservaHabitacion;
    }

    public Huesped getHuesped() {
        return huesped;
    }

    public boolean isEsTitular() {
        return esTitular;
    }

    @Override
    public String toString() {
        return "Alojamiento{esTitular=" + esTitular + "}";
    }
}
