-- Módulo 10: gastos operativos con su asiento contable (RF-24, RF-25).
-- Columnas según T02_02 (Figura 13). forma_pago no está en la Figura 13: se agrega a pedido del
-- responsable del proyecto, porque decide la regla contable del asiento (P-16).

CREATE TABLE gasto (
    id                 uuid                    NOT NULL DEFAULT gen_random_uuid(),
    cuenta_codigo      varchar(20) COLLATE "C" NOT NULL,
    fecha              date                    NOT NULL,
    proveedor          varchar(150)            NOT NULL,
    concepto           varchar(250)            NOT NULL,
    valor              numeric(12,2)           NOT NULL,
    numero_comprobante varchar(50)             NOT NULL,
    forma_pago         varchar(20)             NOT NULL,
    CONSTRAINT pk_gasto PRIMARY KEY (id),
    -- Sin borrado en cascada: una cuenta usada no se elimina (RF-03).
    CONSTRAINT fk_gasto_cuenta FOREIGN KEY (cuenta_codigo) REFERENCES cuenta_contable (codigo),
    CONSTRAINT ck_gasto_valor CHECK (valor > 0),
    CONSTRAINT ck_gasto_forma_pago CHECK (forma_pago IN ('EFECTIVO', 'TARJETA', 'TRANSFERENCIA'))
);

-- La columna existe desde V7, a la espera de esta tabla.
ALTER TABLE asiento_contable
    ADD CONSTRAINT fk_asiento_contable_gasto FOREIGN KEY (gasto_id) REFERENCES gasto (id);

-- Un comprobante de un proveedor se registra una sola vez, sin distinguir mayúsculas ni espacios en
-- los extremos: un gasto no se puede corregir ni eliminar.
CREATE UNIQUE INDEX uk_gasto_comprobante
    ON gasto (lower(btrim(proveedor)), lower(btrim(numero_comprobante)));

CREATE INDEX ix_gasto_fecha ON gasto (fecha);
CREATE INDEX ix_gasto_cuenta ON gasto (cuenta_codigo);
