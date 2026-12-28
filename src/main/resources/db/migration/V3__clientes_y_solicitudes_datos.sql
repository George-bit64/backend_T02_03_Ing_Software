-- Módulo 4: clientes y solicitudes sobre datos personales (RF-05, RF-06, RF-08).
-- Columnas según T02_02 (Figura 9 y Tabla 11).

CREATE TABLE cliente (
    id                   uuid         NOT NULL DEFAULT gen_random_uuid(),
    tipo_identificacion  varchar(20)  NOT NULL,
    identificacion       varchar(20)  NOT NULL,
    nombres_razon_social varchar(200) NOT NULL,
    nacionalidad         varchar(60)  NOT NULL,
    telefono             varchar(20)  NOT NULL,
    correo               varchar(150) NOT NULL,
    direccion            varchar(250) NOT NULL,
    consentimiento       boolean      NOT NULL,
    CONSTRAINT pk_cliente PRIMARY KEY (id),
    CONSTRAINT uk_cliente_identificacion UNIQUE (identificacion),
    CONSTRAINT ck_cliente_tipo_identificacion CHECK (tipo_identificacion IN ('CEDULA', 'RUC', 'PASAPORTE')),
    CONSTRAINT ck_cliente_consentimiento CHECK (consentimiento)
);

CREATE TABLE solicitud_datos (
    id         uuid        NOT NULL DEFAULT gen_random_uuid(),
    cliente_id uuid        NOT NULL,
    tipo       varchar(20) NOT NULL,
    fecha      date        NOT NULL,
    estado     varchar(20) NOT NULL,
    CONSTRAINT pk_solicitud_datos PRIMARY KEY (id),
    CONSTRAINT fk_solicitud_datos_cliente FOREIGN KEY (cliente_id) REFERENCES cliente (id),
    CONSTRAINT ck_solicitud_datos_tipo CHECK (tipo IN ('ELIMINACION', 'RECTIFICACION')),
    CONSTRAINT ck_solicitud_datos_estado CHECK (estado IN ('PENDIENTE', 'ATENDIDA'))
);

CREATE INDEX ix_cliente_nombres_razon_social ON cliente (nombres_razon_social);
CREATE INDEX ix_solicitud_datos_cliente ON solicitud_datos (cliente_id);
