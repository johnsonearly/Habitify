-- Newsletters are gone; emails about someone's own account, habits and events stay. Nothing is deleted: email_campaign,
-- email_template and email_preference.marketing are only no longer used.

-- Proof of consent now covers every kind of email people can choose, not only newsletters.
ALTER TABLE marketing_consent RENAME TO email_consent;
ALTER INDEX IF EXISTS ix_marketing_consent_user RENAME TO ix_email_consent_user;
ALTER TABLE email_consent ADD COLUMN IF NOT EXISTS type varchar(20) NOT NULL DEFAULT 'NEWS';
ALTER TABLE email_consent ADD COLUMN IF NOT EXISTS withdrawn_at timestamp(6) with time zone;

-- Off until someone asks for them. Having agreed to newsletters isn't agreeing to these.
ALTER TABLE email_preference ADD COLUMN IF NOT EXISTS achievements boolean NOT NULL DEFAULT false;
ALTER TABLE email_preference ADD COLUMN IF NOT EXISTS squad boolean NOT NULL DEFAULT false;
CREATE INDEX IF NOT EXISTS ix_email_preference_daily ON email_preference (user_id) WHERE achievements OR weekly_summary;

-- A newsletter that was still waiting doesn't go out any more.
UPDATE email_message SET state = 'CANCELLED', problem = 'Newsletters were removed', html = NULL, plain_text = NULL
WHERE kind = 'NEWSLETTER' AND state IN ('QUEUED', 'SENDING');
ALTER TABLE email_message ADD COLUMN IF NOT EXISTS delayed_at timestamp(6) with time zone;
CREATE INDEX IF NOT EXISTS ix_email_message_created ON email_message (created_at);
CREATE INDEX IF NOT EXISTS ix_email_message_user ON email_message (user_id, kind, created_at);

-- Every report the provider sent, by its own id, so that a repeated one is recognised.
CREATE TABLE IF NOT EXISTS email_webhook_event (
    id varchar(100) PRIMARY KEY,
    type varchar(60) NOT NULL,
    message_id uuid,
    outcome varchar(20) NOT NULL,
    problem varchar(300),
    received_at timestamp(6) with time zone NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_email_webhook_event_received ON email_webhook_event (received_at);

-- Links that confirm an address or set a new password. Only a fingerprint of each is kept. Hibernate adds the reference to
-- the account, because on a new database that table isn't there yet.
CREATE TABLE IF NOT EXISTS account_link (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL,
    purpose varchar(20) NOT NULL,
    token_hash varchar(64) NOT NULL UNIQUE,
    address varchar(255) NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    used_at timestamp(6) with time zone
);
CREATE INDEX IF NOT EXISTS ix_account_link_user ON account_link (user_id, purpose);

ALTER TABLE IF EXISTS user_entity ADD COLUMN IF NOT EXISTS email_verified_at timestamp(6) with time zone;
ALTER TABLE IF EXISTS user_entity ADD COLUMN IF NOT EXISTS password_changed_at timestamp(6) with time zone;
-- Accounts that were made with Google have an address Google checked.
DO $$
BEGIN
    IF EXISTS (SELECT 1 FROM information_schema.columns WHERE table_schema = current_schema() AND table_name = 'user_entity' AND column_name = 'google_id') THEN
        UPDATE user_entity SET email_verified_at = now() WHERE google_id IS NOT NULL AND password IS NULL AND email_verified_at IS NULL;
    END IF;
END $$;
