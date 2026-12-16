# TraceFlow — guide for Claude Code

TraceFlow is a free, open-source Android illustration app for the S Pen (reference device:
Galaxy S26 Ultra). It goes from a one-tap trace over a photo to full layered illustration.
No paid tiers, no ads, no tracking. Personal project hosted on GitHub.

Read these before any task:
- `docs/ARCHITECTURE.md` — modules, data model, pipelines, rules
- `docs/TASKS.md` — the phased task list with acceptance criteria
- `docs/qa/device-checklist.md` — what must be checked on the real device

## Non-negotiables
1. **Reference layer workflow always works.** A user can put an artwork or photo on its own
   layer and draw over it on another layer. Reference layers are locked, dimmed (35%) and
   excluded from export by default. Never break this; every PR that touches layers,
   rendering, save/load or export must keep `ReferenceLayerTest`-style coverage green.
2. **Never lose user work.** Saves go to a temp file then rename. No silent overwrite on sync.
3. **Domain stays pure Kotlin.** `:core:domain` is a Kotlin/JVM module (no Android at all) and
   `core/data/ProjectManifest.kt` imports nothing from `android.*`. Put Android code in `:core:engine`,
   `:core:data`, `:core:ui`, `:feature:*`.
4. **Main thread owns the Editor.** Only `snapshot` copies cross to background threads.
5. **Every behaviour change has a test** (JVM unit test where possible).
6. **On-device AI comes last** (Phase 6), in its own optional module, offline only.
7. **Google Drive is the only cloud**, `drive.file` scope only, no backend server.

## Commands
- Build debug APK: `./gradlew :app:assembleDebug`
- Install on phone: `./gradlew :app:installDebug`
- Unit tests (all modules): `./gradlew testDebugUnitTest :core:domain:test`
- Everything CI runs (tests, lint, ktlint, detekt): `./gradlew check` — needs JDK 21 (Robolectric, SDK 35)
- Auto-format: `./gradlew ktlintFormat`
- Instrumented tests (phone connected): `./gradlew :app:connectedDebugAndroidTest`

## Code style
- Kotlin official style, 4-space indent, trailing commas, max line ~120.
- Small functions, early returns, no `!!` (use `?: return` / `requireNotNull` with a message).
- Compose: state hoisted to ViewModels; composables take state + lambdas.
- Names a user sees are plain English ("Reference 1", "Layer 2", "Exported to Pictures/TraceFlow").
- Comments explain *why*, not *what*.

## Agent team
- `engineer` (`.claude/agents/engineer.md`): architect + developer + self-review.
- `tester` (`.claude/agents/tester.md`): independent QA; writes and runs tests; reports PASS/FAIL.
- `/build <task-id>` runs engineer → tester → fix loop. `/test <task-id>` runs the tester only.

## Definition of done (every task)
- Acceptance criteria in `docs/TASKS.md` met.
- `./gradlew check` green.
- Change note in `docs/changelog/<task-id>.md` (what, why, how to verify).
- Tester report `docs/qa/<task-id>.md` says PASS.
- Task ticked in `docs/TASKS.md`.
