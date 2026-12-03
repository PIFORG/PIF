-- FinStories social layer: likes, moderated comments, optional A/B votes.
-- Additive only: no existing table is altered.

CREATE TABLE story_likes (
  id UUID PRIMARY KEY,
  user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  story_slug VARCHAR(80) NOT NULL,
  created_at TIMESTAMP(3) NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
  UNIQUE(user_id, story_slug)
);
CREATE INDEX story_likes_story_slug_idx ON story_likes(story_slug);

CREATE TABLE story_comments (
  id UUID PRIMARY KEY,
  user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  story_slug VARCHAR(80) NOT NULL,
  body VARCHAR(500) NOT NULL,
  status VARCHAR(16) NOT NULL, -- VISIBLE | FLAGGED | REMOVED
  vote VARCHAR(8), -- A | B | null
  created_at TIMESTAMP(3) NOT NULL DEFAULT (NOW() AT TIME ZONE 'UTC'),
  moderated_at TIMESTAMP(3)
);
CREATE INDEX story_comments_story_visible_idx ON story_comments(story_slug, status, created_at DESC);
