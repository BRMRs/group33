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

Still required: complete production contact lifecycle coverage, screenshots and
small-screen/large-font bilingual checks, remaining palette audit, final manifest
regeneration, independent review and current-revision CI before merge.
