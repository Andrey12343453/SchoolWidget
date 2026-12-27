CREATE TABLE IF NOT EXISTS premium_orders (
  order_id TEXT PRIMARY KEY,
  telegram_id TEXT NOT NULL,
  plan_id TEXT NOT NULL,
  amount_rub INTEGER NOT NULL,
  days INTEGER NOT NULL,
  status TEXT NOT NULL DEFAULT 'created',
  provider_payment_id TEXT UNIQUE,
  created_at INTEGER NOT NULL,
  paid_at INTEGER
);
CREATE INDEX IF NOT EXISTS idx_premium_orders_telegram ON premium_orders(telegram_id, created_at DESC);
CREATE TABLE IF NOT EXISTS premium_access (
  telegram_id TEXT PRIMARY KEY,
  expires_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);
CREATE TABLE IF NOT EXISTS premium_webhook_events (
  event_id TEXT PRIMARY KEY,
  received_at INTEGER NOT NULL
);
