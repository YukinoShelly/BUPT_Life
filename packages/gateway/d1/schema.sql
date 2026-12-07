-- Cloudflare D1 Schema (Zero Plaintext Password Policy)
CREATE TABLE IF NOT EXISTS ucloud_tokens (
  username_hash TEXT PRIMARY KEY,
  encrypted_userinfo TEXT NOT NULL,
  key_version INTEGER NOT NULL DEFAULT 1,
  expires_at INTEGER NOT NULL,
  updated_at INTEGER NOT NULL
);

CREATE TABLE IF NOT EXISTS homeworks_cache (
  activity_id TEXT PRIMARY KEY,
  site_id TEXT NOT NULL,
  course_name TEXT NOT NULL,
  teachers TEXT NOT NULL,
  activity_name TEXT NOT NULL,
  end_time TEXT,
  updated_at INTEGER NOT NULL
);

CREATE INDEX IF NOT EXISTS idx_homeworks_updated ON homeworks_cache(updated_at);
