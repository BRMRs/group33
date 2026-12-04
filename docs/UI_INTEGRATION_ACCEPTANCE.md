# UI integration acceptance — 2026-12-04

Refs #168, #19, #14, #175, #171, #159.

The project lead confirmed PR #171 as the UI technical specification in the
integration request on 2026-12-04. Its warm background, shared orange action
tokens, content-width actions, transparent sections and semantic status colours
supersede the former deep-blue brand direction. Product behaviour and Elder
accessibility dimensions remain governed by ADR-0008 and ELDER_UI_BASELINE.md.

Required delivery:

- Integrate and evaluate #171 and the selector accessibility fix #159.
- Wire accepted Due, Snoozed, Missed and Taken events into production Records;
  leave Scheduled candidates in Plans. Preserve report provenance and stable order.
- Adapt the C3 contact preview at 9d8495b to production data and result submission:
  identifiable grouped medication requests, explicit unselected outcome choice,
  confirmation, cancellation, return, repeated processing, and unknown outcomes.
- Audit Elder home, photo, reminder and permission states against #171, including
  actual reachability rather than inferring gaps from unused layout resources.
- Evaluate the newly discovered photo-inbox, plan-language and plan-palette
  branches before integrating their changes.
- Verify English/Chinese, 320/360dp, system 200% font, accessibility state cues,
  mapping tests, Android build/lint and relevant integration regression checks.
- Merge through reviewed PRs with passing current-revision checks. Record actual
  results; preview acceptance does not certify production integration.

Current evidence: work starts from main bf7ca43a in an isolated worktree. There
are no connected Android devices at initial inspection. All delivery and device
acceptance items above remain pending until executable evidence is recorded.

## Executed checks

- Records mapping unit tests and full Debug unit suite passed during integration.
- Debug lint, Debug APK and AndroidTest APK builds passed before the final Elder
  shared-style changes; those changes still require a fresh build and UI check.
- API35 emulator: Records navigation and RoundTwo regression classes passed all
  five existing cases after correcting duplicate header/context presentation.
- API35 emulator: new production-panel fixture test passed. It checks disabled
  confirmation with no selection, no submission on selection alone, explicit
  confirmation, and recording UNABLE_TO_CONFIRM through the result interface.
  This is an isolated repository fixture, not remote-server acceptance.
- ElderLiveDoseCardBinding confirms the legacy card is reachable from ElderHome;
  filename-only searches are insufficient to establish unused resources.

## Review corrections and production contact matrix

Independent Standards/Spec review found and corrected: automatic translation of
user medication names, incompatible Help/event identifiers, repeated outcome
submissions, misleading fallback report timestamps, white Records sections and
missing system-Back return to the contact list. Real Help occurrence IDs use
`OccurrenceKey.stableReminderId()`, not server event UUIDs; the device fixture now
uses the real identifier shape.

The production contact fixture passed on API35 with actual system font scale
2.0 at 320dp and 360dp. Both en and zh passed at 360dp; zh passed at 320dp, and
en passed before the added explicit language assertion. Tests verify the Activity
language, initially disabled confirmation, selection without submission, unknown
remaining NEEDS_CONTACT, Back without submission, and a subsequent Taken outcome
becoming RESOLVED. Scrollable title/content/actions replace the fixed native
dialog footer after screenshot inspection found large-font clipping.

Screenshots of the production panel with an isolated repository fixture:

![English, 360dp, system 200% font](evidence/ui-integration-20261204/contact-en-360-200.png)
![Chinese, 360dp, system 200% font](evidence/ui-integration-20261204/contact-zh-360-200.png)

The plan-palette branch was evaluated: its separate warm palette and blue base
conflict with approved #171. Instead, existing global #171 tokens are reused;
plan sections/cards and Elder cards use the warm surface token. White foreground
text and image canvases remain distinct. Photo-inbox centering was integrated;
the plan-language contribution retains dose-label localization, but medication
names remain exactly as entered in both languages.

## Final regression rounds

- Elder photo/settings/permission suites passed 13 API35 device tests, including
  English/Chinese 320dp, 200% font photo layouts and permission-panel behavior.
- Full `gate1Check test` passed on 029e81dc, including Shared, Server and Android
  Debug/Release/ReleaseAcceptance unit suites. Lint and both APK builds passed.
- Subsequent independent review found navigation races in contact submissions.
  Binding generations now reject late UI callbacks, and session-scoped in-flight
  guards/retry request identities survive leaving and returning to Records.
- The updated RoundTwo device class passed all 8 tests. New deferred-response
  and accepted-write/failed-response cases prove no duplicate write on rebinding,
  no late dialog reopening, and identical retry payload/entry ID after navigation.
  A two-request/three-medication case verifies grouping and successive Taken /
  Not taken handling without losing the other request.

Still required: final changed-tree checks after the navigation fixes, independent
reviewer confirmation, non-author approval and current-revision CI before merge.
Local fixtures do not certify remote-server acceptance or human TalkBack use.

Final-head CI exposed a stale Records assertion in `caregiver-sees-taken`: the
first 19 real phases passed, then the test still expected the old row time and
accessibility wording. The assertion now checks the new server-accepted source
label while retaining medication/status and exact accepted-time verification.
ReleaseAcceptance application/test APKs and Server bootJar rebuilt successfully;
the corrected full chain still needs its own passing CI result.

## Elder branch explicitly added by the lead

Source: [feature/168-ui-elder, 6624553d](https://github.com/BRMRs/group33/commit/6624553d5a8a3720bf718ff38cc769457b174c57),
authored by Katherine-Tang. Integrated as local b23f4c6f with original authorship.
Home warm background/theme and text colours, Due status presentation, local
Taken/Snooze/error feedback, and permission warning presentation are retained.
Photo background, semantic tokens and warm card aliases already existed here;
shared Group33 styles and content-width actions are preserved when resolving
overlap. Regenerated the complete artifact manifest after conflict resolution.

On b23f4c6f, full `gate1Check test` plus Debug AndroidTest assembly passed. API35
device regression passed 14 cases: Elder photo/settings/care sheet/permission
banner/permission panel plus Caregiver Records navigation. Two independent
read-only comparisons found no contribution loss or new correctness/spec blocker.
These local results do not substitute final-head remote CI or teammate approval.

## Remote acceptance diagnostics

On published b2d480e9 (tree 47c7d919), all four local two-emulator CI combinations
passed. Remote API27 English stopped at caregiver-browser after eight passing
phases; Chinese stopped at caregiver-restart after six. The retained logs lacked
the specific browser wait and repository error category. Added named browser
waits, non-identifying state flags and bounded repository error codes to the
instrumentation diagnostics. Assertions, timeouts and production behavior are
unchanged. Remote acceptance remains unproven until the diagnostic revision runs.
