<div align="center">

# TraceFlow

**Trace, sketch and paint on Android, made for the S Pen.**

[![Android CI](https://github.com/Oblivion97/TraceFlow/actions/workflows/android.yml/badge.svg)](https://github.com/Oblivion97/TraceFlow/actions/workflows/android.yml)
![Platform](https://img.shields.io/badge/platform-Android%2010%2B-3DDC84)
![Kotlin](https://img.shields.io/badge/Kotlin-2.1-7F52FF)
![Compose](https://img.shields.io/badge/Jetpack%20Compose-Material%203-4285F4)

Put a photo on its own reference layer, draw over it on your own layers, and export only your art.
Or skip the photo and use TraceFlow as a full layered drawing app.

Free and open source. No ads, no paid tiers, no account, no tracking.

</div>

---

## Contents
- [Features](#features)
- [Roadmap](#roadmap)
- [Getting started](#getting-started)
- [Development](#development)
- [Project structure](#project-structure)
- [Design principles](#design-principles)
- [Contributing](#contributing)
- [Credits](#credits)
- [License](#license)

## Features

### Trace a photo
- **One tap to start:** the photo goes on a locked, dimmed reference layer, with a blank ink layer
  ready on top. Or share any image from your gallery straight into TraceFlow.
- **Reference layers** have their own opacity, grayscale, lock and visibility, and they are **left out
  of exports by default** (you can include them per layer). Add as many as you like.
- **Move, scale, rotate and flip** a reference with handles or two fingers. References re-render from
  the original photo, so they never lose quality.
- A **floating reference window** you can drag, resize, zoom and pick colours from.
- **Drop or paste images** onto the canvas: Samsung Gallery, Edge Panel, split screen, clipboard, Ctrl+V.

### Drawing
- **Low-latency ink:** the live stroke goes straight to the display's front buffer, with motion
  prediction, so it keeps up with a fast pen.
- **Brushes:** pen, pencil, marker, airbrush and eraser, all pressure-sensitive, with a stabilizer
  (0 to 10) and soft, linear or firm pressure curves. Each brush remembers its own size.
- **Hold to snap:** hold the pen still at the end of a stroke and it becomes a clean line, circle,
  ellipse, rectangle or arc. Keep dragging to resize or rotate it.
- **Fill bucket** with tolerance, gap closing and "sample all layers".
- **Colour:** brush and colour pucks, an HSV editor, recent colours and an eyedropper.
- An optional **pen-on-paper sound** that follows your speed.

### S Pen and gestures
- Hold the side button to erase, pick a colour or undo (you choose). The eraser end of the pen erases.
- A hover outline shows the brush size; palm rejection has Strict, Normal and Off modes.
- One finger pans; two fingers zoom and rotate; a two-finger tap undoes, a three-finger tap redoes.

### Layers and files
- Add, delete, reorder, duplicate, merge, clear, rename, opacity, visibility, lock, with live thumbnails.
- Canvas size and layer count adapt to your device's memory, so you never run out mid-drawing.
  Undo history is bounded by memory too.
- **Autosave**, and **crash-safe** saving: an interrupted save never loses your last good version.
- Export to PNG (with or without a transparent background) in `Pictures/TraceFlow`.

### Interface
- A dark or light theme with floating, canvas-first controls; the toolbars fade while you draw.
- **Lite** mode (the essentials only) and **Pro** mode; a tool rail you can move to either side.

## Roadmap

| Phase | Focus | Status |
|---|---|---|
| 1 | Core canvas and reference layers | Done |
| 2 | Pen feel: low-latency ink, brush panel, snapping, fill, S Pen settings | Done |
| 2B | Brush engine v2: flow and build-up, pencil, charcoal, ink and paint sets, brush library | Next |
| 3 | Pro tools: GPU renderer, blend modes, masks, selections, guides, text | Planned |
| 4 | Formats: PSD, time-lapse, vector ink | Planned |
| 5 | Google Drive sync (`drive.file` scope only, no server) | Planned |
| 6 | Optional on-device AI (offline only) | Planned |

The full task list with acceptance criteria is in [`docs/TASKS.md`](docs/TASKS.md).

## Getting started

### Requirements
- Android 10 (API 29) or newer. Built and tested on a Galaxy S26 Ultra with the S Pen; it works with
  any stylus, or a finger.
- To build it: **JDK 21** and the **Android SDK 35** (Android Studio, latest stable, includes both).

### Build and install
```bash
git clone https://github.com/Oblivion97/TraceFlow.git
cd TraceFlow
./gradlew :app:installDebug      # with a phone connected (USB or wireless debugging)
```
Or open the folder in Android Studio, let it sync, and press **Run**.

## Development

| Task | Command |
|---|---|
| Build a debug APK | `./gradlew :app:assembleDebug` |
| Unit tests (every module) | `./gradlew testDebugUnitTest :core:domain:test` |
| Everything CI runs: tests, Android lint, ktlint, detekt | `./gradlew check` |
| Auto-format Kotlin | `./gradlew ktlintFormat` |
| Instrumented tests (phone connected) | `./gradlew :app:connectedDebugAndroidTest` |

- Engine and storage tests run the real Android graphics code on the JVM through **Robolectric**
  (native graphics mode), so you can check pixels exactly without a device. Robolectric needs **JDK 21**.
- Every push and pull request runs `./gradlew check` and builds the APK on
  [GitHub Actions](.github/workflows/android.yml).
- Before a release, run [`docs/qa/device-checklist.md`](docs/qa/device-checklist.md) on a real device.

## Project structure

```
app/               MainActivity, navigation, share intent, launcher icon
core/domain        Pure Kotlin/JVM: models, transforms, stabilizer, shape recogniser, fill, undo, memory budget
core/engine        Editor (layers, undo, compositing, transforms) and the brush engine
core/data          .tflow save/load (crash-safe), settings, image import, PNG export
core/ui            Theme, logo and shared floating chrome
core/testing       Robolectric pixel helpers shared by the engine and data tests
feature/canvas     Drawing view, low-latency ink overlay, editor screen, pucks, layers, colour, drop/paste
feature/gallery    Drawing gallery, new canvas, trace a photo
feature/settings   Settings screen
docs/              Architecture, roadmap, plans, changelogs, device checklist
```

More detail on how it fits together, including the data model, rendering and save pipeline, is in
[`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md).

## Design principles
1. **The reference workflow always works.** Reference layers are locked, dimmed and left out of
   export by default. Any change to layers, rendering, saving or export keeps this covered by tests.
2. **Never lose work.** Saves write a temporary file and then rename it; nothing is silently overwritten.
3. **The domain stays pure Kotlin.** `core/domain` has no Android code, so it's fast to test and easy
   to reason about.
4. **One thread owns the document.** The main thread owns the editor; only snapshot copies cross to
   background threads.
5. **Every behaviour change comes with a test.**
6. **Private by default.** No analytics, no backend. Cloud sync will only use Google Drive with access
   to its own files.

## Contributing
Issues and pull requests are welcome.
- Follow the Kotlin official style (4-space indent, trailing commas, lines up to about 120 characters).
  `./gradlew ktlintFormat` fixes most of it.
- Keep `./gradlew check` green, and add a test for any behaviour you change.
- Use plain English for anything a user sees ("Reference 1", "Exported to Pictures/TraceFlow").

## Credits
- The drawing sound is edited from CC0 (public domain) recordings on Freesound. See
  [`docs/credits.md`](docs/credits.md).
- Built with Jetpack Compose, AndroidX Graphics (front-buffered rendering) and AndroidX Input
  (motion prediction).

## License
No license has been chosen yet; Apache-2.0 or GPL-3.0 are being considered. Until a `LICENSE` file
is added, all rights are reserved by the author.
