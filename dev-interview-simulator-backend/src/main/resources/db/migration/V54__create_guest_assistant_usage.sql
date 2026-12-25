CREATE TABLE guest_assistant_usage (
    id BIGSERIAL PRIMARY KEY,
    kind VARCHAR(16) NOT NULL,
    guest_id_hash VARCHAR(64),
    ip_hash VARCHAR(64),
    simulation_id BIGINT,
    user_id BIGINT,
    created_at TIMESTAMP NOT NULL DEFAULT NOW()
);

CREATE INDEX idx_guest_assistant_usage_kind_guest_created
    ON guest_assistant_usage (kind, guest_id_hash, created_at);

CREATE INDEX idx_guest_assistant_usage_kind_ip_created
    ON guest_assistant_usage (kind, ip_hash, created_at);

CREATE INDEX idx_guest_assistant_usage_kind_user_created
    ON guest_assistant_usage (kind, user_id, created_at);
