-- Additive only. Never alter or delete existing shipment, case, or policy data.
CREATE TABLE ndr.brand_policy_index_state (
 brand_id UUID PRIMARY KEY REFERENCES ndr.brands(id),
 required_chunks INTEGER NOT NULL DEFAULT 0 CHECK(required_chunks>=0),
 status VARCHAR(16) NOT NULL CHECK(status IN ('PENDING','READY')),
 updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
