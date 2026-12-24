CREATE TABLE tms.connections (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name VARCHAR(100) NOT NULL,
    key_fingerprint VARCHAR(64) NOT NULL UNIQUE,
    credential_ciphertext BYTEA,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE tms.events (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    connection_id UUID NOT NULL REFERENCES tms.connections(id),
    ndr_id VARCHAR(100) NOT NULL,
    awb VARCHAR(100) NOT NULL,
    brand VARCHAR(150) NOT NULL,
    reason_code VARCHAR(100) NOT NULL,
    attempt_no INTEGER NOT NULL CHECK (attempt_no > 0),
    attempted_at TIMESTAMPTZ NOT NULL,
    payload JSONB NOT NULL,
    processing_status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (processing_status IN ('PENDING', 'PROCESSED')),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    processed_at TIMESTAMPTZ,
    UNIQUE (connection_id, ndr_id)
);

CREATE TABLE tms.polls (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    connection_id UUID NOT NULL REFERENCES tms.connections(id),
    status VARCHAR(20) NOT NULL DEFAULT 'RUNNING'
        CHECK (status IN ('RUNNING', 'COMPLETED', 'FAILED')),
    pages_fetched INTEGER NOT NULL DEFAULT 0,
    events_received INTEGER NOT NULL DEFAULT 0,
    next_page INTEGER,
    started_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at TIMESTAMPTZ
);

CREATE TABLE tms.requests (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    connection_id UUID NOT NULL REFERENCES tms.connections(id),
    method VARCHAR(10) NOT NULL,
    endpoint VARCHAR(200) NOT NULL,
    http_status INTEGER,
    duration_ms INTEGER CHECK (duration_ms >= 0),
    attempt_no INTEGER NOT NULL DEFAULT 1,
    error_code VARCHAR(100),
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE tms.writes (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    connection_id UUID NOT NULL REFERENCES tms.connections(id),
    action_id UUID NOT NULL,
    awb VARCHAR(100) NOT NULL,
    action_type VARCHAR(50) NOT NULL,
    idempotency_key VARCHAR(200) NOT NULL,
    request_payload JSONB NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'SUCCEEDED', 'FAILED', 'UNKNOWN')),
    attempt_count INTEGER NOT NULL DEFAULT 0,
    http_status INTEGER,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    completed_at TIMESTAMPTZ,
    UNIQUE (connection_id, action_id),
    UNIQUE (connection_id, idempotency_key)
);

CREATE TABLE tms.outbox (
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_id UUID NOT NULL REFERENCES tms.events(id),
    event_type VARCHAR(100) NOT NULL,
    payload JSONB NOT NULL,
    status VARCHAR(20) NOT NULL DEFAULT 'PENDING'
        CHECK (status IN ('PENDING', 'PROCESSING', 'SENT', 'FAILED')),
    attempt_count INTEGER NOT NULL DEFAULT 0,
    next_attempt_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    locked_until TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    sent_at TIMESTAMPTZ,
    UNIQUE (event_id, event_type)
);

CREATE INDEX idx_events_pending
ON tms.events (attempt_no DESC, created_at)
WHERE processing_status = 'PENDING';

CREATE INDEX idx_events_awb
ON tms.events (connection_id, awb);

CREATE INDEX idx_outbox_pending
ON tms.outbox (next_attempt_at)
WHERE status IN ('PENDING', 'FAILED');

CREATE INDEX idx_requests_created_at
ON tms.requests (connection_id, created_at);
