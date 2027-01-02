-- The first version of events kept an end date per person, and required it. The end comes from the settings now, so a
-- database that still has the column would refuse everyone who joins. What is in it stays. Most databases never had it.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = current_schema() AND table_name = 'event_participation' AND column_name = 'ends_on') THEN
        ALTER TABLE event_participation ALTER COLUMN ends_on DROP NOT NULL;
    END IF;
END $$;
