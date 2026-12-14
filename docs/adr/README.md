# Architecture Decision Records

Short, immutable records of decisions that shape the codebase. When a decision
changes, add a new ADR that supersedes the old one; do not rewrite history.

| ID | Decision |
|---|---|
| [0001](0001-gpl-3-only.md) | GPL-3.0-only license and FFmpeg implications |
| [0002](0002-native-gl-compositor.md) | Native GL compositor as the single render path |
| [0003](0003-versioning-by-tag.md) | SemVer from git tags and tag-driven releases |
| [0004](0004-render-path-refinements.md) | TextureView, MediaCodec-only, Kotlin audio/muxing, capability gates |
| [0005](0005-webm-vp8-opus.md) | WebM export with VP8 video and Opus audio |
| [0006](0006-encoder-backpressure.md) | Frame-by-frame export bounded by encoder output |
| [0007](0007-bounded-drain-validation.md) | Overall drain deadlines, cancellation and output validation |

Template:

```markdown
# NNNN: Title

Date: YYYY-MM-DD
Status: Proposed | Accepted | Superseded by NNNN

## Context
## Decision
## Consequences
```
