-- A database created after V2 listed the allowed event names again, and would refuse the new ones together with
-- whatever they were about. The type is plain text in the code now, so Hibernate won't add the list back.
-- Hibernate creates event_participation and event_participation_habit.
ALTER TABLE IF EXISTS product_event DROP CONSTRAINT IF EXISTS product_event_type_check;
