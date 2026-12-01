CREATE FUNCTION p0_valid_timed_doses(p_times text[], p_dosages jsonb) RETURNS boolean
LANGUAGE sql IMMUTABLE AS $function$
    SELECT CASE
        WHEN p_dosages IS NULL THEN true
        WHEN jsonb_typeof(p_dosages) <> 'object' THEN false
        ELSE p_dosages ?& p_times AND (
            SELECT count(*) = cardinality(p_times)
                AND bool_and(jsonb_typeof(value) = 'string' AND (value #>> '{}') ~ '[^[:space:]]')
            FROM jsonb_each(p_dosages)
        )
    END
$function$;

ALTER TABLE reminder_plan ADD COLUMN dosage_by_time jsonb
    CHECK (p0_valid_timed_doses(local_times, dosage_by_time) IS TRUE);
ALTER TABLE reminder_plan_revision ADD COLUMN dosage_by_time jsonb
    CHECK (p0_valid_timed_doses(local_times, dosage_by_time) IS TRUE);

CREATE FUNCTION p0_plan_timed_doses_consistent() RETURNS trigger LANGUAGE plpgsql AS $function$
DECLARE
    retained jsonb;
    accepted jsonb;
BEGIN
    SELECT dosage_by_time INTO STRICT retained FROM reminder_plan_revision
        WHERE plan_id = NEW.id AND revision = NEW.revision;
    IF NEW.revision = 1 THEN
        SELECT receipt_payload #> '{plan,dosageByTime}' INTO STRICT accepted
            FROM plan_confirmation_operation WHERE plan_id = NEW.id AND receipt_revision = NEW.revision;
    ELSE
        SELECT receipt_payload #> '{plan,dosageByTime}' INTO STRICT accepted
            FROM plan_mutation_operation WHERE plan_id = NEW.id AND receipt_revision = NEW.revision;
    END IF;
    IF NEW.dosage_by_time IS DISTINCT FROM retained OR retained IS DISTINCT FROM accepted THEN
        RAISE EXCEPTION 'Timed doses must agree with the retained revision and accepted receipt';
    END IF;
    RETURN NULL;
END
$function$;

CREATE CONSTRAINT TRIGGER plan_timed_doses_consistent AFTER INSERT OR UPDATE ON reminder_plan
    DEFERRABLE INITIALLY DEFERRED FOR EACH ROW EXECUTE FUNCTION p0_plan_timed_doses_consistent();

CREATE OR REPLACE FUNCTION p0_registration_consistent() RETURNS trigger LANGUAGE plpgsql AS $function$
DECLARE retained reminder_plan_revision%ROWTYPE;
BEGIN
    IF TG_TABLE_NAME = 'registered_occurrence' THEN
        SELECT * INTO STRICT retained FROM reminder_plan_revision r WHERE r.plan_id=NEW.plan_id AND r.revision=NEW.plan_revision;
        IF (NEW.receipt_payload #>> '{event,medicationSnapshot,displayName}' = retained.display_name AND
            NEW.receipt_payload #>> '{event,medicationSnapshot,dosageText}' =
                coalesce(retained.dosage_by_time ->> NEW.local_time, retained.dosage_text) AND
            (NEW.receipt_payload #>> '{event,medicationSnapshot,instructions}') IS NOT DISTINCT FROM retained.instructions AND
            NEW.receipt_payload #>> '{event,executionTimeZoneId}' = retained.execution_time_zone_id) IS NOT TRUE THEN
            RAISE EXCEPTION 'Occurrence must retain its confirmed revision text and zone';
        END IF;
        PERFORM p0_registration_complete(NEW.elder_id, NEW.origin_operation_id);
    ELSE
        PERFORM p0_registration_complete(NEW.actor_id, NEW.operation_id);
    END IF;
    RETURN NULL;
END
$function$;
