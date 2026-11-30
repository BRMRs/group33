# ADR 0013 Doses by reminder time

## Status

Proposed for C2, Elder client, S1 and S2 review.

## Plan and occurrence behavior

A plan may carry a `dosageByTime` object keyed by nominal local reminder time. Each time in `localTimes` requires one nonblank dose label containing the entered amount and unit. The editor accepts positive whole or decimal amounts. Plans with one common dose keep the existing `medication.dosageText` path and omit the map.

The server persists the map on the plan, its immutable revision and its original receipt. Commands sort timed doses by time for idempotent retries. Updating a plan with timed doses requires `X-Plan-Timed-Doses: 1`. Returning to a common dose also requires the new common dose in the update.

The Elder client uses the nominal reminder time to choose the dose when building its local occurrence snapshot. The server independently uses the retained revision and nominal time for the medication snapshot in the registration receipt. A clock offset or daylight-saving conversion affects the reminder instant. The selected dose still follows the nominal time. Previously generated occurrences retain their dose snapshot.

## Rollout and verification

Apply `V13__plan_timed_doses.sql` after `V12__plan_recurrence.sql` before starting the matching PostgreSQL runtime. Enable `PLAN_TIMED_DOSES_ENABLED` after both clients can read the new field. The default is disabled because older clients strictly decode plan responses. Existing plans and receipts without the field keep their original behavior.

Verify plan creation and retry, missing dose rejection, readback on both roles, old-client update rejection, and occurrence registration against old and new revisions. Run the PostgreSQL restart test and Android time and dose selection tests before a shared rollout.
