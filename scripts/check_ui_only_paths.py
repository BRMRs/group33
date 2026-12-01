#!/usr/bin/env python3
"""Reject backend, schema and business changes from UI-only pull requests.

The guard is intentionally conservative. A UI PR that needs a protected file
must land that change in a separate functional PR first.
"""

from __future__ import annotations

import argparse
import subprocess
import sys
from pathlib import Path


DENY_PREFIXES = (
    "server/",
    "shared/",
    "deploy/",
    "scripts/cloud/",
    "gradle/",
)

DENY_FILES = {
    "build.gradle.kts",
    "settings.gradle.kts",
    "gradle.properties",
    "android-app/build.gradle.kts",
    "android-app/src/main/AndroidManifest.xml",
}

DENY_EXACT = {
    "android-app/src/main/kotlin/com/group33/medicationreminder/integration/ChainHttp.kt",
    "android-app/src/main/kotlin/com/group33/medicationreminder/integration/ChainRepository.kt",
    "android-app/src/main/kotlin/com/group33/medicationreminder/integration/ChainApplication.kt",
}

DENY_CONTAINS = (
    "/db/migration/",
    "/core/data/",
    "/core/reminder/",
    "/auth/",
    "/pairing/",
)

# Schemas and deployment documents are allowed in UI PRs only when they are
# documentation updates; the checksum is expected to change with resources.
ALLOW_EXCEPTIONS = {
    "docs/contracts/GATE1_ARTIFACTS.sha256",
}


def changed_files(base: str, head: str) -> list[str]:
    result = subprocess.run(
        ["git", "diff", "--name-only", "--diff-filter=ACMRTUXB", f"{base}...{head}"],
        check=True,
        capture_output=True,
        text=True,
    )
    return [line.strip() for line in result.stdout.splitlines() if line.strip()]


def violation(path: str) -> str | None:
    if path in ALLOW_EXCEPTIONS:
        return None
    if path in DENY_FILES or path in DENY_EXACT:
        return "protected functional file"
    if path.startswith(DENY_PREFIXES):
        return "backend/shared/deployment path"
    if any(part in path for part in DENY_CONTAINS):
        return "business/data/persistence path"
    if path.startswith(".github/workflows/"):
        return "CI/workflow change"
    return None


def main() -> int:
    parser = argparse.ArgumentParser()
    parser.add_argument("--base", required=True)
    parser.add_argument("--head", required=True)
    args = parser.parse_args()

    bad = []
    for path in changed_files(args.base, args.head):
        reason = violation(path)
        if reason:
            bad.append((path, reason))

    if not bad:
        print("UI-only path guard passed.")
        return 0

    print("UI-only path guard failed:", file=sys.stderr)
    for path, reason in bad:
        print(f"- {path}: {reason}", file=sys.stderr)
    print(
        "Move the functional change into a separate PR, then rebase this UI PR.",
        file=sys.stderr,
    )
    return 1


if __name__ == "__main__":
    raise SystemExit(main())
