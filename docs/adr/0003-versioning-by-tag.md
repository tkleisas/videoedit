# 0003: SemVer from git tags and tag-driven releases

Date: 2026-12-12
Status: Accepted

## Context

Builds need reproducible versions, Android needs a monotonic `versionCode`,
and releases should be triggered by intent rather than every push. The author
already uses tag-derived versions in Michanisma and Scratch.

## Decision

`scripts/version.sh` derives the version from the nearest `vMAJOR.MINOR.PATCH`
tag. Commits after a tag add `+N.gHASH` build metadata. VersionCode is
`major*10,000,000 + minor*100,000 + patch*1,000 + commits` (commits capped at
999). `VERSION` is the fallback for archives.

Pushing an annotated `v*.*.*` tag runs the release workflow: tests, lint,
native tests, signed APK/AAB (debug fallback without secrets), and a GitHub
Release with generated notes.

## Consequences

- Every release maps to an immutable tag and commit.
- Version code is monotonic for normal SemVer increments.
- Pre-release tags are not part of the release workflow yet; cut stable tags
  for Play uploads.
- Signing secrets are required for production-signed artifacts.
