-- Módulo 8: ciclo de la reserva (RF-14, RF-15, RF-17, RF-18).
-- Columnas según T02_02 (Figuras 10 y 11, Tabla 11).

CREATE TABLE huesped (
    id                  uuid         NOT NULL DEFAULT gen_random_uuid(),
    tipo_identificacion varchar(20)  NOT NULL,
    identificacion      varchar(20)  NOT NULL,
    nombres             varchar(200) NOT NULL,
    nacionalidad        varchar(60)  NOT NULL,
    CONSTRAINT pk_huesped PRIMARY KEY (id),
    CONSTRAINT uk_huesped_identificacion UNIQUE (tipo_identificacion, identificacion),
    CONSTRAINT ck_huesped_tipo_identificacion CHECK (tipo_identificacion IN ('CEDULA', 'PASAPORTE'))
);

-- Que haya un solo titular por reserva lo valida la aplicación: la reserva puede tener varias habitaciones.
CREATE TABLE alojamiento (
    reserva_habitacion_id uuid    NOT NULL,
    huesped_id            uuid    NOT NULL,
    es_titular            boolean NOT NULL,
    CONSTRAINT pk_alojamiento PRIMARY KEY (reserva_habitacion_id, huesped_id),
    CONSTRAINT fk_alojamiento_reserva_habitacion FOREIGN KEY (reserva_habitacion_id)
        REFERENCES reserva_habitacion (id),
    CONSTRAINT fk_alojamiento_huesped FOREIGN KEY (huesped_id) REFERENCES huesped (id)
);

CREATE TABLE cancelacion (
    reserva_id      uuid          NOT NULL,
    usuario_id      uuid          NOT NULL,
    fecha_hora      timestamptz   NOT NULL,
    motivo          text          NOT NULL,
    valor_penalidad numeric(12,2) NOT NULL,
    CONSTRAINT pk_cancelacion PRIMARY KEY (reserva_id),
    CONSTRAINT fk_cancelacion_reserva FOREIGN KEY (reserva_id) REFERENCES reserva (id),
    CONSTRAINT fk_cancelacion_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id),
    CONSTRAINT ck_cancelacion_valor_penalidad CHECK (valor_penalidad >= 0)
);

CREATE INDEX ix_huesped_identificacion ON huesped (identificacion);
CREATE INDEX ix_alojamiento_huesped ON alojamiento (huesped_id);
CREATE INDEX ix_cancelacion_usuario ON cancelacion (usuario_id);
