-- When someone finished (or skipped) the welcome and the dashboard tour. Empty means not yet.
-- People who already have an account know their way around, so they count as done and can replay the tour in Settings.
-- Does nothing on an empty database: Hibernate creates the columns there.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.tables
               WHERE table_schema = current_schema() AND table_name = 'user_entity') THEN
        ALTER TABLE user_entity ADD COLUMN IF NOT EXISTS welcomed_at timestamp(6);
        ALTER TABLE user_entity ADD COLUMN IF NOT EXISTS toured_at timestamp(6);
        UPDATE user_entity SET welcomed_at = now(), toured_at = now();
    END IF;
END $$;
