-- Módulo 12: anulación de facturas con nota de crédito (RF-22; DA-02).
-- Columnas según T02_02 (Figura 12). Sin número, XML ni intentos (P-09).

CREATE TABLE nota_credito (
    id                  uuid        NOT NULL DEFAULT gen_random_uuid(),
    factura_id          uuid        NOT NULL,
    motivo              text        NOT NULL,
    fecha_emision       timestamptz NOT NULL,
    estado              varchar(20) NOT NULL,
    numero_autorizacion varchar(49),
    CONSTRAINT pk_nota_credito PRIMARY KEY (id),
    CONSTRAINT uk_nota_credito_factura UNIQUE (factura_id),
    CONSTRAINT fk_nota_credito_factura FOREIGN KEY (factura_id) REFERENCES factura (id),
    CONSTRAINT ck_nota_credito_motivo CHECK (btrim(motivo) <> ''),
    CONSTRAINT ck_nota_credito_estado CHECK (estado IN ('PENDIENTE_ENVIO', 'AUTORIZADA', 'RECHAZADA')),
    CONSTRAINT ck_nota_credito_autorizacion CHECK ((estado = 'AUTORIZADA') = (numero_autorizacion IS NOT NULL))
);
