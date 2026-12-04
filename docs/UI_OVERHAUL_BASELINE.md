# UI overhaul baseline

Status: coordination baseline for the current UI overhaul. It supplements the
accepted product and UI rules in [UI_DESIGN_DECISION.md](UI_DESIGN_DECISION.md)
and [ELDER_UI_BASELINE.md](ELDER_UI_BASELINE.md); it does not replace them.

## Reference implementation

The structured plan/dose branch is the reference for the new visual language:

- Branch: `feature/51-structured-plan-dose`
- Reference head: `36194fa9`
- It contains the structured plan editor, timed-dose rows, 24-hour time wheels,
  caregiver plan management, photo/navigation refinements and their shared
  styles. It also contains functional plan recurrence/timed-dose work and
  V12/V13 migrations; it is **not** a UI-only branch.

The reference head is a starting point for layout and state presentation, not a
frozen pixel specification. Each UI PR must attach before/after screenshots and
the applicable small-screen, large-font and language evidence.

## Merge order

1. Merge the release/cloud/MedKin baseline (`#167`) to `main`.
2. Rebase and merge `feature/51-structured-plan-dose` on that `main`.
3. Tag the merged commit as the UI baseline, for example
   `v1.1.0-ui-baseline`, after the lead approves the acceptance evidence.
4. Announce that every member must rebase onto `main` from that tag before UI
   work. Do not continue long-lived UI branches from an older base.

Both branches are currently based on `main` and merge individually without
conflicts. Merging `#167` then `#51` has two known conflicts:

| File | Resolution |
| --- | --- |
| `android-app/src/main/kotlin/com/group33/medicationreminder/integration/ChainHttp.kt` | Keep both sides: the release retry/timeout behavior and the structured-flow transport changes. Review the resulting call sites. |
| `docs/contracts/GATE1_ARTIFACTS.sha256` | Regenerate from the merged tree; do not hand-pick hashes. |

`#51` adds V12/V13 migrations. The Supabase test database and the Render
service must be migrated and redeployed before the structured plan UI can be
accepted against the deployed server. Local or synthetic-clock evidence alone is
not sufficient for that deployment check.

## Functional freeze

`#51` is the last planned functional change before the UI overhaul. After it
lands:

- UI PRs must not change `server/`, `shared/`, database migrations, business
  contracts, network transports or persistence behavior.
- A UI PR that genuinely needs a new field or behavior must first land a
  separate functional PR with its own review and acceptance.
- The release workflow, signing configuration and backend origin stay stable
  during the overhaul. Do not tag a new release until the UI acceptance is
  complete.

## UI-only definition

A UI-only PR is allowed to change:

- `android-app/src/main/res/**`
- UI/presentation Kotlin under the caregiver and Elder feature packages
- localized strings and presentation tests
- UI documentation and the artifact checksum

A UI-only PR must not change:

- `server/**`, `shared/**`, `deploy/**`, `scripts/cloud/**`
- `**/db/migration/**` or schema history
- `android-app/build.gradle.kts`, root Gradle files or dependency catalogs
- `ChainHttp.kt`, `ChainRepository.kt`, `core/data/**`, `core/reminder/**`
- the manifest, unless a separately reviewed navigation/component change
  explicitly requires it

The guard is a review aid, not a substitute for review. The pull-request
template records the same boundary.

## Branch and review rules

- Branch from current `main` after the baseline tag:
  `feature/<issue>-ui-<screen>` (this keeps the existing repository policy
  branch format).
- Add the `ui-only` label to UI PRs. The path guard also recognises `-ui-` in
  the branch name.
- One screen or shared component per PR. Keep PRs short-lived and rebase on
  `main` daily.
- The design/token owner reviews changes to colours, typography, spacing,
  dimensions, shapes and shared components. Feature owners reuse those
  components rather than cloning styles.
- Required evidence: English and Simplified Chinese, 360dp and 320dp, system
  200% font, TalkBack labels, grayscale/non-colour state cues, and API27/API35
  where the component is device-sensitive.
