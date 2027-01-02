-- Finds payments stuck in PENDING without reading the whole table. It holds only those rows, so it
-- stays tiny.
CREATE INDEX payments_pending_created_at ON payments (created_at) WHERE state = 'PENDING';
