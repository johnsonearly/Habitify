-- Emails: what people want, proof of consent, the queue with what became of each message, newsletters, and a log of
-- what admins did. Only new tables; nothing that exists is changed. Hibernate adds the reference to the account, because
-- on a new database that table isn't there yet.

CREATE TABLE IF NOT EXISTS email_preference (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL UNIQUE,
    token varchar(64) NOT NULL UNIQUE,
    marketing boolean NOT NULL DEFAULT false,
    event_updates boolean NOT NULL DEFAULT true,
    weekly_summary boolean NOT NULL DEFAULT false,
    reminders boolean NOT NULL DEFAULT false,
    reminder_time time(6) NOT NULL,
    timezone varchar(255),
    reminder_frequency varchar(20) NOT NULL,
    created_at timestamp(6) with time zone NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_email_preference_reminders ON email_preference (user_id) WHERE reminders;

CREATE TABLE IF NOT EXISTS email_reminder_habit (
    preference_id uuid NOT NULL REFERENCES email_preference (id),
    habit_id uuid NOT NULL,
    PRIMARY KEY (preference_id, habit_id)
);

-- No reference to the account: the proof has to stay, also without it.
CREATE TABLE IF NOT EXISTS marketing_consent (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL,
    email varchar(255) NOT NULL,
    given boolean NOT NULL,
    source varchar(20) NOT NULL,
    wording varchar(400),
    created_at timestamp(6) with time zone NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_marketing_consent_user ON marketing_consent (user_id, created_at);

CREATE TABLE IF NOT EXISTS email_suppression (
    email varchar(255) PRIMARY KEY,
    reason varchar(20) NOT NULL,
    created_at timestamp(6) with time zone NOT NULL
);

CREATE TABLE IF NOT EXISTS email_message (
    id uuid PRIMARY KEY,
    user_id uuid NOT NULL,
    campaign_id uuid,
    kind varchar(30) NOT NULL,
    dedupe_key varchar(160) NOT NULL,
    to_address varchar(255) NOT NULL,
    subject varchar(200) NOT NULL,
    html text,
    plain_text text,
    state varchar(20) NOT NULL,
    attempts integer NOT NULL DEFAULT 0,
    next_attempt_at timestamp(6) with time zone NOT NULL,
    expires_at timestamp(6) with time zone NOT NULL,
    claimed_at timestamp(6) with time zone,
    first_tried_at timestamp(6) with time zone,
    problem varchar(300),
    provider_id varchar(100),
    created_at timestamp(6) with time zone NOT NULL,
    accepted_at timestamp(6) with time zone,
    delivered_at timestamp(6) with time zone,
    bounced_at timestamp(6) with time zone,
    complained_at timestamp(6) with time zone,
    clicked_at timestamp(6) with time zone,
    unsubscribed_at timestamp(6) with time zone,
    CONSTRAINT uk_email_message_key UNIQUE (dedupe_key)
);
CREATE INDEX IF NOT EXISTS ix_email_message_due ON email_message (state, next_attempt_at);
CREATE INDEX IF NOT EXISTS ix_email_message_campaign ON email_message (campaign_id);

CREATE TABLE IF NOT EXISTS email_campaign (
    id uuid PRIMARY KEY,
    version bigint NOT NULL,
    name varchar(120) NOT NULL,
    subject varchar(200) NOT NULL,
    preview_text varchar(200) NOT NULL,
    content text NOT NULL,
    audience varchar(20) NOT NULL,
    lane varchar(20),
    joined_from date,
    joined_until date,
    away_days integer,
    state varchar(20) NOT NULL,
    scheduled_at timestamp(6) with time zone,
    started_at timestamp(6) with time zone,
    finished_at timestamp(6) with time zone,
    recipients integer NOT NULL DEFAULT 0,
    created_by varchar(255) NOT NULL,
    created_at timestamp(6) with time zone NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL
);

CREATE TABLE IF NOT EXISTS email_template (
    id uuid PRIMARY KEY,
    name varchar(120) NOT NULL,
    subject varchar(200) NOT NULL,
    preview_text varchar(200) NOT NULL,
    content text NOT NULL,
    updated_at timestamp(6) with time zone NOT NULL
);

CREATE TABLE IF NOT EXISTS email_switch (
    kind varchar(30) PRIMARY KEY,
    enabled boolean NOT NULL
);

CREATE TABLE IF NOT EXISTS admin_action (
    id uuid PRIMARY KEY,
    admin varchar(255) NOT NULL,
    action varchar(40) NOT NULL,
    subject_id uuid,
    detail varchar(300),
    created_at timestamp(6) with time zone NOT NULL
);
CREATE INDEX IF NOT EXISTS ix_admin_action_created ON admin_action (created_at);
