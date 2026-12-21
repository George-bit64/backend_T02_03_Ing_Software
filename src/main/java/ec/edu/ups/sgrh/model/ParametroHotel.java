package ec.edu.ups.sgrh.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.math.BigDecimal;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.UUID;

/**
 * Parámetros generales del hotel (RF-04). Se versiona por {@code vigenteDesde}: cada cambio crea
 * una fila nueva y las reservas conservan la versión con la que se crearon.
 */
@Entity
@Table(name = "parametro_hotel")
public class ParametroHotel {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    /** Usuario que configuró esta versión. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "usuario_id", nullable = false)
    private Usuario usuario;

    @Column(name = "vigente_desde", nullable = false, unique = true)
    private OffsetDateTime vigenteDesde;

    @Column(name = "nombre_hotel", nullable = false, length = 150)
    private String nombreHotel;

    @JdbcTypeCode(SqlTypes.CHAR)
    @Column(name = "ruc", nullable = false, length = 13)
    private String ruc;

    @Column(name = "porcentaje_iva", nullable = false, precision = 5, scale = 2)
    private BigDecimal porcentajeIva;

    @Column(name = "hora_check_in", nullable = false)
    private LocalTime horaCheckIn;

    @Column(name = "hora_check_out", nullable = false)
    private LocalTime horaCheckOut;

    @Column(name = "horas_sin_penalidad", nullable = false)
    private int horasSinPenalidad;

    @Column(name = "porcentaje_penalidad", nullable = false, precision = 5, scale = 2)
    private BigDecimal porcentajePenalidad;

    @Column(name = "porcentaje_anticipo", nullable = false, precision = 5, scale = 2)
    private BigDecimal porcentajeAnticipo;

    @Column(name = "max_consumidor_final", nullable = false, precision = 12, scale = 2)
    private BigDecimal maxConsumidorFinal;

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public Usuario getUsuario() {
        return usuario;
    }

    public void setUsuario(Usuario usuario) {
        this.usuario = usuario;
    }

    public OffsetDateTime getVigenteDesde() {
        return vigenteDesde;
    }

    public void setVigenteDesde(OffsetDateTime vigenteDesde) {
        this.vigenteDesde = vigenteDesde;
    }

    public String getNombreHotel() {
        return nombreHotel;
    }

    public void setNombreHotel(String nombreHotel) {
        this.nombreHotel = nombreHotel;
    }

    public String getRuc() {
        return ruc;
    }

    public void setRuc(String ruc) {
        this.ruc = ruc;
    }

    public BigDecimal getPorcentajeIva() {
        return porcentajeIva;
    }

    public void setPorcentajeIva(BigDecimal porcentajeIva) {
        this.porcentajeIva = porcentajeIva;
    }

    public LocalTime getHoraCheckIn() {
        return horaCheckIn;
    }

    public void setHoraCheckIn(LocalTime horaCheckIn) {
        this.horaCheckIn = horaCheckIn;
    }

    public LocalTime getHoraCheckOut() {
        return horaCheckOut;
    }

    public void setHoraCheckOut(LocalTime horaCheckOut) {
        this.horaCheckOut = horaCheckOut;
    }

    public int getHorasSinPenalidad() {
        return horasSinPenalidad;
    }

    public void setHorasSinPenalidad(int horasSinPenalidad) {
        this.horasSinPenalidad = horasSinPenalidad;
    }

    public BigDecimal getPorcentajePenalidad() {
        return porcentajePenalidad;
    }

    public void setPorcentajePenalidad(BigDecimal porcentajePenalidad) {
        this.porcentajePenalidad = porcentajePenalidad;
    }

    public BigDecimal getPorcentajeAnticipo() {
        return porcentajeAnticipo;
    }

    public void setPorcentajeAnticipo(BigDecimal porcentajeAnticipo) {
        this.porcentajeAnticipo = porcentajeAnticipo;
    }

    public BigDecimal getMaxConsumidorFinal() {
        return maxConsumidorFinal;
    }

    public void setMaxConsumidorFinal(BigDecimal maxConsumidorFinal) {
        this.maxConsumidorFinal = maxConsumidorFinal;
    }

    @Override
    public String toString() {
        return "ParametroHotel{id=" + id + ", vigenteDesde=" + vigenteDesde + "}";
    }
}
