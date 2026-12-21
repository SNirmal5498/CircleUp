CREATE TABLE expense_service.group_balance_locks (
    group_id UUID PRIMARY KEY,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE TABLE expense_service.settlements (
    id UUID PRIMARY KEY,
    group_id UUID NOT NULL,
    from_user_id UUID NOT NULL,
    to_user_id UUID NOT NULL,
    amount NUMERIC(14, 2) NOT NULL,
    status VARCHAR(20) NOT NULL,
    note VARCHAR(255),
    idempotency_key VARCHAR(100),
    recorded_by_user_id UUID,
    settled_at TIMESTAMP WITH TIME ZONE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_settlements_amount_positive CHECK (amount > 0),
    CONSTRAINT chk_settlements_distinct_users CHECK (from_user_id <> to_user_id),
    CONSTRAINT chk_settlements_status CHECK (status IN ('PARTIAL', 'COMPLETED')),
    CONSTRAINT uq_settlements_group_idempotency UNIQUE (group_id, idempotency_key)
);

CREATE INDEX idx_settlements_group_id ON expense_service.settlements (group_id);
CREATE INDEX idx_settlements_from_user_id ON expense_service.settlements (from_user_id);
CREATE INDEX idx_settlements_to_user_id ON expense_service.settlements (to_user_id);
CREATE INDEX idx_settlements_settled_at ON expense_service.settlements (settled_at);
