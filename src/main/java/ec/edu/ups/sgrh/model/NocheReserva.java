package ec.edu.ups.sgrh.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.IdClass;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * Noche de una habitación reservada (RN-01). Conserva el precio de la tarifa vigente en esa fecha
 * (RN-05), sin IVA: un cambio posterior de la tarifa no lo altera.
 */
@Entity
@Table(name = "noche_reserva")
@IdClass(NocheReservaId.class)
public class NocheReserva {

    @Id
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reserva_habitacion_id", nullable = false)
    private ReservaHabitacion reservaHabitacion;

    @Id
    @Column(name = "fecha", nullable = false)
    private LocalDate fecha;

    @Column(name = "precio", nullable = false, precision = 12, scale = 2)
    private BigDecimal precio;

    protected NocheReserva() {
    }

    public NocheReserva(ReservaHabitacion reservaHabitacion, LocalDate fecha, BigDecimal precio) {
        this.reservaHabitacion = reservaHabitacion;
        this.fecha = fecha;
        this.precio = precio;
    }

    public ReservaHabitacion getReservaHabitacion() {
        return reservaHabitacion;
    }

    public LocalDate getFecha() {
        return fecha;
    }

    public BigDecimal getPrecio() {
        return precio;
    }

    @Override
    public String toString() {
        return "NocheReserva{fecha=" + fecha + ", precio=" + precio + "}";
    }
}
