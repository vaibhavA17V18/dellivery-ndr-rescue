CREATE TABLE ndr.brands (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    connection_id UUID NOT NULL,
    name VARCHAR(150) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    UNIQUE (connection_id, name)
);

CREATE TABLE ndr.customers (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    brand_id UUID NOT NULL REFERENCES ndr.brands(id),

    name VARCHAR(200),
    phone VARCHAR(40) NOT NULL,
    preferred_language VARCHAR(30),

    opted_out BOOLEAN NOT NULL DEFAULT FALSE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    UNIQUE (brand_id, phone)
);

CREATE TABLE ndr.shipments (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    connection_id UUID NOT NULL,
    brand_id UUID NOT NULL REFERENCES ndr.brands(id),
    customer_id UUID NOT NULL REFERENCES ndr.customers(id),

    awb VARCHAR(100) NOT NULL,
    payment_mode VARCHAR(30) NOT NULL,
    cod_amount NUMERIC(12, 2) NOT NULL DEFAULT 0,
    items JSONB NOT NULL DEFAULT '[]'::JSONB,

    status VARCHAR(30) NOT NULL DEFAULT 'NDR',
    last_attempted_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),

    UNIQUE (connection_id, awb),

    CHECK (cod_amount >= 0)
);

CREATE TABLE ndr.addresses (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    shipment_id UUID NOT NULL REFERENCES ndr.shipments(id),
    source_event_id UUID NOT NULL UNIQUE
        REFERENCES ndr.inbox(event_id),

    line1 TEXT NOT NULL,
    landmark TEXT,
    city VARCHAR(150) NOT NULL,
    pincode VARCHAR(20) NOT NULL,

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE ndr.cases (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),

    source_event_id UUID NOT NULL UNIQUE
        REFERENCES ndr.inbox(event_id),

    connection_id UUID NOT NULL,
    ndr_id VARCHAR(100) NOT NULL,

    shipment_id UUID NOT NULL REFERENCES ndr.shipments(id),
    address_id UUID NOT NULL REFERENCES ndr.addresses(id),

    reason_code VARCHAR(100) NOT NULL,
    courier_remark TEXT,

    attempt_no INTEGER NOT NULL CHECK (attempt_no > 0),
    attempted_at TIMESTAMPTZ NOT NULL,

    priority_score INTEGER NOT NULL,

    status VARCHAR(30) NOT NULL DEFAULT 'OPEN'
        CHECK (
            status IN (
                'OPEN',
                'IN_PROGRESS',
                'HUMAN_REVIEW',
                'RESOLVED',
                'CLOSED'
            )
        ),

    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    resolved_at TIMESTAMPTZ,

    UNIQUE (connection_id, ndr_id)
);

CREATE INDEX idx_cases_priority
ON ndr.cases (
    priority_score DESC,
    attempted_at ASC
)
WHERE status = 'OPEN';

CREATE INDEX idx_cases_shipment
ON ndr.cases (shipment_id);

ALTER TABLE ndr.inbox
ADD COLUMN attempt_count INTEGER NOT NULL DEFAULT 0,
ADD COLUMN next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
ADD COLUMN last_error VARCHAR(150);

ALTER TABLE ndr.inbox
DROP CONSTRAINT inbox_status_check;

ALTER TABLE ndr.inbox
ADD CONSTRAINT inbox_status_check
CHECK (status IN ('PENDING', 'PROCESSED', 'FAILED'));

CREATE INDEX idx_inbox_retry
ON ndr.inbox (next_attempt_at, received_at)
WHERE status = 'PENDING';