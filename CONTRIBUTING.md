# Contributing

## Setup

Requirements: JDK 17, Android SDK 36, NDK 27.2.12479018, CMake 3.22.1, CMake
and a C++20 compiler for native host tests.

```bash
cp local.properties.example local.properties   # if present, otherwise create it
./gradlew :domain:test :app:testDebugUnitTest :app:assembleDebug
./scripts/test-native.sh
```

`local.properties` is machine-specific and untracked.

## Workflow

- Branch from `main`; keep changes focused.
- **Tests first** for domain logic, pure state math and bug fixes. A PR that
  changes edit semantics without a test is incomplete.
- Run the full local gate before pushing:
  ```bash
  ./scripts/test-native.sh
  ./gradlew :domain:test :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
  ```
- Commit messages use conventional prefixes: `feat:`, `fix:`, `test:`,
  `refactor:`, `docs:`, `build:`, `ci:`.
- Do not mix drive-by formatting with functional changes.

## Code standards

### Size and responsibility

| Limit | Value | Notes |
|---|---|---|
| Class | 400 lines | Review blocks larger classes; split by responsibility |
| File | 500 lines | Prefer one public type per file |
| Function | 60 lines | Extract pure helpers |
| Cyclomatic complexity | < 15 | Use early returns and small functions |
| Parameters | 5 | Use a parameter object beyond that |

A class must have one reason to change. "Manager", "Helper", "Util" and
"Engine" classes that accumulate unrelated work are rejected. The native
`Engine` is lifecycle/transport only; decoding lives in `VideoSource`,
compositing in `GlCompositor`, and audio/export orchestration in Kotlin
collaborators.

### Kotlin

- Immutable data by default; `val`, `copy`, immutable collections.
- Compose state lives in small holders. Do not put edit logic in composables.
- Pure math goes in `:domain` or a testable file without Compose imports.
- Explicit imports, trailing commas, 4-space indent, max line 100.
- Avoid global mutable state. Application-scoped controllers such as
  `ExportController` are explicit, documented exceptions; pass other
  dependencies explicitly.
- Model errors as values (`Result`, sealed state) at boundaries; do not throw
  across JNI.
- Never hold a lock while calling native code, decoding or doing I/O.

### C++

- C++20, RAII, no exceptions across JNI, no owning raw pointers.
- One owner per FD/surface/texture/decoder; document release paths.
- `Engine`/JNI methods publish commands; they do not block the render thread.
- Host-testable logic belongs in `engine/src/main/cpp/core/` with no Android
  includes.
- Format with `clang-format` (`.clang-format`); static analysis follows
  `.clang-tidy`.
- Link with 16 KB page alignment for Android 15+.

### JNI

- Validate handles and arguments; return errors, never segfault.
- Keep symbols stable and name them after the Kotlin class exactly.
- No `JNIEnv*` caching across threads. Attach/detach correctly.
- Native owns its duplicated FDs and `ANativeWindow` references.
- One JNI call should be cheap; heavy work is queued to the engine threads.

### Compose/UI

- The jog owns gestures/drawing; `JogMath` owns semantics.
- Layouts must work in portrait and landscape on phones and tablets; use
  constraints, not hard-coded screen sizes.
- Every interactive element has a content description or a clear text label.
- Preview is a `TextureView` inside Compose; do not wrap it in scrolling or
  clipping containers that break surface composition.
- No full-resolution bitmaps on the main thread.

## Pull request checklist

- [ ] Failing test written first (or explanation why the change is untestable)
- [ ] Unit/native tests pass locally
- [ ] New pure logic has deterministic tests, including boundaries
- [ ] No class > 400 lines, function > 60 lines, or mixed responsibilities
- [ ] Project/model changes are schema-versioned and round-trip tested
- [ ] JNI/FD/surface ownership documented and released
- [ ] No secrets, keystores, signing passwords or personal paths committed
- [ ] Docs updated (`ARCHITECTURE.md`, `TESTING.md`, ADR if a decision changed)
- [ ] Screenshots for visible UI changes (phone + tablet if applicable)

## Releases

`main` is always buildable. Releases are cut by annotated SemVer tags:

```bash
git tag -a v1.1.0 -m "VideoEdit 1.1.0"
git push origin v1.1.0
```

The tag triggers `.github/workflows/release.yml`, which runs the gates and
publishes the APK/AAB. Signing secrets are documented in
[ARCHITECTURE.md](ARCHITECTURE.md#versioning-and-release).
