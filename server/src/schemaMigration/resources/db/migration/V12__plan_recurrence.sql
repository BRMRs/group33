ALTER TABLE reminder_plan ADD COLUMN recurrence jsonb
    CHECK (recurrence IS NULL OR jsonb_typeof(recurrence) = 'object');

ALTER TABLE reminder_plan_revision ADD COLUMN recurrence jsonb
    CHECK (recurrence IS NULL OR jsonb_typeof(recurrence) = 'object');
