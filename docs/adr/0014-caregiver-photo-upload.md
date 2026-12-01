# ADR 0014 Caregiver photo capture for new reminder plans

## Status

Proposed for C1, C2, Elder client, S1 and S2 review.

## Decision

A paired Caregiver can take or choose a medication photo on behalf of the selected Elder and continue to the same plan editor used for Elder-uploaded photos. Photographing and uploading the box creates only a private photo resource. Medication and reminder plan creation still require an explicit save.

Reuse the authenticated multipart photo route, positive image validation, private object storage and existing receipt shape. Authorize the current relationship when reserving or replaying a Caregiver upload and again before making the photo available. Bind retries to the authenticated Caregiver installation, selected Elder, relationship and original bytes. Keep Elder uploads on their original path and preserve the caller's identity in the existing upload operation record.

Review the authorization extension jointly before shared rollout. Verify that unpaired, revoked and unrelated callers cannot upload or replay a receipt, and that the authorized photo can be used to save a plan readable by the Elder.
