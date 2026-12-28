-- Módulo 9: facturación electrónica (RF-19, RF-20, RF-22; RN-06; DA-02).
-- Columnas según T02_02 (Figura 12, Tabla 11).

CREATE TABLE factura (
    id                  uuid          NOT NULL DEFAULT gen_random_uuid(),
    reserva_id          uuid          NOT NULL,
    -- Nulo = consumidor final.
    cliente_id          uuid,
    numero              varchar(17)   NOT NULL,
    fecha_emision       timestamptz   NOT NULL,
    subtotal            numeric(12,2) NOT NULL,
    descuento           numeric(12,2) NOT NULL DEFAULT 0.00,
    iva                 numeric(12,2) NOT NULL,
    total               numeric(12,2) NOT NULL,
    estado              varchar(20)   NOT NULL,
    xml_firmado         text          NOT NULL,
    numero_autorizacion varchar(49),
    intentos_envio      integer       NOT NULL DEFAULT 0,
    CONSTRAINT pk_factura PRIMARY KEY (id),
    CONSTRAINT uk_factura_numero UNIQUE (numero),
    CONSTRAINT fk_factura_reserva FOREIGN KEY (reserva_id) REFERENCES reserva (id),
    CONSTRAINT fk_factura_cliente FOREIGN KEY (cliente_id) REFERENCES cliente (id),
    CONSTRAINT ck_factura_numero CHECK (numero ~ '^[0-9]{3}-[0-9]{3}-[0-9]{9}$'),
    CONSTRAINT ck_factura_importes CHECK (subtotal >= 0 AND descuento >= 0 AND iva >= 0
        AND total = subtotal - descuento + iva),
    CONSTRAINT ck_factura_intentos CHECK (intentos_envio >= 0),
    CONSTRAINT ck_factura_estado CHECK (estado IN
        ('GENERADA', 'PENDIENTE_ENVIO', 'ERROR_ENVIO', 'AUTORIZADA', 'RECHAZADA', 'ANULADA')),
    CONSTRAINT ck_factura_autorizacion CHECK
        (estado NOT IN ('AUTORIZADA', 'ANULADA') OR numero_autorizacion IS NOT NULL)
);

-- Una sola factura vigente por reserva.
CREATE UNIQUE INDEX uk_factura_reserva_vigente ON factura (reserva_id)
    WHERE estado NOT IN ('ANULADA', 'RECHAZADA');

-- RF-22: una factura AUTORIZADA no se elimina ni se altera; solo puede pasar a ANULADA. La ANULADA
-- también queda fija: si no, bastaría con anularla primero para poder alterarla.
CREATE FUNCTION tg_factura_inmutable() RETURNS trigger
LANGUAGE plpgsql AS $$
DECLARE
    v_comparada factura;
BEGIN
    IF TG_OP = 'UPDATE' AND OLD.estado = 'AUTORIZADA' AND NEW.estado = 'ANULADA' THEN
        v_comparada := NEW;
        v_comparada.estado := OLD.estado;
        IF v_comparada IS NOT DISTINCT FROM OLD THEN
            RETURN NEW;
        END IF;
    END IF;
    RAISE EXCEPTION 'Una factura autorizada no se puede eliminar ni alterar'
        USING ERRCODE = 'restrict_violation', CONSTRAINT = 'ck_factura_inmutable';
END;
$$;

CREATE TRIGGER tr_factura_inmutable
    BEFORE UPDATE OR DELETE ON factura
    FOR EACH ROW WHEN (OLD.estado IN ('AUTORIZADA', 'ANULADA'))
    EXECUTE FUNCTION tg_factura_inmutable();

CREATE INDEX ix_factura_reserva ON factura (reserva_id);
CREATE INDEX ix_factura_cliente ON factura (cliente_id);
-- Para la tarea de reintentos.
CREATE INDEX ix_factura_por_enviar ON factura (fecha_emision)
    WHERE estado IN ('GENERADA', 'PENDIENTE_ENVIO');
