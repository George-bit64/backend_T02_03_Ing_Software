-- Módulo 5: tipos de habitación, habitaciones y tarifas (RF-09).
-- Columnas según T02_02 (Figura 11 y Tabla 11). btree_gist se creó en V1.

CREATE TABLE tipo_habitacion (
    id               uuid         NOT NULL DEFAULT gen_random_uuid(),
    nombre           varchar(100) NOT NULL,
    capacidad_maxima integer      NOT NULL,
    descripcion      text         NOT NULL,
    CONSTRAINT pk_tipo_habitacion PRIMARY KEY (id),
    CONSTRAINT ck_tipo_habitacion_capacidad CHECK (capacidad_maxima > 0)
);

-- El nombre es único sin distinguir mayúsculas.
CREATE UNIQUE INDEX uk_tipo_habitacion_nombre ON tipo_habitacion (lower(nombre));

CREATE TABLE habitacion (
    id      uuid        NOT NULL DEFAULT gen_random_uuid(),
    tipo_id uuid        NOT NULL,
    numero  varchar(10) NOT NULL,
    piso    integer     NOT NULL,
    estado  varchar(20) NOT NULL,
    CONSTRAINT pk_habitacion PRIMARY KEY (id),
    CONSTRAINT uk_habitacion_numero UNIQUE (numero),
    CONSTRAINT fk_habitacion_tipo FOREIGN KEY (tipo_id) REFERENCES tipo_habitacion (id),
    CONSTRAINT ck_habitacion_estado CHECK (estado IN
        ('DISPONIBLE', 'OCUPADA', 'EN_LIMPIEZA', 'MANTENIMIENTO'))
);

-- precio_noche no incluye IVA. Las dos fechas son inclusivas: dos tarifas del mismo tipo no
-- pueden compartir ni un día.
CREATE TABLE tarifa (
    id           uuid          NOT NULL DEFAULT gen_random_uuid(),
    tipo_id      uuid          NOT NULL,
    temporada    varchar(100)  NOT NULL,
    fecha_inicio date          NOT NULL,
    fecha_fin    date          NOT NULL,
    precio_noche numeric(12,2) NOT NULL,
    CONSTRAINT pk_tarifa PRIMARY KEY (id),
    CONSTRAINT fk_tarifa_tipo FOREIGN KEY (tipo_id) REFERENCES tipo_habitacion (id),
    CONSTRAINT ck_tarifa_fechas CHECK (fecha_fin >= fecha_inicio),
    CONSTRAINT ck_tarifa_precio CHECK (precio_noche > 0),
    CONSTRAINT ex_tarifa_fechas EXCLUDE USING gist
        (tipo_id WITH =, daterange(fecha_inicio, fecha_fin, '[]') WITH &&)
);

CREATE INDEX ix_habitacion_tipo ON habitacion (tipo_id);
