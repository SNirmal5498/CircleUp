CREATE SCHEMA IF NOT EXISTS expense_service;

CREATE TABLE expense_service.expenses (
    id UUID PRIMARY KEY,
    group_id UUID NOT NULL,
    description VARCHAR(255) NOT NULL,
    total_amount NUMERIC(14, 2) NOT NULL,
    split_type VARCHAR(20) NOT NULL,
    paid_by_user_id UUID NOT NULL,
    expense_date DATE NOT NULL,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT chk_expenses_total_amount_positive CHECK (total_amount > 0),
    CONSTRAINT chk_expenses_split_type CHECK (split_type IN ('EQUAL', 'FIXED', 'PERCENTAGE'))
);

CREATE TABLE expense_service.expense_splits (
    id UUID PRIMARY KEY,
    expense_id UUID NOT NULL,
    user_id UUID NOT NULL,
    share_amount NUMERIC(14, 2) NOT NULL,
    paid_amount NUMERIC(14, 2) NOT NULL DEFAULT 0.00,
    share_percentage NUMERIC(5, 2),
    created_at TIMESTAMP WITH TIME ZONE NOT NULL,
    CONSTRAINT fk_expense_splits_expense
        FOREIGN KEY (expense_id)
        REFERENCES expense_service.expenses (id)
        ON DELETE CASCADE,
    CONSTRAINT uq_expense_splits_expense_user UNIQUE (expense_id, user_id),
    CONSTRAINT chk_expense_splits_share_amount_non_negative CHECK (share_amount >= 0),
    CONSTRAINT chk_expense_splits_paid_amount_non_negative CHECK (paid_amount >= 0),
    CONSTRAINT chk_expense_splits_percentage_range CHECK (
        share_percentage IS NULL OR (share_percentage >= 0 AND share_percentage <= 100)
    )
);

CREATE INDEX idx_expenses_group_id ON expense_service.expenses (group_id);
CREATE INDEX idx_expenses_paid_by_user_id ON expense_service.expenses (paid_by_user_id);
CREATE INDEX idx_expenses_expense_date ON expense_service.expenses (expense_date);
CREATE INDEX idx_expense_splits_expense_id ON expense_service.expense_splits (expense_id);
CREATE INDEX idx_expense_splits_user_id ON expense_service.expense_splits (user_id);
