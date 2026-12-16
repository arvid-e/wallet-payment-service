CREATE TABLE transactions (
  id UUID PRIMARY KEY DEFAULT gen_random_uuid(),
  initiator_account_id UUID NOT NULL REFERENCES accounts(id),
  transaction_type VARCHAR(20) NOT NULL,
  transaction_status VARCHAR(20) NOT NULL,
  currency VARCHAR(3) NOT NULL REFERENCES currencies(code),
  idempotency_key VARCHAR(255) NOT NULL,
  created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
  CONSTRAINT transactions_account_idempotency_key UNIQUE (initiator_account_id, idempotency_key),
  CONSTRAINT transactions_id_currency_key UNIQUE (id, currency),
  CONSTRAINT transaction_type_valid
    CHECK (transaction_type IN ('DEPOSIT', 'WITHDRAW', 'TRANSFER')),
  CONSTRAINT transaction_status_valid
    CHECK (transaction_status IN ('PENDING', 'COMPLETED', 'FAILED'))
);
