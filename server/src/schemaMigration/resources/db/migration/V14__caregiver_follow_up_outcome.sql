CREATE TABLE caregiver_follow_up_outcome (
    entry_id uuid PRIMARY KEY,
    action_id uuid NOT NULL REFERENCES caregiver_follow_up(action_id),
    elder_id text NOT NULL,
    caregiver_id text NOT NULL,
    revision integer NOT NULL CHECK (revision > 0),
    request_payload jsonb NOT NULL,
    entry_payload jsonb NOT NULL,
    received_at bigint NOT NULL CHECK (received_at >= 0),
    UNIQUE (action_id, revision),
    CHECK ((request_payload->>'entryId' = entry_id::text
        AND request_payload->>'followUpActionId' = action_id::text
        AND (request_payload->>'expectedRevision')::integer = revision - 1
        AND entry_payload->>'entryId' = entry_id::text
        AND entry_payload->>'followUpActionId' = action_id::text
        AND entry_payload->>'elderId' = elder_id
        AND entry_payload->>'caregiverId' = caregiver_id
        AND entry_payload->>'outcome' IN ('TAKEN', 'NOT_TAKEN', 'UNABLE_TO_CONFIRM')
        AND (entry_payload->>'revision')::integer = revision
        AND (entry_payload->>'receivedAtEpochMillis')::numeric = received_at) IS TRUE)
);

CREATE INDEX caregiver_follow_up_outcome_action_revision
    ON caregiver_follow_up_outcome (action_id, revision DESC);

CREATE TRIGGER caregiver_follow_up_outcome_immutable
    BEFORE UPDATE OR DELETE ON caregiver_follow_up_outcome
    FOR EACH ROW EXECUTE FUNCTION p0_help_immutable();
