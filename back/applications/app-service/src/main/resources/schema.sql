CREATE TABLE IF NOT EXISTS tarjeta (
    id                    VARCHAR(20) PRIMARY KEY,
    cliente_id            VARCHAR(20) NOT NULL,
    numero_ultimos4       CHAR(4)     NOT NULL,
    numero_hash           CHAR(64)    NOT NULL,
    franquicia            VARCHAR(20) NOT NULL,
    estado                VARCHAR(20) NOT NULL,
    cupo_total            BIGINT      NOT NULL CHECK (cupo_total >= 0),
    interes_mora          BIGINT      NOT NULL CHECK (interes_mora >= 0),
    cuota_manejo          BIGINT      NOT NULL CHECK (cuota_manejo >= 0),
    interes_corriente     BIGINT      NOT NULL CHECK (interes_corriente >= 0),
    capital_facturado     BIGINT      NOT NULL CHECK (capital_facturado >= 0),
    capital_no_facturado  BIGINT      NOT NULL CHECK (capital_no_facturado >= 0),
    fecha_corte           DATE        NOT NULL,
    fecha_limite_pago     DATE        NOT NULL
);

CREATE TABLE IF NOT EXISTS pago (
    id                         VARCHAR(20) PRIMARY KEY,
    tarjeta_id                 VARCHAR(20) NOT NULL REFERENCES tarjeta (id),
    cuenta_origen_ultimos4     CHAR(4)     NOT NULL,
    cuenta_origen_hash         CHAR(64)    NOT NULL,
    monto                      BIGINT      NOT NULL CHECK (monto > 0),
    estado                     VARCHAR(20) NOT NULL,
    canal                      VARCHAR(20) NOT NULL,
    recibido_en                TIMESTAMPTZ NOT NULL,
    creado_en                  TIMESTAMPTZ NOT NULL,
    expira_en                  TIMESTAMPTZ,
    idempotency_key            VARCHAR(64),
    payload_hash               CHAR(64),
    motivo                     VARCHAR(60)
);

CREATE UNIQUE INDEX IF NOT EXISTS ux_pago_idempotencia
    ON pago (tarjeta_id, idempotency_key)
    WHERE idempotency_key IS NOT NULL;

CREATE INDEX IF NOT EXISTS ix_pago_tarjeta_estado_fecha
    ON pago (tarjeta_id, estado, recibido_en);

CREATE INDEX IF NOT EXISTS ix_pago_pendientes_expira
    ON pago (estado, expira_en)
    WHERE estado = 'PENDIENTE';

CREATE SEQUENCE IF NOT EXISTS pago_id_seq START WITH 83001;
