ALTER TABLE expense_service.expenses
    DROP CONSTRAINT chk_expenses_split_type;

ALTER TABLE expense_service.expenses
    ADD CONSTRAINT chk_expenses_split_type
    CHECK (split_type IN ('EQUAL', 'FIXED', 'PERCENTAGE', 'CUSTOM'));
