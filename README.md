# TraceFlow

[![Android CI](https://github.com/Oblivion97/TraceFlow/actions/workflows/android.yml/badge.svg)](https://github.com/Oblivion97/TraceFlow/actions/workflows/android.yml)

A free, open-source Android drawing app for the S Pen. Put a photo or artwork on its own
reference layer, draw over it on your own layers, and export just your art — or use it as a
full layered illustration app.

No ads, no paid tiers, no account needed.

## What works now (v0.1)
- **Trace a photo** in one tap: the photo goes on a locked, dimmed reference layer and a blank ink layer
  is ready on top. Or Share any image from Gallery to TraceFlow.
- **Reference layers**: opacity, grayscale, lock, hide, excluded from export by default (toggle per layer).
  Add as many as you like to any drawing.
- **Layers**: add, delete, reorder, duplicate, merge down, clear, rename, opacity, visibility, lock (24 max).
- **Brushes**: pen, pencil, marker, airbrush, eraser — pressure-sensitive, with stroke smoothing.
- **S Pen**: hold the side button to erase, eraser tip support, hover shows brush size, palm is ignored while drawing.
- **Canvas**: one-finger pan, two-finger zoom and rotate, two-finger tap undo, three-finger tap redo.
- **Move, scale, rotate and flip** a reference (or any layer) with handles or two fingers; references
  re-render from the original photo, so they never lose quality.
- **Drop or paste images** onto the canvas (Samsung Gallery, Edge Panel, split screen, clipboard, Ctrl+V).
- Brush and colour pucks (drag for size/opacity or brightness/saturation), HSV colour editor, recent
  colours, eyedropper, live layer thumbnails, undo bounded by memory.
- Projects saved automatically (`.tflow`) and crash-safely: a save interrupted at any point never loses
  the last good version. PNG export to `Pictures/TraceFlow`.
- Canvas size and layer count adapt to the device's memory, so it never runs out mid-drawing.
- **Low-latency ink**: the live stroke is drawn straight to the front buffer with motion prediction.
- **Hold to snap**: hold the pen still at the end of a stroke to get a clean line, circle, ellipse,
  rectangle or arc, then drag to resize/rotate it.
- **Fill bucket** with tolerance, gap closing and "all layers" sampling.
- Brush panel (stabilizer 0–10, soft/linear/firm pressure, size remembered per brush), S Pen side-button
  action (eraser/eyedropper/undo), palm rejection modes, hover preview toggle.
- Lite / Pro interface, movable tool rail, floating reference window with colour picking.
- Settings: dark/light theme, autosave interval, default canvas size, finger drawing default.

See `docs/TASKS.md` for the roadmap (pro tools, PSD, vector ink, Google Drive sync, on-device AI).

## First build
Requirements: Android Studio (latest stable) or JDK 21, Android SDK 35.

1. Open the folder in Android Studio and let it sync. Accept any suggested Gradle/AGP or library
   upgrades — the versions in `gradle/libs.versions.toml` are a known-good baseline, not the newest.
2. Connect the phone (Developer options → USB debugging) and press Run, or:
   ```
   ./gradlew :app:installDebug
   ```
3. Run everything CI runs (tests in every module, Android lint, ktlint, detekt): `./gradlew check`.
   Auto-format Kotlin with `./gradlew ktlintFormat`.

## Working with Claude Code
This repo ships an agent team for Claude Code:

| Command | What it does |
| --- | --- |
| `/build P1-03` | Engineer agent designs, builds and self-reviews the task; Tester agent verifies it; fix loop until PASS |
| `/test P1-03` or `/test layers` | Tester agent only |

Agents follow `CLAUDE.md`, `docs/ARCHITECTURE.md`, `docs/TASKS.md`. Agents never commit or push.

## Project layout
```
app/             MainActivity, navigation, share intent, launcher icon
core/domain      pure Kotlin/JVM: models, transforms, stabilizer, undo stack, memory budget
core/engine      Editor (layers, undo, compositing, transforms), BrushEngine
core/data        .tflow save/load (crash-safe), image import, PNG export
core/ui          theme and shared floating chrome
core/testing     Robolectric pixel helpers shared by engine and data tests
feature/canvas   drawing view, editor screen, pucks, layers panel, colour editor, drop/paste
feature/gallery  project grid, new canvas, trace a photo
feature/settings settings screen
```

## License
Open source. License not chosen yet (Apache-2.0 or GPL-3.0) — add a `LICENSE` file before publishing.
