-- The Demo account (see the demo package). A security records who added it, so that what the Demo user added can be
-- cleaned up before the Demo data is restored; null for securities that predate this or were added by a deleted user.
ALTER TABLE security ADD COLUMN created_by BIGINT REFERENCES app_user (id) ON DELETE SET NULL;

-- One row of settings for the Demo account: when its data is restored from the Demo Template user's, and when it last was.
CREATE TABLE demo_settings (
    id                  BIGINT       PRIMARY KEY,
    restore_days        VARCHAR(100) NOT NULL,           -- comma-separated day names, e.g. MONDAY,TUESDAY; empty = never
    restore_time        TIME         NOT NULL,           -- London time
    last_restored_at    TIMESTAMPTZ,
    template_updated_at TIMESTAMPTZ
);
INSERT INTO demo_settings (id, restore_days, restore_time)
VALUES (1, 'MONDAY,TUESDAY,WEDNESDAY,THURSDAY,FRIDAY,SATURDAY,SUNDAY', '03:00');
