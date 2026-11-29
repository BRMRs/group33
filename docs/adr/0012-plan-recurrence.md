# ADR 0012 Plan recurrence

## Status

Proposed for C2, S1, S2 and Elder client review. The accepted daily-plan contract remains the default runtime configuration.

## Proposed behavior

Plans can schedule selected ISO weekdays or alternate consecutive days of taking medication and pausing. The first on-day of an alternating schedule is the inclusive start date. The calendar date is evaluated in the plan’s execution time zone before resolving its wall-clock reminder times. The inclusive end date still applies. A date range with no eligible medication day is rejected.

The additive `recurrence` object can carry `weekdays` with distinct integers from 1 to 7 (Monday to Sunday), or positive integers `onDays` and `offDays`. An absent or null object keeps the existing daily schedule. Canonical requests sort the selected weekdays after validation. The server omits the daily default from JSON so daily command fingerprints and existing responses remain compatible.

The same rule is retained with each plan revision, included in the original accepted receipt and checked when accepting a reported occurrence. Edits to or from a recurring plan require the `X-Plan-Recurrence: 1` request header. An edit from a capable client that omits recurrence explicitly restores the daily schedule. Generation already frozen to an older revision follows its retained rule. The current generation horizon and local date/time evidence stay in place. Android uses a periodic refresh of its cached reminder window across days without alarms.

## Rollout and verification

Apply the additive `V11__plan_recurrence.sql` migration using the release tool before starting a PostgreSQL server with this code. Existing rows keep the daily default through the nullable columns. Keep `PLAN_RECURRENCE_ENABLED` disabled until both Android roles and server are ready. Legacy strict clients cannot consume plan collections containing recurrence. Coordinate client upgrades before enabling this feature for any shared environment. Disabling the flag stops new recurrence writes while retained rules continue to be enforced. Confirm the migration number against concurrent schema changes during integration.

Run the recurrence HTTP test using fictional photos, the overlap and time-zone regressions, Android plan save and occurrence tests, and a PostgreSQL upgrade/restart test. Verify the cross-device reminder path both on a selected day and across a skipped day before release.
