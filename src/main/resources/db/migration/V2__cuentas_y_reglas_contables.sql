-- Módulo 3: plan de cuentas y reglas contables (RF-03).
-- Tablas según T02_02 (Figura 13 y Tabla 11). La columna activo de cuenta_contable no está en la
-- Figura 13: se agrega a pedido del responsable del proyecto.

-- codigo usa la intercalación "C" para que el orden del plan sea estable y jerárquico
-- (1, 1.1, 1.1.01, 1.2, 2), sin depender del idioma del servidor.
CREATE TABLE cuenta_contable (
    codigo              varchar(20) COLLATE "C" NOT NULL,
    cuenta_padre_codigo varchar(20) COLLATE "C",
    nombre              varchar(150) NOT NULL,
    tipo                varchar(20)  NOT NULL,
    es_movimiento       boolean      NOT NULL,
    activo              boolean      NOT NULL DEFAULT true,
    CONSTRAINT pk_cuenta_contable PRIMARY KEY (codigo),
    CONSTRAINT fk_cuenta_contable_padre FOREIGN KEY (cuenta_padre_codigo) REFERENCES cuenta_contable (codigo),
    CONSTRAINT ck_cuenta_contable_padre CHECK (cuenta_padre_codigo <> codigo),
    CONSTRAINT ck_cuenta_contable_tipo CHECK (tipo IN
        ('ACTIVO', 'PASIVO', 'PATRIMONIO', 'INGRESO', 'GASTO'))
);

-- Las claves foráneas hacia cuenta_contable no llevan ON DELETE CASCADE: una cuenta usada no se
-- puede eliminar. LINEA_ASIENTO y GASTO deben seguir el mismo criterio.
-- Los valores de operacion los valida la aplicación (enumeración OperacionContable).
CREATE TABLE regla_contable (
    id                  uuid        NOT NULL DEFAULT gen_random_uuid(),
    operacion           varchar(50) NOT NULL,
    forma_pago          varchar(20),
    cuenta_debe_codigo  varchar(20) COLLATE "C" NOT NULL,
    cuenta_haber_codigo varchar(20) COLLATE "C" NOT NULL,
    CONSTRAINT pk_regla_contable PRIMARY KEY (id),
    CONSTRAINT fk_regla_contable_debe FOREIGN KEY (cuenta_debe_codigo) REFERENCES cuenta_contable (codigo),
    CONSTRAINT fk_regla_contable_haber FOREIGN KEY (cuenta_haber_codigo) REFERENCES cuenta_contable (codigo),
    CONSTRAINT ck_regla_contable_cuentas CHECK (cuenta_debe_codigo <> cuenta_haber_codigo),
    CONSTRAINT ck_regla_contable_forma_pago CHECK (forma_pago IN ('EFECTIVO', 'TARJETA', 'TRANSFERENCIA'))
);

CREATE INDEX ix_cuenta_contable_padre ON cuenta_contable (cuenta_padre_codigo);
CREATE INDEX ix_regla_contable_debe ON regla_contable (cuenta_debe_codigo);
CREATE INDEX ix_regla_contable_haber ON regla_contable (cuenta_haber_codigo);
