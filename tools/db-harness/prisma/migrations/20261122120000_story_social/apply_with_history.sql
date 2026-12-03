-- Apply social tables + record migration history (idempotent enough for local).

CREATE TABLE IF NOT EXISTS story_likes (
  id UUID PRIMARY KEY,
  user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  story_slug VARCHAR(80) NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
  UNIQUE(user_id, story_slug)
);
CREATE INDEX IF NOT EXISTS story_likes_story_slug_idx ON story_likes(story_slug);

CREATE TABLE IF NOT EXISTS story_comments (
  id UUID PRIMARY KEY,
  user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  story_slug VARCHAR(80) NOT NULL,
  body VARCHAR(500) NOT NULL,
  status VARCHAR(16) NOT NULL,
  vote VARCHAR(8),
  created_at TIMESTAMP(3) NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
  moderated_at TIMESTAMP(3)
);
CREATE INDEX IF NOT EXISTS story_comments_story_visible_idx ON story_comments(story_slug, status, created_at DESC);

INSERT INTO _prisma_migrations (id, checksum, finished_at, migration_name, logs, rolled_back_at, started_at, applied_steps_count)
SELECT gen_random_uuid()::text, 'manual', NOW(), '20261122120000_story_social', NULL, NULL, NOW(), 1
WHERE NOT EXISTS (
  SELECT 1 FROM _prisma_migrations WHERE migration_name = '20261122120000_story_social'
);
