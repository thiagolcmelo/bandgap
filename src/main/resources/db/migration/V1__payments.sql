-- The last four digits and the expiry date are all we may keep about a card.
CREATE TABLE payments (
  id           uuid        PRIMARY KEY,
  state        text        NOT NULL,
  last_four    text        NOT NULL,
  expiry_month integer     NOT NULL,
  expiry_year  integer     NOT NULL,
  currency     text        NOT NULL,
  amount       bigint      NOT NULL,
  version      bigint      NOT NULL,
  created_at   timestamptz NOT NULL DEFAULT now()
);

-- The history of each payment. Position 0 is its first change of state.
CREATE TABLE payment_transitions (
  payment_id uuid        NOT NULL REFERENCES payments (id),
  position   integer     NOT NULL,
  from_state text        NOT NULL,
  to_state   text        NOT NULL,
  reason     text        NOT NULL,
  actor      text        NOT NULL,
  created_at timestamptz NOT NULL DEFAULT now(),
  PRIMARY KEY (payment_id, position)
);
