-- Módulo 2: usuarios, parámetros del hotel y bitácora (RF-01, RF-02, RF-04, RNF-04, RNF-06).
-- Columnas según T02_02 (Figura 9 y sección 6.4).

-- Necesaria para la restricción contra la sobre-reserva (RF-12, DA-01), que llega en el módulo 6.
CREATE EXTENSION IF NOT EXISTS btree_gist;

CREATE TABLE usuario (
    id                uuid         NOT NULL DEFAULT gen_random_uuid(),
    nombres           varchar(150) NOT NULL,
    cedula            varchar(10)  NOT NULL,
    correo            varchar(150) NOT NULL,
    usuario           varchar(50)  NOT NULL,
    clave_hash        varchar(100) NOT NULL,
    perfil            varchar(20)  NOT NULL,
    activo            boolean      NOT NULL DEFAULT true,
    intentos_fallidos integer      NOT NULL DEFAULT 0,
    CONSTRAINT pk_usuario PRIMARY KEY (id),
    CONSTRAINT uk_usuario_cedula UNIQUE (cedula),
    CONSTRAINT uk_usuario_usuario UNIQUE (usuario),
    CONSTRAINT ck_usuario_perfil CHECK (perfil IN
        ('ADMINISTRADOR', 'GERENTE', 'RECEPCIONISTA', 'CONTADOR', 'AMA_DE_LLAVES')),
    CONSTRAINT ck_usuario_intentos CHECK (intentos_fallidos >= 0)
);

CREATE TABLE parametro_hotel (
    id                   uuid          NOT NULL DEFAULT gen_random_uuid(),
    usuario_id           uuid          NOT NULL,
    vigente_desde        timestamptz   NOT NULL,
    nombre_hotel         varchar(150)  NOT NULL,
    ruc                  char(13)      NOT NULL,
    porcentaje_iva       numeric(5,2)  NOT NULL,
    hora_check_in        time          NOT NULL,
    hora_check_out       time          NOT NULL,
    horas_sin_penalidad  integer       NOT NULL,
    porcentaje_penalidad numeric(5,2)  NOT NULL,
    porcentaje_anticipo  numeric(5,2)  NOT NULL DEFAULT 30.00,
    max_consumidor_final numeric(12,2) NOT NULL,
    CONSTRAINT pk_parametro_hotel PRIMARY KEY (id),
    CONSTRAINT uk_parametro_hotel_vigente_desde UNIQUE (vigente_desde),
    CONSTRAINT fk_parametro_hotel_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id),
    CONSTRAINT ck_parametro_hotel_iva CHECK (porcentaje_iva BETWEEN 0 AND 100),
    CONSTRAINT ck_parametro_hotel_penalidad CHECK (porcentaje_penalidad BETWEEN 0 AND 100),
    CONSTRAINT ck_parametro_hotel_anticipo CHECK (porcentaje_anticipo BETWEEN 0 AND 100),
    CONSTRAINT ck_parametro_hotel_horas CHECK (horas_sin_penalidad >= 0),
    CONSTRAINT ck_parametro_hotel_max_cf CHECK (max_consumidor_final >= 0)
);

CREATE TABLE registro_bitacora (
    id         uuid         NOT NULL DEFAULT gen_random_uuid(),
    usuario_id uuid         NOT NULL,
    fecha_hora timestamptz  NOT NULL,
    accion     varchar(30)  NOT NULL,
    entidad    varchar(50)  NOT NULL,
    id_entidad varchar(50)  NOT NULL,
    CONSTRAINT pk_registro_bitacora PRIMARY KEY (id),
    CONSTRAINT fk_registro_bitacora_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id)
);

CREATE INDEX ix_parametro_hotel_usuario ON parametro_hotel (usuario_id);
CREATE INDEX ix_registro_bitacora_usuario ON registro_bitacora (usuario_id);
CREATE INDEX ix_registro_bitacora_fecha_hora ON registro_bitacora (fecha_hora);

-- Semillas.
-- Administrador inicial: la clave llega como hash BCrypt por el placeholder admin_clave_hash
-- (variable de entorno SGRH_ADMIN_CLAVE_HASH). Cédula y correo son provisionales: actualizarlos
-- con PUT /api/v1/usuarios/{id} tras el primer ingreso.
INSERT INTO usuario (id, nombres, cedula, correo, usuario, clave_hash, perfil, activo, intentos_fallidos)
VALUES ('00000000-0000-0000-0000-000000000001', 'Administrador del sistema', '0000000001',
        'admin@sgrh.local', 'admin', '${admin_clave_hash}', 'ADMINISTRADOR', true, 0);

-- Usuario técnico inactivo para acciones automáticas (P-10). Su clave_hash no es un hash BCrypt
-- válido, así que nunca coincide con ninguna contraseña; además está inactivo.
INSERT INTO usuario (id, nombres, cedula, correo, usuario, clave_hash, perfil, activo, intentos_fallidos)
VALUES ('00000000-0000-0000-0000-000000000002', 'Usuario técnico del sistema', '0000000002',
        'sistema@sgrh.local', 'sistema', '!sin-clave', 'ADMINISTRADOR', false, 0);
