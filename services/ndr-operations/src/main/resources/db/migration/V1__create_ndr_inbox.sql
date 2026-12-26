CREATE TABLE ndr.inbox (
    event_id UUID PRIMARY KEY,
    connection_id UUID NOT NULL,
    ndr_id VARCHAR(100) NOT NULL,
    event_type VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,

    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'PROCESSED')),

    received_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    processed_at TIMESTAMPTZ,

    UNIQUE (connection_id, ndr_id)
);

CREATE INDEX idx_inbox_pending
ON ndr.inbox (received_at)
WHERE status = 'PENDING';