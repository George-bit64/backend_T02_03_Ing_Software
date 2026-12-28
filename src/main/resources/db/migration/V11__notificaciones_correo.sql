-- Módulo 12: correo de confirmación de la reserva (RF-13; DA-02).
-- Columnas según T02_02 (Figura 12).

CREATE TABLE notificacion_correo (
    id          uuid        NOT NULL DEFAULT gen_random_uuid(),
    reserva_id  uuid        NOT NULL,
    estado      varchar(20) NOT NULL,
    intentos    integer     NOT NULL DEFAULT 0,
    -- Nulo mientras no se haya enviado.
    fecha_envio timestamptz,
    CONSTRAINT pk_notificacion_correo PRIMARY KEY (id),
    CONSTRAINT fk_notificacion_correo_reserva FOREIGN KEY (reserva_id) REFERENCES reserva (id),
    CONSTRAINT ck_notificacion_correo_estado CHECK (estado IN ('PENDIENTE', 'ENVIADA', 'ERROR', 'DESCARTADA')),
    CONSTRAINT ck_notificacion_correo_intentos CHECK (intentos >= 0),
    CONSTRAINT ck_notificacion_correo_envio CHECK ((estado = 'ENVIADA') = (fecha_envio IS NOT NULL))
);

CREATE INDEX ix_notificacion_correo_reserva ON notificacion_correo (reserva_id);
-- Para la tarea de envío.
CREATE INDEX ix_notificacion_correo_por_enviar ON notificacion_correo (intentos, id) WHERE estado = 'PENDIENTE';
