CREATE TABLE events (
    id         BIGSERIAL    PRIMARY KEY,
    name       VARCHAR(200) NOT NULL,
    event_date TIMESTAMPTZ  NOT NULL,
    venue      VARCHAR(200) NOT NULL,
    price      BIGINT       NOT NULL CHECK (price >= 0),
    total      INTEGER      NOT NULL CHECK (total > 0),
    -- Chốt chặn cuối cùng: DB không bao giờ cho số vé âm
    remaining  INTEGER      NOT NULL CHECK (remaining >= 0 AND remaining <= total)
);

CREATE TABLE orders (
    id           UUID         PRIMARY KEY,
    event_id     BIGINT       NOT NULL REFERENCES events (id),
    full_name    VARCHAR(100) NOT NULL,
    email        VARCHAR(200) NOT NULL,
    phone        VARCHAR(20)  NOT NULL,
    quantity     INTEGER      NOT NULL CHECK (quantity BETWEEN 1 AND 4),
    status       VARCHAR(16)  NOT NULL CHECK (status IN ('PENDING', 'CONFIRMED', 'FAILED')),
    created_by   VARCHAR(64)  NOT NULL,
    created_az   VARCHAR(32)  NOT NULL,
    processed_by VARCHAR(64),
    processed_az VARCHAR(32),
    created_at   TIMESTAMPTZ  NOT NULL,
    processed_at TIMESTAMPTZ
);

CREATE INDEX idx_orders_event_id ON orders (event_id);
