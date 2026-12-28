package ec.edu.ups.sgrh.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Cancelación de una reserva, con su motivo y su penalidad (RF-15). La penalidad solo se registra:
 * no genera devolución ni asiento.
 */
@Entity
@Table(name = "cancelacion")
public class Cancelacion {

    @Id
    private UUID reservaId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "reserva_id", nullable = false)
    private Reserva reserva;

    /** Usuario que canceló. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "fecha_hora", nullable = false)
    private OffsetDateTime fechaHora;

    @Column(name = "motivo", nullable = false, columnDefinition = "text")
    private String motivo;

    @Column(name = "valor_penalidad", nullable = false, precision = 12, scale = 2)
    private BigDecimal valorPenalidad;

    public UUID getReservaId() {
        return reservaId;
    }

    public Reserva getReserva() {
        return reserva;
    }

    public void setReserva(Reserva reserva) {
        this.reserva = reserva;
    }

    public Usuario getUsuario() {
        return usuario;
    }

    public void setUsuario(Usuario usuario) {
        this.usuario = usuario;
    }

    public OffsetDateTime getFechaHora() {
        return fechaHora;
    }

    public void setFechaHora(OffsetDateTime fechaHora) {
        this.fechaHora = fechaHora;
    }

    public String getMotivo() {
        return motivo;
    }

    public void setMotivo(String motivo) {
        this.motivo = motivo;
    }

    public BigDecimal getValorPenalidad() {
        return valorPenalidad;
    }

    public void setValorPenalidad(BigDecimal valorPenalidad) {
        this.valorPenalidad = valorPenalidad;
    }

    /** Sin el motivo: puede contener datos personales (RNF-07). */
    @Override
    public String toString() {
        return "Cancelacion{reservaId=" + reservaId + ", valorPenalidad=" + valorPenalidad + "}";
    }
}
