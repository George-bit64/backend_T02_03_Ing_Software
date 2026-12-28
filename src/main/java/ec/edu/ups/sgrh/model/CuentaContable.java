package ec.edu.ups.sgrh.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PostLoad;
import jakarta.persistence.PostPersist;
import jakarta.persistence.Table;
import jakarta.persistence.Transient;
import org.springframework.data.domain.Persistable;

/**
 * Cuenta del plan de cuentas (RF-03). Su clave es el código jerárquico, asignado por el Contador.
 * <p>
 * Implementa {@link Persistable} porque la clave no es generada: sin esto, {@code save} de una
 * cuenta nueva haría un merge y, ante dos altas simultáneas con el mismo código, podría
 * sobrescribir la primera en lugar de fallar por clave duplicada.
 */
@Entity
@Table(name = "cuenta_contable")
public class CuentaContable implements Persistable<String> {

    @Id
    @Column(name = "codigo", nullable = false, length = 20)
    private String codigo;

    /** Cuenta de nivel superior; nula en las cuentas raíz. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "cuenta_padre_codigo")
    private CuentaContable cuentaPadre;

    @Column(name = "nombre", nullable = false, length = 150)
    private String nombre;

    @Enumerated(EnumType.STRING)
    @Column(name = "tipo", nullable = false, length = 20)
    private TipoCuenta tipo;

    /** Solo las cuentas de movimiento admiten asientos y gastos. */
    @Column(name = "es_movimiento", nullable = false)
    private boolean esMovimiento;

    @Column(name = "activo", nullable = false)
    private boolean activo = true;

    @Transient
    private boolean nueva = true;

    @Override
    public String getId() {
        return codigo;
    }

    @Override
    public boolean isNew() {
        return nueva;
    }

    @PostLoad
    @PostPersist
    void marcarPersistida() {
        this.nueva = false;
    }

    public String getCodigo() {
        return codigo;
    }

    public void setCodigo(String codigo) {
        this.codigo = codigo;
    }

    public CuentaContable getCuentaPadre() {
        return cuentaPadre;
    }

    public void setCuentaPadre(CuentaContable cuentaPadre) {
        this.cuentaPadre = cuentaPadre;
    }

    public String getNombre() {
        return nombre;
    }

    public void setNombre(String nombre) {
        this.nombre = nombre;
    }

    public TipoCuenta getTipo() {
        return tipo;
    }

    public void setTipo(TipoCuenta tipo) {
        this.tipo = tipo;
    }

    public boolean isEsMovimiento() {
        return esMovimiento;
    }

    public void setEsMovimiento(boolean esMovimiento) {
        this.esMovimiento = esMovimiento;
    }

    public boolean isActivo() {
        return activo;
    }

    public void setActivo(boolean activo) {
        this.activo = activo;
    }

    @Override
    public String toString() {
        return "CuentaContable{codigo=" + codigo + ", tipo=" + tipo + "}";
    }
}
