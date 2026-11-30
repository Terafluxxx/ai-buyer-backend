ALTER TABLE accounts ADD CONSTRAINT accounts_balance_nonnegative CHECK (balance >= 0);
ALTER TABLE accounts ADD CONSTRAINT accounts_label_unique UNIQUE (label);
