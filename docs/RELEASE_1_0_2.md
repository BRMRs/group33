# MedKin 1.0.2 release

The project lead requested this downloadable APK on 2026-12-04 to include both
the bug fixes already merged into main and the accepted UI integration.

## Content and identity

- Runtime baseline: main `337d348df07c5ad4956cd15460a1230d7490d110`.
- Android version: `1.0.2`, versionCode `4`, application ID
  `com.group33.medicationreminder`.
- Includes reminder-registration idempotency from [PR #174](https://github.com/BRMRs/group33/pull/174),
  Records/access/follow-up fixes from [PR #175](https://github.com/BRMRs/group33/pull/175),
  and the caregiver/Elder UI integration from [PR #179](https://github.com/BRMRs/group33/pull/179).
- Uses the existing formal release key and HTTPS backend origin configured by
  `.github/workflows/release-apk.yml`.

This packaging change updates version metadata and documentation only. It does
not change runtime sources, resources, networking, signing configuration, database
schemas or workflows, and it does not deploy the backend.

## Acceptance and publication

The runtime baseline passed all 16 PR checks. Its API27/API35 English/Chinese
real-clock remote combinations each passed all 22 phases; see the evidence links
in PR #179. This is baseline evidence, not a claim that the version-only revision
repeated those remote rehearsals.

Before tagging the release, validate the version-only diff and run `gate1Check
test` on the release candidate. The tag must reference its merged main commit.
The existing release workflow builds the signed APK, verifies its signature,
version and HTTPS origin, and publishes the APK with a SHA-256 sidecar. Verify
the downloaded assets and compare the signing certificate with v1.0.1.

Expected tag: `v1.0.2`. Keep the previous release and its immutable tag available;
never replace the v1.0.1 APK with different content. An existing formal release
can use an in-place update only after the signing certificate match is verified.
Debug/acceptance builds use a different signing identity.
