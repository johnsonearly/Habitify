-- Events were never live before this, so on most databases there is nothing to do here: Hibernate creates the tables.
-- One that ran an earlier version gets the new columns with a value for the rows it has.
ALTER TABLE IF EXISTS event_participation ADD COLUMN IF NOT EXISTS lane varchar(20) NOT NULL DEFAULT 'GROWTH';
ALTER TABLE IF EXISTS event_participation ADD COLUMN IF NOT EXISTS planned_sessions integer NOT NULL DEFAULT 0;
ALTER TABLE IF EXISTS event_participation ADD COLUMN IF NOT EXISTS planned_days integer NOT NULL DEFAULT 1;
ALTER TABLE IF EXISTS event_participation ADD COLUMN IF NOT EXISTS show_name boolean NOT NULL DEFAULT false;
