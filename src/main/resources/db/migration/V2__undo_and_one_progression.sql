-- XP is now the only stored progression value; the level is worked out from it (service/Progression.java).
-- Points were always half of the XP for a session, so anyone whose points say more than their XP keeps the
-- higher amount. Does nothing on an empty database.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = current_schema() AND table_name = 'user_entity'
                 AND column_name = 'total_points') THEN
        UPDATE user_entity SET xp = GREATEST(xp, total_points * 2);
    END IF;
END $$;

ALTER TABLE IF EXISTS user_entity DROP COLUMN IF EXISTS total_points;
ALTER TABLE IF EXISTS user_entity DROP COLUMN IF EXISTS level;
ALTER TABLE IF EXISTS user_entity DROP COLUMN IF EXISTS checkins;

-- Databases from before EventTypeConverter still list the allowed event names, and would refuse CHECK_IN_UNDONE
-- together with the undo itself.
ALTER TABLE IF EXISTS product_event DROP CONSTRAINT IF EXISTS product_event_type_check;
