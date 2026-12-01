## Agent skills

### Onboarding and first task

When a member joins, asks what to work on, or requests a first role-scoped task, follow `docs/AGENT_START_HERE.md`. It defines the read-only startup check, baseline/readiness gates and the required task brief; then read only the member's role card in `docs/contracts/ROLE_REVIEW_HANDOFF.md`. Obtain the role from the member, not from a guessed account mapping. Keep actual review/signatures with people.

### Engineering workflow

Follow `docs/ENGINEERING_PLAYBOOK.md` for issue readiness, branches, commits, pull requests, review, testing, and recorded decisions. Read `docs/TEAM_ROSTER.md` before assigning role-owned work. Do not treat chat or meeting decisions as authoritative until they are recorded in the repository or relevant GitHub issue.

### UI overhaul

For the current UI overhaul, read `docs/UI_OVERHAUL_BASELINE.md` before UI work. Branch from `main` using `feature/<issue>-ui-<screen>`, label UI-only PRs `ui-only`, and keep `server/`, `shared/`, migrations, Gradle and network/persistence changes out of UI PRs.

### Issue tracker

Issues and specs are tracked in GitHub Issues for `BRMRs/group33`; use the `gh` CLI. See `docs/agents/issue-tracker.md`.

### Triage labels

Use the default canonical triage labels: `needs-triage`, `needs-info`, `ready-for-agent`, `ready-for-human`, and `wontfix`. See `docs/agents/triage-labels.md`.

### Domain docs

This is a single-context repository. See `docs/agents/domain.md`.
