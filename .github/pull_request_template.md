## Linked work

<!-- Complete delivery: Closes #<issue>. Partial checkpoint: Refs #<issue>, and list unmet acceptance below. Do not auto-close Gate 1 while formal review/member evidence is pending. -->
Refs #

Owner role: <!-- E / C1 / C2 / C3 / S1 / S2 -->
Required reviewers: <!-- feature / Android infrastructure / Server / other -->

## Outcome and changes

Describe the user-visible or engineering outcome, the important implementation choices, and what is deliberately outside this PR.

## Impact

- Architecture/API/shared model:
- Database/Storage/migration:
- Permissions/configuration/deployment:
- Security/privacy/logging:
- Localization/accessibility:

## Contract and test coverage

- Contract test IDs:
- Automated commands and results:
- Manual device/server steps and results:
- Deferred cases and linked follow-up issues:

## How to verify

List exact build, test, emulator, or server steps.

## UI evidence

Attach before/after screenshots or recordings for UI changes and note English, Chinese, TalkBack/font-scale checks where applicable. Write `Not applicable` for non-UI changes.

## UI-only pull requests

<!-- Complete only when this PR is labelled ui-only or the branch contains -ui-. -->

- [ ] This PR does not change `server/`, `shared/`, migrations, Gradle/dependency files, the manifest, network transports or persistence.
- [ ] Screenshots cover English and Simplified Chinese, 360dp and 320dp, and 200% font.
- [ ] TalkBack labels and non-colour state cues are checked where applicable.
- [ ] Any required functional change is linked as a separate, already-landed PR.

## Risk and rollback

Describe failure risk, data compatibility, and rollback. Write `Not applicable` only when there is no persistent or deployed effect.

## Checklist

- [ ] Linked issue and acceptance criterion are complete
- [ ] The issue met Definition of Ready and this PR has one coherent outcome
- [ ] PR title follows `<type>(<scope>): <imperative summary>`
- [ ] Relevant tests pass
- [ ] English and Chinese resources are updated where needed
- [ ] No secret or real medical data is included
- [ ] Shared model or API changes were reviewed by both sides
- [ ] Screenshots or recordings are attached for UI changes
- [ ] Migrations/configuration/docs and rollback notes are updated where needed
- [ ] I performed a final self-review and verified the final revision

