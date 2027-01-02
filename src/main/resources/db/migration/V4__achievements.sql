-- user_badge and badge were created early on but never used: nothing could read or write them. Achievements are
-- listed in the code (Achievement.java), so user_badge now names one directly and the badge table isn't needed.
-- Only touches them while they are empty. Hibernate then adds the new columns, and creates completed_challenge.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = current_schema() AND table_name = 'user_badge' AND column_name = 'badge_id') THEN
        IF EXISTS (SELECT 1 FROM user_badge) THEN
            RAISE EXCEPTION 'user_badge has rows nobody expected. Look at them before running this migration.';
        END IF;
        ALTER TABLE user_badge DROP COLUMN badge_id;
        ALTER TABLE user_badge ADD COLUMN achievement varchar(40) NOT NULL;
        ALTER TABLE user_badge ADD COLUMN earned_on date NOT NULL;
        ALTER TABLE user_badge ADD CONSTRAINT uk_user_badge_user_achievement UNIQUE (user_id, achievement);
        IF NOT EXISTS (SELECT 1 FROM badge) THEN
            DROP TABLE badge;
        END IF;
    END IF;
END $$;
