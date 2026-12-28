package ec.edu.ups.sgrh.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;

import java.util.UUID;

/**
 * Parametrización contable: qué cuentas se cargan y se abonan en cada operación, y según la forma
 * de pago cuando aplica. La usará la generación automática de asientos (RF-25).
 */
@Entity
@Table(name = "regla_contable")
public class ReglaContable {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @Enumerated(EnumType.STRING)
    @Column(name = "operacion", nullable = false, length = 50)
    private OperacionContable operacion;

    /** Nula si la regla no depende de la forma de pago. */
    @Enumerated(EnumType.STRING)
    @Column(name = "forma_pago", length = 20)
    private FormaPago formaPago;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cuenta_debe_codigo", nullable = false)
    private CuentaContable cuentaDebe;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "cuenta_haber_codigo", nullable = false)
    private CuentaContable cuentaHaber;

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public OperacionContable getOperacion() {
        return operacion;
    }

    public void setOperacion(OperacionContable operacion) {
        this.operacion = operacion;
    }

    public FormaPago getFormaPago() {
        return formaPago;
    }

    public void setFormaPago(FormaPago formaPago) {
        this.formaPago = formaPago;
    }

    public CuentaContable getCuentaDebe() {
        return cuentaDebe;
    }

    public void setCuentaDebe(CuentaContable cuentaDebe) {
        this.cuentaDebe = cuentaDebe;
    }

    public CuentaContable getCuentaHaber() {
        return cuentaHaber;
    }

    public void setCuentaHaber(CuentaContable cuentaHaber) {
        this.cuentaHaber = cuentaHaber;
    }

    @Override
    public String toString() {
        return "ReglaContable{id=" + id + ", operacion=" + operacion + ", formaPago=" + formaPago + "}";
    }
}
