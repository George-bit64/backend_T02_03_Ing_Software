package ec.edu.ups.sgrh.repository;

import ec.edu.ups.sgrh.model.FormaPago;
import ec.edu.ups.sgrh.model.OperacionContable;
import ec.edu.ups.sgrh.model.ReglaContable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface ReglaContableRepository extends JpaRepository<ReglaContable, UUID> {

    /** Indica si alguna regla usa la cuenta en el debe o en el haber (pasar el mismo código dos veces). */
    boolean existsByCuentaDebeCodigoOrCuentaHaberCodigo(String codigoDebe, String codigoHaber);

    /** Reglas propias de una forma de pago, con sus cuentas cargadas. */
    @EntityGraph(attributePaths = {"cuentaDebe", "cuentaHaber"})
    List<ReglaContable> findByOperacionAndFormaPago(OperacionContable operacion, FormaPago formaPago);

    /** Reglas que no dependen de la forma de pago, con sus cuentas cargadas. */
    @EntityGraph(attributePaths = {"cuentaDebe", "cuentaHaber"})
    List<ReglaContable> findByOperacionAndFormaPagoIsNull(OperacionContable operacion);
}