- Do not merge a UI PR that changes protected paths just because the guard is
  inconvenient; split the functional change out.

## Design baseline

The project lead confirmed [PR #171](ui/MEDKIN_COLOR_PROPOSAL.md) as the UI
technical specification on 2026-12-04. Its warm-orange brand and flat-section
component rules supersede the former deep-blue brand row below. Product
semantics, role-specific target sizes and accessibility gates remain applicable.

The following are the minimum shared decisions. Exact values belong in
`res/values/colors.xml`, `dimens.xml`, `styles.xml` and `themes.xml`; feature
layouts must not hardcode them.

| Area | Baseline |
| --- | --- |
| Brand | One calm, high-contrast product; white/cool-neutral surfaces, deep-blue primary, restrained elevation and moderate rounding. |
| Roles | Elder uses larger type and targets; Caregiver uses denser layouts. Roles differ in density/scale, not brand. |
| State colour | Scheduled gray, Due blue, Snoozed purple, Taken green, Missed dark gray, warning amber, error red. Always add a text or shape cue. |
| Typography | Elder body >=18sp, supporting >=16sp, status >=24sp; Caregiver body >=16sp, supporting >=14sp. |
| Targets | Elder >=56x56dp, primary action >=64dp high; Caregiver >=48x48dp. |
| Contrast | Normal text >=4.5:1, large text >=3:1. |
| Components | Buttons, cards, text fields, plan card, dose rows, time wheel, bottom navigation, dialogs and state banners are shared components. |
| Motion | No decorative motion requirement. Preserve the existing reminder/alarm behavior. |

## Screen and state inventory

Before starting a screen, record its reference screenshot, current screenshot
and state matrix.

- Elder: home/next reminder, due reminder, photo entry/confirmation, settings,
  offline/pending and error states.
- Caregiver: home/elder selection, plan browser, plan editor, dose rows/time
  wheel, photo review, records/history, settings, connection/pending states.
- Shared: login/role choice, language selection, pairing, loading/empty/error
  and stale-data states.
- Both languages: English and Simplified Chinese. Text must not be concatenated
  from translated fragments; unknown error codes keep a safe fallback.

## Acceptance checklist for the baseline merge

- [ ] `#167` merged with normal non-author review.
- [ ] `#51` PR rebased on that `main`, conflicts resolved as above.
- [ ] V12/V13 applied to the Supabase test database; Render redeployed.
- [ ] `shasum -a 256 -c docs/contracts/GATE1_ARTIFACTS.sha256` passes.
- [ ] `./gradlew gate1Check test` passes.
- [ ] Full 22-phase P0 acceptance passes on API27/API35, en-US/zh-CN.
- [ ] API27/API35 UI evidence covers 360dp/320dp, 200% font, TalkBack,
      grayscale and both languages.
- [ ] Baseline tag created and announced; old UI branches rebased or closed.

## Release and rollback

The latest published GitHub Release is the stable demonstration APK. `v1.0.1`
was kept stable during the overhaul; the accepted main integration is now the
runtime baseline for the [v1.0.2 packaging release](RELEASE_1_0_2.md).
A new release is cut only after the UI acceptance is complete. If the
baseline merge has to be rolled back, revert the application commit and keep the
database migration state in mind: V12/V13 are additive, but older clients must
not be pointed at a half-migrated schema. Record the rollback decision in the
issue rather than rewriting a tag.

## Guard implementation

The UI path guard is [check_ui_only_paths.py](../scripts/check_ui_only_paths.py)
and the workflow is [ui-path-guard.yml](../.github/workflows/ui-path-guard.yml).
It runs for `feature/<issue>-ui-<screen>` branches and PRs labelled `ui-only`.
It fails when a UI-labelled PR touches a protected backend, shared, migration,
Gradle, network or persistence path. The checked paths are listed in the script;
update them only through a reviewed process change.
