-- Módulo 7: pagos con su ingreso y su asiento contable (RF-21, RF-23, RF-25).
-- Columnas según T02_02 (Figuras 12 y 13, Tabla 11).

CREATE TABLE pago (
    id         uuid          NOT NULL DEFAULT gen_random_uuid(),
    reserva_id uuid          NOT NULL,
    usuario_id uuid          NOT NULL,
    forma_pago varchar(20)   NOT NULL,
    valor      numeric(12,2) NOT NULL,
    fecha      timestamptz   NOT NULL,
    referencia varchar(100)  NOT NULL,
    CONSTRAINT pk_pago PRIMARY KEY (id),
    CONSTRAINT fk_pago_reserva FOREIGN KEY (reserva_id) REFERENCES reserva (id),
    CONSTRAINT fk_pago_usuario FOREIGN KEY (usuario_id) REFERENCES usuario (id),
    CONSTRAINT ck_pago_valor CHECK (valor > 0),
    CONSTRAINT ck_pago_forma_pago CHECK (forma_pago IN ('EFECTIVO', 'TARJETA', 'TRANSFERENCIA'))
);

-- Diario de caja: un ingreso por pago (RF-23).
CREATE TABLE ingreso (
    id      uuid          NOT NULL DEFAULT gen_random_uuid(),
    pago_id uuid          NOT NULL,
    fecha   date          NOT NULL,
    valor   numeric(12,2) NOT NULL,
    CONSTRAINT pk_ingreso PRIMARY KEY (id),
    CONSTRAINT uk_ingreso_pago UNIQUE (pago_id),
    CONSTRAINT fk_ingreso_pago FOREIGN KEY (pago_id) REFERENCES pago (id),
    CONSTRAINT ck_ingreso_valor CHECK (valor > 0)
);

-- La secuencia no se devuelve si la transacción falla: la numeración puede tener saltos.
CREATE SEQUENCE seq_asiento_contable_numero AS integer;

-- gasto_id queda sin clave foránea hasta que el Módulo 10 cree la tabla gasto.
CREATE TABLE asiento_contable (
    id         uuid         NOT NULL DEFAULT gen_random_uuid(),
    ingreso_id uuid,
    gasto_id   uuid,
    numero     integer      NOT NULL DEFAULT nextval('seq_asiento_contable_numero'),
    fecha      date         NOT NULL,
    detalle    varchar(200) NOT NULL,
    CONSTRAINT pk_asiento_contable PRIMARY KEY (id),
    CONSTRAINT uk_asiento_contable_numero UNIQUE (numero),
    CONSTRAINT uk_asiento_contable_ingreso UNIQUE (ingreso_id),
    CONSTRAINT uk_asiento_contable_gasto UNIQUE (gasto_id),
    CONSTRAINT fk_asiento_contable_ingreso FOREIGN KEY (ingreso_id) REFERENCES ingreso (id),
    CONSTRAINT ck_asiento_contable_origen CHECK (num_nonnulls(ingreso_id, gasto_id) = 1)
);
ALTER SEQUENCE seq_asiento_contable_numero OWNED BY asiento_contable.numero;

CREATE TABLE linea_asiento (
    asiento_id    uuid                    NOT NULL,
    orden         integer                 NOT NULL,
    cuenta_codigo varchar(20) COLLATE "C" NOT NULL,
    debe          numeric(12,2)           NOT NULL,
    haber         numeric(12,2)           NOT NULL,
    CONSTRAINT pk_linea_asiento PRIMARY KEY (asiento_id, orden),
    CONSTRAINT fk_linea_asiento_asiento FOREIGN KEY (asiento_id) REFERENCES asiento_contable (id),
    -- Sin borrado en cascada: una cuenta con movimientos no se elimina (RF-03).
    CONSTRAINT fk_linea_asiento_cuenta FOREIGN KEY (cuenta_codigo) REFERENCES cuenta_contable (codigo),
    CONSTRAINT ck_linea_asiento_orden CHECK (orden >= 1),
    -- Debe o haber mayor que cero, nunca ambos.
    CONSTRAINT ck_linea_asiento_importe CHECK (debe >= 0 AND haber >= 0 AND (debe > 0) <> (haber > 0))
);

-- Cuadre contable (RF-25): se verifica al confirmar la transacción, cuando ya están todas las líneas.
CREATE FUNCTION verificar_cuadre_asiento(p_asiento_id uuid) RETURNS void
LANGUAGE plpgsql AS $$
DECLARE
    v_lineas integer;
    v_debe   numeric;
    v_haber  numeric;
BEGIN
    -- El bloqueo evita que dos transacciones descuadren el mismo asiento sin verse entre sí.
    PERFORM 1 FROM asiento_contable WHERE id = p_asiento_id FOR UPDATE;
    IF NOT FOUND THEN
        RETURN; -- el asiento se eliminó en la misma transacción
    END IF;
    SELECT count(*), coalesce(sum(debe), 0), coalesce(sum(haber), 0)
      INTO v_lineas, v_debe, v_haber
      FROM linea_asiento WHERE asiento_id = p_asiento_id;
    IF v_lineas < 2 OR v_debe <> v_haber THEN
        RAISE EXCEPTION 'El asiento contable no está cuadrado o tiene menos de dos líneas'
            USING ERRCODE = 'check_violation', CONSTRAINT = 'ck_asiento_contable_cuadre';
    END IF;
END;
$$;

CREATE FUNCTION tg_cuadre_por_asiento() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    PERFORM verificar_cuadre_asiento(NEW.id);
    RETURN NULL;
END;
$$;

CREATE FUNCTION tg_cuadre_por_linea() RETURNS trigger
LANGUAGE plpgsql AS $$
BEGIN
    IF TG_OP <> 'INSERT' THEN
        PERFORM verificar_cuadre_asiento(OLD.asiento_id);
    END IF;
    IF TG_OP <> 'DELETE' THEN
        PERFORM verificar_cuadre_asiento(NEW.asiento_id);
    END IF;
    RETURN NULL;
END;
$$;

-- Este disparador detecta también el asiento que no tiene ninguna línea.
CREATE CONSTRAINT TRIGGER tr_asiento_contable_cuadre
    AFTER INSERT ON asiento_contable
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION tg_cuadre_por_asiento();

CREATE CONSTRAINT TRIGGER tr_linea_asiento_cuadre
    AFTER INSERT OR UPDATE OR DELETE ON linea_asiento
    DEFERRABLE INITIALLY DEFERRED
    FOR EACH ROW EXECUTE FUNCTION tg_cuadre_por_linea();

CREATE INDEX ix_pago_reserva ON pago (reserva_id);
CREATE INDEX ix_pago_usuario ON pago (usuario_id);
CREATE INDEX ix_linea_asiento_cuenta ON linea_asiento (cuenta_codigo);
