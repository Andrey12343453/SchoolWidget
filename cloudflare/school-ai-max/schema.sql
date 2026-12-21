PRAGMA foreign_keys = ON;

CREATE TABLE IF NOT EXISTS ai_users (
  id TEXT PRIMARY KEY,
  auth_subject TEXT UNIQUE,
  timezone TEXT NOT NULL DEFAULT 'UTC',
  created_at INTEGER NOT NULL DEFAULT (unixepoch()),
  updated_at INTEGER NOT NULL DEFAULT (unixepoch()),
  disabled INTEGER NOT NULL DEFAULT 0 CHECK (disabled IN (0, 1))
);

CREATE TABLE IF NOT EXISTS ai_conversations (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES ai_users(id) ON DELETE CASCADE,
  title TEXT NOT NULL DEFAULT 'Новый чат',
  model_route TEXT NOT NULL DEFAULT 'auto',
  created_at INTEGER NOT NULL DEFAULT (unixepoch()),
  updated_at INTEGER NOT NULL DEFAULT (unixepoch()),
  archived_at INTEGER
);
CREATE INDEX IF NOT EXISTS idx_ai_conversations_user_updated
  ON ai_conversations(user_id, updated_at DESC);

CREATE TABLE IF NOT EXISTS ai_messages (
  id TEXT PRIMARY KEY,
  conversation_id TEXT NOT NULL REFERENCES ai_conversations(id) ON DELETE CASCADE,
  user_id TEXT NOT NULL REFERENCES ai_users(id) ON DELETE CASCADE,
  role TEXT NOT NULL CHECK (role IN ('user', 'assistant', 'system', 'tool')),
  content TEXT NOT NULL,
  status TEXT NOT NULL DEFAULT 'complete'
    CHECK (status IN ('pending', 'complete', 'failed')),
  input_tokens INTEGER NOT NULL DEFAULT 0,
  output_tokens INTEGER NOT NULL DEFAULT 0,
  created_at INTEGER NOT NULL DEFAULT (unixepoch())
);
CREATE INDEX IF NOT EXISTS idx_ai_messages_conversation_created
  ON ai_messages(conversation_id, created_at);

CREATE TABLE IF NOT EXISTS ai_memories (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES ai_users(id) ON DELETE CASCADE,
  memory_text TEXT NOT NULL,
  source_message_id TEXT REFERENCES ai_messages(id) ON DELETE SET NULL,
  created_at INTEGER NOT NULL DEFAULT (unixepoch()),
  updated_at INTEGER NOT NULL DEFAULT (unixepoch()),
  expires_at INTEGER
);
CREATE INDEX IF NOT EXISTS idx_ai_memories_user
  ON ai_memories(user_id, updated_at DESC);

CREATE TABLE IF NOT EXISTS ai_usage_daily (
  user_id TEXT NOT NULL REFERENCES ai_users(id) ON DELETE CASCADE,
  usage_date TEXT NOT NULL,
  messages_used INTEGER NOT NULL DEFAULT 0,
  searches_used INTEGER NOT NULL DEFAULT 0,
  images_used INTEGER NOT NULL DEFAULT 0,
  documents_used INTEGER NOT NULL DEFAULT 0,
  voice_seconds_used INTEGER NOT NULL DEFAULT 0,
  updated_at INTEGER NOT NULL DEFAULT (unixepoch()),
  PRIMARY KEY (user_id, usage_date)
);

CREATE TABLE IF NOT EXISTS ai_requests (
  request_id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES ai_users(id) ON DELETE CASCADE,
  conversation_id TEXT REFERENCES ai_conversations(id) ON DELETE SET NULL,
  status TEXT NOT NULL CHECK (status IN ('reserved', 'running', 'succeeded', 'failed', 'refunded')),
  quota_date TEXT NOT NULL,
  reserved_messages INTEGER NOT NULL DEFAULT 1,
  reserved_searches INTEGER NOT NULL DEFAULT 0,
  reserved_images INTEGER NOT NULL DEFAULT 0,
  reserved_documents INTEGER NOT NULL DEFAULT 0,
  reserved_voice_seconds INTEGER NOT NULL DEFAULT 0,
  input_tokens INTEGER NOT NULL DEFAULT 0,
  output_tokens INTEGER NOT NULL DEFAULT 0,
  estimated_cost_microusd INTEGER NOT NULL DEFAULT 0,
  actual_cost_microusd INTEGER NOT NULL DEFAULT 0,
  error_code TEXT,
  created_at INTEGER NOT NULL DEFAULT (unixepoch()),
  finished_at INTEGER
);
CREATE INDEX IF NOT EXISTS idx_ai_requests_user_created
  ON ai_requests(user_id, created_at DESC);

CREATE TABLE IF NOT EXISTS ai_monthly_budget (
  month TEXT PRIMARY KEY,
  budget_limit_microusd INTEGER NOT NULL DEFAULT 0,
  reserved_cost_microusd INTEGER NOT NULL DEFAULT 0,
  actual_cost_microusd INTEGER NOT NULL DEFAULT 0,
  emergency_stop INTEGER NOT NULL DEFAULT 0 CHECK (emergency_stop IN (0, 1)),
  updated_at INTEGER NOT NULL DEFAULT (unixepoch())
);

CREATE TABLE IF NOT EXISTS ai_preferences (
  user_id TEXT PRIMARY KEY REFERENCES ai_users(id) ON DELETE CASCADE,
  memory_enabled INTEGER NOT NULL DEFAULT 1 CHECK (memory_enabled IN (0, 1)),
  web_enabled INTEGER NOT NULL DEFAULT 1 CHECK (web_enabled IN (0, 1)),
  voice_enabled INTEGER NOT NULL DEFAULT 1 CHECK (voice_enabled IN (0, 1)),
  updated_at INTEGER NOT NULL DEFAULT (unixepoch())
);

CREATE TABLE IF NOT EXISTS ai_attachments (
  id TEXT PRIMARY KEY,
  user_id TEXT NOT NULL REFERENCES ai_users(id) ON DELETE CASCADE,
  conversation_id TEXT REFERENCES ai_conversations(id) ON DELETE SET NULL,
  object_key TEXT NOT NULL UNIQUE,
  mime_type TEXT NOT NULL,
  size_bytes INTEGER NOT NULL CHECK (size_bytes >= 0),
  page_count INTEGER,
  created_at INTEGER NOT NULL DEFAULT (unixepoch()),
  expires_at INTEGER
);

CREATE TABLE IF NOT EXISTS ai_action_logs (
  id TEXT PRIMARY KEY,
  user_id TEXT REFERENCES ai_users(id) ON DELETE SET NULL,
  action_name TEXT NOT NULL,
  status TEXT NOT NULL,
  metadata_json TEXT,
  created_at INTEGER NOT NULL DEFAULT (unixepoch())
);
CREATE INDEX IF NOT EXISTS idx_ai_action_logs_created
  ON ai_action_logs(created_at DESC);
