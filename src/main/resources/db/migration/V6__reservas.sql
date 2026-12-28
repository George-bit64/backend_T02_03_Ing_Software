-- Módulo 6: reservas (RF-10, RF-11, RF-12; RN-01, RN-02, RN-03, RN-05).
-- Columnas según T02_02 (Figura 10, Tabla 11 y DA-01). btree_gist se creó en V1.

CREATE TABLE reserva (
    id             uuid        NOT NULL DEFAULT gen_random_uuid(),
    cliente_id     uuid        NOT NULL,
    usuario_id     uuid        NOT NULL,
    autorizado_por uuid,
    parametro_id   uuid        NOT NULL,
    codigo         varchar(20) NOT NULL,
    fecha_llegada  date        NOT NULL,
    fecha_salida   date        NOT NULL,
    adultos        integer     NOT NULL,
    ninos          integer     NOT NULL,
    canal          varchar(20) NOT NULL,
    estado         varchar(20) NOT NULL,
    observaciones  text        NOT NULL,
    check_in       timestamptz,
    check_out      timestamptz,
    CONSTRAINT pk_reserva PRIMARY KEY (id),
    CONSTRAINT uk_reserva_codigo UNIQUE (codigo),
    -- Destino de la clave foránea compuesta de reserva_habitacion.
    CONSTRAINT uk_reserva_id_fechas UNIQUE (id, fecha_llegada, fecha_salida),
    CONSTRAINT fk_reserva_cliente FOREIGN KEY (cliente_id) REFERENCES cliente (id),
    CONSTRAINT fk_reserva_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id),
    CONSTRAINT fk_reserva_autorizado_por FOREIGN KEY (autorizado_por) REFERENCES usuario (id),
    CONSTRAINT fk_reserva_parametro FOREIGN KEY (parametro_id) REFERENCES parametro_hotel (id),
    CONSTRAINT ck_reserva_fechas CHECK (fecha_salida > fecha_llegada),
    CONSTRAINT ck_reserva_huespedes CHECK (adultos >= 1 AND ninos >= 0),
    CONSTRAINT ck_reserva_canal CHECK (canal IN ('TELEFONO', 'CORREO', 'WHATSAPP', 'MOSTRADOR')),
    CONSTRAINT ck_reserva_estado CHECK (estado IN
        ('PENDIENTE', 'CONFIRMADA', 'EN_CURSO', 'FINALIZADA', 'CANCELADA', 'NO_SHOW'))
);

-- Las fechas se repiten aquí para la restricción de exclusión; la clave foránea compuesta las
-- mantiene iguales a las de la reserva (DA-01).
CREATE TABLE reserva_habitacion (
    id            uuid    NOT NULL DEFAULT gen_random_uuid(),
    reserva_id    uuid    NOT NULL,
    habitacion_id uuid    NOT NULL,
    fecha_llegada date    NOT NULL,
    fecha_salida  date    NOT NULL,
    activa        boolean NOT NULL DEFAULT true,
    CONSTRAINT pk_reserva_habitacion PRIMARY KEY (id),
    CONSTRAINT fk_reserva_habitacion_reserva FOREIGN KEY (reserva_id, fecha_llegada, fecha_salida)
        REFERENCES reserva (id, fecha_llegada, fecha_salida) ON UPDATE CASCADE,
    CONSTRAINT fk_reserva_habitacion_habitacion FOREIGN KEY (habitacion_id) REFERENCES habitacion (id)
);

-- Garantía contra la sobre-reserva (RF-12). '[)': la salida de una puede ser la llegada de otra.
ALTER TABLE reserva_habitacion ADD CONSTRAINT ex_sin_solape
    EXCLUDE USING gist (habitacion_id WITH =,
        daterange(fecha_llegada, fecha_salida, '[)') WITH &&)
    WHERE (activa);

-- Una fila por noche (RN-01) con el precio copiado de la tarifa de esa fecha (RN-05), sin IVA.
CREATE TABLE noche_reserva (
    reserva_habitacion_id uuid          NOT NULL,
    fecha                 date          NOT NULL,
    precio                numeric(12,2) NOT NULL,
    CONSTRAINT pk_noche_reserva PRIMARY KEY (reserva_habitacion_id, fecha),
    CONSTRAINT fk_noche_reserva_habitacion FOREIGN KEY (reserva_habitacion_id)
        REFERENCES reserva_habitacion (id),
    CONSTRAINT ck_noche_reserva_precio CHECK (precio > 0)
);

CREATE INDEX ix_reserva_fechas ON reserva (fecha_llegada, fecha_salida);
CREATE INDEX ix_reserva_cliente ON reserva (cliente_id);
CREATE INDEX ix_reserva_usuario ON reserva (usuario_id);
CREATE INDEX ix_reserva_habitacion_reserva ON reserva_habitacion (reserva_id);
