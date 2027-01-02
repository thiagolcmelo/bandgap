-- The key is taken before its payment is saved, so payment_id can't be a foreign key.
CREATE TABLE idempotency_keys (
  idempotency_key varchar(255) PRIMARY KEY,
  fingerprint     text         NOT NULL,
  payment_id      uuid         NOT NULL,
  created_at      timestamptz  NOT NULL DEFAULT now()
);
