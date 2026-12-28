package ec.edu.ups.sgrh.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Habitación asignada a una reserva. Repite las fechas de la reserva para que la restricción
 * ex_sin_solape impida la sobre-reserva (RF-12, DA-01).
 */
@Entity
@Table(name = "reserva_habitacion")
public class ReservaHabitacion {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reserva_id", nullable = false)
    private Reserva reserva;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "habitacion_id", nullable = false)
    private Habitacion habitacion;

    @Column(name = "fecha_llegada", nullable = false)
    private LocalDate fechaLlegada;

    @Column(name = "fecha_salida", nullable = false)
    private LocalDate fechaSalida;

    /** Falso al cancelar, marcar No-show o finalizar: libera la habitación. */
    @Column(name = "activa", nullable = false)
    private boolean activa = true;

    @OneToMany(mappedBy = "reservaHabitacion", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<NocheReserva> noches = new ArrayList<>();

    /** Huéspedes registrados en el check-in. */
    @OneToMany(mappedBy = "reservaHabitacion", cascade = CascadeType.ALL, orphanRemoval = true)
    private List<Alojamiento> alojamientos = new ArrayList<>();

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public Reserva getReserva() {
        return reserva;
    }

    public void setReserva(Reserva reserva) {
        this.reserva = reserva;
    }

    public Habitacion getHabitacion() {
        return habitacion;
    }

    public void setHabitacion(Habitacion habitacion) {
        this.habitacion = habitacion;
    }

    public LocalDate getFechaLlegada() {
        return fechaLlegada;
    }

    public void setFechaLlegada(LocalDate fechaLlegada) {
        this.fechaLlegada = fechaLlegada;
    }

    public LocalDate getFechaSalida() {
        return fechaSalida;
    }

    public void setFechaSalida(LocalDate fechaSalida) {
        this.fechaSalida = fechaSalida;
    }

    public boolean isActiva() {
        return activa;
    }

    public void setActiva(boolean activa) {
        this.activa = activa;
    }

    public List<NocheReserva> getNoches() {
        return noches;
    }

    public void agregarNoche(LocalDate fecha, BigDecimal precio) {
        noches.add(new NocheReserva(this, fecha, precio));
    }

    public List<Alojamiento> getAlojamientos() {
        return alojamientos;
    }

    public void agregarHuesped(Huesped huesped, boolean esTitular) {
        alojamientos.add(new Alojamiento(this, huesped, esTitular));
    }

    @Override
    public String toString() {
        return "ReservaHabitacion{id=" + id + ", activa=" + activa + "}";
    }
}
