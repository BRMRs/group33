# MedKin 1.0.3 release

This release keeps the approved warm orange UI from v1.0.2 and adds the linked
medication box photo to the Elder's due reminder card. The photo is fetched
through the existing authenticated content endpoint and hidden when the dose or
session changes. Existing local occurrences acquire the photo reference without
resetting their recorded actions.

Android version: `1.0.3`, versionCode `5`. Backend:
`https://group33-p0-acceptance.onrender.com`.

The release tag must reference the merged main commit. The existing release
workflow signs the APK, verifies version/signature/backend, and publishes the
APK plus its SHA-256 sidecar. The earlier 22-phase acceptance result belongs to
v1.0.2; this release needs its own photo-reminder verification.
