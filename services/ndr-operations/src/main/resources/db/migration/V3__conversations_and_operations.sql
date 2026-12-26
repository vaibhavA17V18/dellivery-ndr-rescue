CREATE TABLE ndr.brand_config (
 brand_id UUID PRIMARY KEY REFERENCES ndr.brands(id),
 tone VARCHAR(40) NOT NULL DEFAULT 'friendly',
 languages JSONB NOT NULL DEFAULT '["en","hi","hinglish","ta"]',
 allowed_actions JSONB NOT NULL DEFAULT '["reattempt","address","payment-mode","rto","opt-out"]',
 updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE ndr.conversations (
 id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
 case_id UUID NOT NULL UNIQUE REFERENCES ndr.cases(id),
 mode VARCHAR(20) NOT NULL DEFAULT 'AI' CHECK(mode IN ('AI','HUMAN','CLOSED')),
 language VARCHAR(20) NOT NULL DEFAULT 'en',
 state JSONB NOT NULL DEFAULT '{}',
 contacted_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 last_customer_at TIMESTAMPTZ,
 reminder_at TIMESTAMPTZ,
 voice_at TIMESTAMPTZ,
 resolved_at TIMESTAMPTZ,
 outcome VARCHAR(40),
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE ndr.messages (
 id BIGSERIAL PRIMARY KEY,
 conversation_id UUID NOT NULL REFERENCES ndr.conversations(id),
 actor VARCHAR(20) NOT NULL CHECK(actor IN ('AGENT','CUSTOMER','HUMAN','SYSTEM')),
 text TEXT NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE ndr.timeline (
 id BIGSERIAL PRIMARY KEY,
 case_id UUID NOT NULL REFERENCES ndr.cases(id),
 kind VARCHAR(50) NOT NULL,
 detail JSONB NOT NULL DEFAULT '{}',
 created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE TABLE ndr.actions (
 id UUID PRIMARY KEY,
 conversation_id UUID NOT NULL REFERENCES ndr.conversations(id),
 action_type VARCHAR(40) NOT NULL,
 payload JSONB NOT NULL,
 status VARCHAR(20) NOT NULL,
 created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE INDEX idx_conversation_reminders ON ndr.conversations(contacted_at) WHERE mode='AI' AND reminder_at IS NULL;
CREATE INDEX idx_messages_conversation ON ndr.messages(conversation_id,id);
CREATE INDEX idx_timeline_case ON ndr.timeline(case_id,id);
CREATE TABLE ndr.channel_receipts (
 provider VARCHAR(20) NOT NULL,
 message_id VARCHAR(200) NOT NULL,
 received_at TIMESTAMPTZ NOT NULL DEFAULT now(),
 PRIMARY KEY(provider,message_id)
);
CREATE TABLE ndr.operator_control (
 conversation_id UUID PRIMARY KEY REFERENCES ndr.conversations(id),
 paused BOOLEAN NOT NULL DEFAULT FALSE,
 updated_at TIMESTAMPTZ NOT NULL DEFAULT now()
);

INSERT INTO ndr.timeline(case_id,kind,detail,created_at)
SELECT id,'NDR_INGESTED',jsonb_build_object('reason',reason_code,'attempt',attempt_no,'attempted_at',attempted_at),created_at FROM ndr.cases;
