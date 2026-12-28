package ec.edu.ups.sgrh.model;

import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OneToOne;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import org.hibernate.annotations.Generated;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

/**
 * Asiento contable generado por un ingreso o por un gasto, nunca por ambos (RF-25). La base de datos
 * verifica, al confirmar la transacción, que esté cuadrado y tenga al menos dos líneas.
 */
@Entity
@Table(name = "asiento_contable")
public class AsientoContable {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    private UUID id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "ingreso_id")
    private Ingreso ingreso;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "gasto_id")
    private Gasto gasto;

    /** Lo asigna una secuencia de la base de datos; puede tener saltos. */
    @Generated
    @Column(name = "numero", nullable = false, insertable = false, updatable = false)
    private Integer numero;

    @Column(name = "fecha", nullable = false)
    private LocalDate fecha;

    @Column(name = "detalle", nullable = false, length = 200)
    private String detalle;

    @OneToMany(mappedBy = "asiento", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("orden")
    private List<LineaAsiento> lineas = new ArrayList<>();

    public UUID getId() {
        return id;
    }

    public void setId(UUID id) {
        this.id = id;
    }

    public Ingreso getIngreso() {
        return ingreso;
    }

    public void setIngreso(Ingreso ingreso) {
        this.ingreso = ingreso;
    }

    public Gasto getGasto() {
        return gasto;
    }

    public void setGasto(Gasto gasto) {
        this.gasto = gasto;
    }

    public Integer getNumero() {
        return numero;
    }

    public LocalDate getFecha() {
        return fecha;
    }

    public void setFecha(LocalDate fecha) {
        this.fecha = fecha;
    }

    public String getDetalle() {
        return detalle;
    }

    public void setDetalle(String detalle) {
        this.detalle = detalle;
    }

    public List<LineaAsiento> getLineas() {
        return lineas;
    }

    public void agregarDebe(CuentaContable cuenta, BigDecimal valor) {
        lineas.add(new LineaAsiento(this, lineas.size() + 1, cuenta, valor, BigDecimal.ZERO));
    }

    public void agregarHaber(CuentaContable cuenta, BigDecimal valor) {
        lineas.add(new LineaAsiento(this, lineas.size() + 1, cuenta, BigDecimal.ZERO, valor));
    }

    @Override
    public String toString() {
        return "AsientoContable{id=" + id + ", numero=" + numero + ", fecha=" + fecha + "}";
    }
}
