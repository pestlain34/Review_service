CREATE TABLE idempotency_key(
    id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    key_value VARCHAR(255) NOT NULL,
    user_id UUID NOT NULL,
    status_code INT,
    response_body TEXT,
    created_at TIMESTAMPTZ NOT NULL,
    CONSTRAINT fk_idempotency_user FOREIGN KEY (user_id) REFERENCES users(id),
    CONSTRAINT uq_idempotency_user_key UNIQUE(user_id, key_value)
);