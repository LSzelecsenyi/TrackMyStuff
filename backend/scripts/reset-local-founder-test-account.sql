-- Local development only. Resets Founding Tester participation for one user id.
-- Run through reset-local-founder-test-account.ps1, which refuses every database
-- except the local Docker database "strict" on the strict-postgres container.
-- This is not an admin endpoint and it does not change capacity, lifecycle, or rules.
-- allow_absent=1 lets a FullReset continue when this user has no application.
-- FounderOnly passes allow_absent=0 and still requires exactly one application.
-- Matches founderResetAcceptsApplicationCount in FreshInstallLocalReset.kt.

\set ON_ERROR_STOP on

BEGIN;

SELECT set_config('strict.reset_target_user', :'target_user', true);
SELECT set_config('strict.reset_allow_absent', :'allow_absent', true);

SELECT id
FROM app_user
WHERE id = current_setting('strict.reset_target_user')::uuid
FOR UPDATE;

DO $$
DECLARE
    target uuid := current_setting('strict.reset_target_user')::uuid;
    allow_absent boolean := current_setting('strict.reset_allow_absent') = '1';
    applications integer;
    removed integer;
    released integer;
    program_capacity integer;
    program_lifecycle text;
BEGIN
    IF NOT EXISTS (SELECT 1 FROM app_user WHERE id = target) THEN
        RAISE EXCEPTION 'user % is not in this local database', target;
    END IF;

    SELECT count(*) INTO applications
    FROM founder_application
    WHERE user_id = target;

    IF applications > 1 THEN
        RAISE EXCEPTION 'expected at most one founder application for %, found %', target, applications;
    ELSIF applications = 0 AND NOT allow_absent THEN
        RAISE EXCEPTION 'expected exactly one founder application for %, found %', target, applications;
    ELSIF applications = 1 THEN
        SELECT capacity, lifecycle
        INTO program_capacity, program_lifecycle
        FROM founder_program_capacity
        WHERE id = 1
        FOR UPDATE;

        IF program_capacity IS NULL THEN
            RAISE EXCEPTION 'founder program capacity row is missing';
        END IF;

        DELETE FROM founder_review_decision
        WHERE founder_application_id IN (
            SELECT id FROM founder_application WHERE user_id = target
        );

        DELETE FROM founder_review_snapshot
        WHERE founder_application_id IN (
            SELECT id FROM founder_application WHERE user_id = target
        );

        DELETE FROM founder_workout_event
        WHERE founder_application_id IN (
            SELECT id FROM founder_application WHERE user_id = target
        );

        DELETE FROM entitlement_grant
        WHERE user_id = target
          AND source IN ('FOUNDER_PRO', 'FOUNDER_LIFETIME');

        DELETE FROM founder_application
        WHERE user_id = target;
        GET DIAGNOSTICS removed = ROW_COUNT;
        IF removed <> 1 THEN
            RAISE EXCEPTION 'founder application delete removed % rows', removed;
        END IF;

        UPDATE founder_program_capacity
        SET enrolled_count = enrolled_count - 1
        WHERE id = 1
          AND enrolled_count > 0
          AND capacity = program_capacity
          AND lifecycle = program_lifecycle;
        GET DIAGNOSTICS released = ROW_COUNT;
        IF released <> 1 THEN
            RAISE EXCEPTION 'capacity slot was not released';
        END IF;
    END IF;

    UPDATE account_deletion_marker
    SET founder_used = false
    WHERE founder_used
      AND subject_hash = encode(
          sha256(convert_to(
              'google:' || (
                  SELECT provider_subject
                  FROM external_identity
                  WHERE user_id = target
                    AND provider = 'GOOGLE'
              ),
              'UTF8'
          )),
          'hex'
      );
END $$;

COMMIT;
