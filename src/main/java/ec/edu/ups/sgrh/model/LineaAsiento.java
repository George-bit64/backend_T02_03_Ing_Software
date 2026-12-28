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

/**
 * Línea de un asiento: un importe al debe o al haber, nunca en ambos.
 */
@Entity
@Table(name = "linea_asiento")
@IdClass(LineaAsientoId.class)
public class LineaAsiento {

    @Id
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "asiento_id", nullable = false)
    private AsientoContable asiento;

    @Id
    @Column(name = "orden", nullable = false)
    private Integer orden;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cuenta_codigo", nullable = false)
    private CuentaContable cuenta;

    @Column(name = "debe", nullable = false, precision = 12, scale = 2)
    private BigDecimal debe;

    @Column(name = "haber", nullable = false, precision = 12, scale = 2)
    private BigDecimal haber;

    protected LineaAsiento() {
    }

    LineaAsiento(AsientoContable asiento, Integer orden, CuentaContable cuenta, BigDecimal debe, BigDecimal haber) {
        this.asiento = asiento;
        this.orden = orden;
        this.cuenta = cuenta;
        this.debe = debe;
        this.haber = haber;
    }

    public AsientoContable getAsiento() {
        return asiento;
    }

    public Integer getOrden() {
        return orden;
    }

    public CuentaContable getCuenta() {
        return cuenta;
    }

    public BigDecimal getDebe() {
        return debe;
    }

    public BigDecimal getHaber() {
        return haber;
    }

    @Override
    public String toString() {
        return "LineaAsiento{orden=" + orden + ", debe=" + debe + ", haber=" + haber + "}";
    }
}
