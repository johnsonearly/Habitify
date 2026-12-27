-- Runs before Hibernate. Does nothing on an empty database.

-- 1. milestones.description used to be a large object (@Lob). Hibernate converts such a column by keeping
--    the object's id number instead of its text, so convert it properly here first.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = current_schema() AND table_name = 'milestones'
                 AND column_name = 'description' AND data_type = 'oid') THEN
        ALTER TABLE milestones ADD COLUMN description_text text;
        UPDATE milestones m
           SET description_text = convert_from(lo_get(m.description), 'UTF8')
          FROM pg_largeobject_metadata o
         WHERE o.oid = m.description;
        ALTER TABLE milestones DROP COLUMN description;
        ALTER TABLE milestones RENAME COLUMN description_text TO description;
    END IF;
END $$;

-- 2. If that conversion already happened, the text is still stored. Put it back.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns
               WHERE table_schema = current_schema() AND table_name = 'milestones'
                 AND column_name = 'description' AND data_type IN ('character varying', 'text')) THEN
        ALTER TABLE milestones ALTER COLUMN description TYPE text;
        UPDATE milestones m
           SET description = convert_from(lo_get(o.oid), 'UTF8')
          FROM pg_largeobject_metadata o
         WHERE m.description ~ '^[0-9]{1,10}$' AND o.oid::text = m.description;
    END IF;
END $$;

-- 3. Hibernate lists the allowed enum values in check constraints but never updates them, so values added
--    later would be refused. The application validates these fields itself.
ALTER TABLE IF EXISTS check_in DROP CONSTRAINT IF EXISTS check_in_status_check;
ALTER TABLE IF EXISTS check_in DROP CONSTRAINT IF EXISTS check_in_reason_check;
