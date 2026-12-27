# TraceFlow tasks

A task is done when its acceptance criteria (AC) pass, `./gradlew check` is green, it has a change note in
`docs/changelog/` and it has been verified independently. Tick the box when done.

## Status (updated 2026-12-23)

| Area | Done | Open | State |
|---|---|---|---|
| Phase 1 — Core canvas and reference layer | 11 / 11 | — | ✅ Complete |
| Phase 2 — Pen feel and ergonomics | 8 / 8 | — | ✅ Complete |
| UI-01 — Liquid Glass interface | 1 / 1 | owner device checks | ✅ Tester PASS |
| Phase 2B — Brushes | 3 / 11 | B-04 … B-11 | 🔨 In progress — B-01…B-03 ✅; B-04 built, QA pending on device |
| Phase 3 — Pro tools | 0 / 11 | all | ⏳ Not started |
| Phase 4 — Advanced media and formats | 0 / 7 | all | ⏳ Not started |
| Phase 5 — Google Drive sync | 0 / 5 | all | ⏳ Not started |
| Phase 5B — Brainstorming panel (live share to a browser) | 0 / 6 | all | ⏳ Not started |
| Phase 6 — On-device AI (optional) | 0 / 5 | all | ⏳ Not started (last) |

**Next up:** connect the phone and finish **B-04** QA round 2 (`docs/qa/B-04.md`), with the owner device checks for
B-02/B-03/B-04 → **B-05 Dry painting set** (`/build B-05`).

### Owner items
- [x] Commit and push the uncommitted work (Liquid Glass UI-01, B-01 Flow) — pushed in `d9d9afc`.
- [ ] Choose a licence (Apache-2.0 or GPL-3.0).
- [ ] Decide whether `CLAUDE.md` goes in git.
- [ ] Turn Samsung Auto Blocker back on.
- [ ] Drawing sound tuning — parked by owner.

### Device checks waiting on the owner (S26 Ultra)
- [x] **B-01** (`docs/qa/B-01.md`, D1–D11) — all pass 2026-12-17 (round 2, after the ink-overlay fix), at Pencil Flow ≈ 30 %: one stroke is light and going over it
  darkens; ink stays under the nib when drawing fast; taps leave a visible dot; the side-button eraser
  erases fully; no stutter on long thin scribbles; a resting pen's dot doesn't darken too fast.
- [ ] **B-02** (`docs/qa/B-02.md`, D1–D9 + checklist 1–3, 6, 10, 11, 17, 18, 20, 22): hard pencil stays dark
  under a light pass; light pencil paler; Pen flick thinner; tilt (if the S Pen reports it); latency as B-01.
- [ ] **B-03** (`docs/qa/B-03.md`): no visible change expected yet (no brush uses a tip); checklist 2, 3, 6, 7, 10,
  11, 14, 17, 18, 22 confirm nothing changed. Tip/grain look and lag (O1) checked with the B-04 presets.
- [ ] **B-04** (`docs/qa/B-04.md`, D1–D8 with the round 2 changes). Decisions needed: marker overlap across strokes
  (O2) and the Brush-tip marker's taper (O4).
- [ ] **UI-01** (`docs/qa/UI-01.md`): S Pen side-button click while hovering opens quick tools on One UI
  (Air command may intercept it); the glass light doesn't shimmer from hand tremor; TalkBack pass
  (`./gradlew :app:connectedDebugAndroidTest`).

## Phase 1 — Core canvas and reference layer
Gate: trace a photo on the S26 Ultra and export the art without the photo; no crash in 30 minutes of drawing.

> Status 2026-12-16: ✅ complete. All tasks have tester PASS reports; P1-08 CI passed on GitHub; P1-09: the
> full device checklist passed on the S26 Ultra (`docs/qa/P1-09.md`).

- [x] **P1-00 Starter project** — Kotlin + Compose app: gallery, new canvas presets, one-tap Trace Mode,
  reference layers (locked, 35%, grayscale option, excluded from export), raster layers (add, delete, move,
  duplicate, merge down, clear, rename, visibility, lock, opacity), pen/pencil/marker/airbrush/eraser with
  pressure, stabilizer, S Pen side button = eraser, hover outline, pan/zoom/rotate, 2-finger undo,
  3-finger redo, eyedropper, HSV colour picker, `.tflow` save/load + autosave, PNG export, Share-to-trace.
- [x] **P1-01 Engine tests (Robolectric)** — Add Robolectric; write `ReferenceLayerTest` and `EditorTest`.
  AC: reference import puts the image at the bottom, locked, 35%, excluded; ink layer above is active;
  `flatten()` output has no reference pixels; stroke/undo/redo restores exact pixels; merge down and
  delete are undoable; save → load round-trips all props and pixels.
- [x] **P1-02 Split into Gradle modules** — `:core:domain` (pure Kotlin/JVM), `:core:engine`, `:core:data`,
  `:feature:canvas`, `:feature:gallery`, `:app`. AC: no behaviour change; domain module has no Android
  dependency; all tests still pass.
- [x] **P1-03 Transform reference** — Move, scale, rotate and flip the image on a reference layer (and any
  raster layer) with two fingers or handles; undoable. AC: transform is saved; reference keeps full quality
  (re-render from the original stored in `refs/` instead of resampling the layer bitmap).
- [x] **P1-04 Drop and paste images** — `OnReceiveContentListener` on the canvas: drag from Samsung Gallery /
  Edge Panel or paste from clipboard adds a reference layer. AC: works in split screen; unsupported types
  show a message.
- [x] **P1-05 Layer thumbnails** — Small live thumbnail per row in the layers panel. AC: updates after each
  stroke within 300 ms; no frame drops while drawing.
- [x] **P1-06 Memory guard** — Max canvas size and layer count derived from device memory; warn before
  creating a canvas that would exceed it. AC: no OutOfMemoryError when filling all allowed layers at max size.
- [x] **P1-07 Crash-safe saving** — On start, recover or clean `.tmp` files; keep the previous good file until
  the new one is written. AC: killing the app mid-save never loses the last saved version (test with a
  fake failing stream).
- [x] **P1-08 CI** — GitHub Actions: build, unit tests, ktlint, detekt, upload debug APK. AC: badge in README.
- [x] **P1-10 Modern UI (Sketchbook-inspired)** — Dark-first graphite theme with one warm accent; opaque
  floating chrome; vertical tool rail; brush puck (drag up/down = size, left/right = opacity, tap = sliders);
  colour puck (drag = brightness/saturation, tap = editor) + recent swatch strip; HSV square colour editor;
  restyled layers panel; gallery with action cards, relative dates and proportional new-canvas tiles; new icon.
  AC: every P1-00 feature still reachable; puck drags lock to one axis; `PuckMathTest` green; no white flash
  on launch; reference layer workflow unchanged.
- [x] **P1-09 Phase 1 gate** — Run `docs/qa/device-checklist.md` on the S26 Ultra; fix anything red.

## Phase 2 — Pen feel and ergonomics
Gate: inking feels as fast as Samsung Notes side by side.

> Status 2026-12-16: Phase 2 complete — all of P2-01 … P2-08 PASS (tester reports in `docs/qa/`, P2-01 on
> the owner's side-by-side acceptance). Gate passed on the S26 Ultra.

- [x] **P2-01 Low-latency ink** — `androidx.graphics` `CanvasFrontBufferedRenderer` for the live stroke +
  `androidx.input` motion prediction. AC: measured touch-to-pixel latency lower than P1 (Macrobenchmark
  or high-speed video), no visual tearing. *(Amended by the owner 2026-12-16: side-by-side with Samsung Notes
  on the S26 Ultra accepted instead of a measurement — see docs/qa/P2-01.md.)*
- [x] **P2-02 Brush panel** — Stabilizer slider (0–10), pressure curve (soft/linear/firm), per-brush size memory.
- [x] **P2-03 Hold-to-snap shapes** — Hold the pen still 0.5 s at stroke end → line, circle, ellipse,
  rectangle, arc; drag to adjust before lifting. AC: undo removes the shape in one step.
- [x] **P2-04 Fill bucket** — Flood fill on the active layer or "all layers" sample, tolerance, gap closing
  (1–10 px). AC: fills a circle drawn with a 3 px gap without leaking.
- [x] **P2-05 S Pen settings** — Choose side-button action (eraser / eyedropper / undo), hover preview on/off,
  palm rejection mode. ~~Air actions via the S Pen Remote SDK~~ — dropped by the owner (2026-12-15): not needed.
- [x] **P2-06 Lite / Pro interface** — Lite shows 4 controls (brush, eraser, undo/redo, layers); Pro adds the
  rest; floating bars auto-hide while drawing (already in P1) and can be moved.
- [x] **P2-07 Floating reference window** — Picture-in-picture reference viewer that can be moved, resized,
  zoomed and colour-sampled; separate from reference layers.
- [x] **P2-08 Settings screen** — Theme, finger drawing default, autosave interval, default canvas size.

## UI — Liquid Glass (owner-approved concept, 2026-12-16)
- [x] **UI-01 Liquid Glass interface** — Stages 1–4 done (glass engine, light/dark glass theme, Library,
  Settings, dialogs; editor top bar with title capsule, morphing menu and colour palette, layer strip; see
  `docs/changelog/UI-01.md`). Stage 3 added gallery search, trace set-up, export sheet (PNG/JPG), colour wheel + HEX.
  Stage 4 added quick tools (S Pen hover button / long-press) and liquid motion everywhere.
  Tester **PASS** 2026-12-17 (`docs/qa/UI-01.md`). Owner device checks listed under Status. Phase 2B/3/4/5
  features shown in the mockups come with their phases.

## Phase 2B — Brushes (plan: `docs/plans/brushes.md`)
Gate: low-flow brushes build tone gradually; sketch, ink and paint sets feel distinct; ink latency still
matches Samsung Notes on the S26 Ultra.

- [x] **B-01 Stamp engine** — all brushes drawn as dabs; spacing, flow vs opacity, seeded jitter; works with
  the low-latency overlay. Low flow builds up over repeated passes; latency unchanged on device.
  *Built 2026-12-17 (`docs/changelog/B-01.md`): Flow slider, flow stamps, per-brush flow memory; 8 QA bugs
  fixed over 4 rounds. Tester **PASS** (round 4, `docs/qa/B-01.md`, 453 tests green). Seeded jitter moves to
  B-03 with the tips. Device check **PASS** 2026-12-17 (round 2: live-ink offset and stroke-start stutter fixed).*
- [x] **B-02 Dynamics** — pressure → size/flow/opacity curves, speed thinning, taper in/out, tilt where reported.
  *Built 2026-12-17 (`docs/changelog/B-02.md`). Tester **PASS** round 2 (`docs/qa/B-02.md`): 533 JVM + 21 device
  tests green; 1 bug fixed (light pass inside a pencil stroke lightened dark ink). Taper built but off until B-04.
  Owner device checks D1–D9 listed under Status.*
- [x] **B-03 Tips and paper grain** — hard/soft round, pencil, charcoal, chalk, bristle, flat; canvas-fixed grain.
  *Built 2026-12-17 (`docs/changelog/B-03.md`). Tester **PASS** round 2 (`docs/qa/B-03.md`): 583 JVM + 47 device
  tests green; 1 bug fixed (stray first stamp on flat/bristle). Seeded jitter included. No brush uses a tip yet.
  **Before B-04 ships presets:** O1 — grained strokes redraw the whole stroke every overlay frame (5–9× a classic
  pencil on long strokes); measure on the device and optimise (cached stamp layer / larger textured step).*
- [ ] **B-04 Sketching and inking sets** — pencils (HB/2B/6B, mechanical, blue), charcoal, chalk, fineliner,
  technical pen, G-pen, brush pen, ballpoint; hard/soft/textured erasers. Old brushes kept as presets.
  Taper (built in B-02, off on every brush) is switched on per preset here — owner decision 2026-12-17:
  brush pen, G-pen, inkers and calligraphy taper; the Classic Pen/Pencil/Marker stay untapered.
  *Built 2026-12-17 (`docs/changelog/B-04.md`): 45 brushes and the brush list. Tester round 2 **PENDING**
  (`docs/qa/B-04.md`): JVM tests green, device re-check not run (phone unreachable).*
- [ ] **B-05 Dry painting set** — round, flat, bristle, gouache, acrylic, palette knife, airbrushes, spray.
- [ ] **B-06 Brush library UI** — categories, live previews, favourites, recents, search, per-brush memory, Flow slider;
  fast with ~150 brushes (full library coverage in `docs/plans/brushes.md`).
- [ ] **B-08 Translucent eraser fix** — QA O1: at Flow 100 % an eraser below full opacity over-erases where its
  round segment ends overlap (30 % opacity removes ~83 %). Erase one stroke as a single pass at its opacity,
  matching Flow < 100 %. Un-ignore the O1 test.
- [ ] **B-09 Pattern and halftone brushes** — dots, lines, crosshatch, grid, checker, stars, gradient screens;
  pattern fixed to the canvas with scale and angle. Pixel test: pattern doesn't move with the stroke.
- [ ] **B-10 Stamp and scatter brushes** — shape and splatter sets (grass, leaves, fur, stars, sparkle, chain,
  stitches, splats, drips): tip images, scatter, count, rotation follow-path/random, size/angle jitter (seeded,
  so redraw is identical).
- [ ] **B-11 Glow brushes** — soft/hard glow, neon line, light rays, sparkle glow drawn with an additive stroke.
  Pixel test: glow over a dark area brightens it and never darkens.
- [ ] **B-07 Wet media** (after P3-01) — smudge/blender, watercolour wet edges, colour pickup.

## Phase 3 — Pro tools
Gate: a full illustration with 20+ layers at 4K stays smooth.

- [ ] **P3-01 Tiled GPU renderer** (OpenGL ES 3.2, 256 px tiles, dirty-tile undo)
- [ ] **P3-02 Blend modes** (16: normal, multiply, screen, overlay, add, darken, lighten, colour dodge/burn, …)
- [ ] **P3-03 Clipping masks and alpha lock**
- [ ] **P3-04 Layer masks**
- [ ] **P3-05 Layer groups**
- [ ] **P3-06 Selections** (lasso, rectangle, ellipse, magic wand) + copy/cut/paste
- [ ] **P3-07 Transform, warp, liquify** on selections and layers
- [ ] **P3-08 Brush editor** (tip shape, grain texture, spacing, jitter, pressure/tilt mapping, import/export brushes)
- [ ] **P3-09 Guides** (perspective 1/2/3-point, symmetry, grid, ruler)
- [ ] **P3-10 Text layers**
- [ ] **P3-11 Colour tools** (colour wheel + square, palettes, HSV/RGB/hex input, adjustment: hue/sat, curves)

## Phase 4 — Advanced media and formats
Gate: an exported PSD opens in Krita with layers and blend modes intact.

- [ ] **P4-01 Vector ink layers** (pressure-width splines; edit curves and width after drawing)
- [ ] **P4-02 Wet media** (watercolour and oil blending brushes)
- [ ] **P4-03 PSD export** (layers, opacity, visibility, blend modes, groups)
- [ ] **P4-04 PSD import** (raster layers first)
- [ ] **P4-05 SVG export** for vector layers
- [ ] **P4-06 Timelapse** recording and MP4 export
- [ ] **P4-07 Custom tool dock** (pin favourite tools)

## Phase 5 — Google Drive sync
Gate: edit on one device, open on another, no lost work.

- [ ] **P5-01 Sign-in + authorization** (Credential Manager, Google Identity, `drive.file` scope only)
- [ ] **P5-02 Sync worker** (WorkManager; upload changed projects to `/TraceFlow/Projects/`; Wi-Fi-only option)
- [ ] **P5-03 Download and open** projects from Drive on a second device
- [ ] **P5-04 Conflict handling** (keep both, never overwrite silently)
- [ ] **P5-05 Auto-export** PNG/PSD to `/TraceFlow/Exports/`

## Phase 5B — Brainstorming panel (plan: `docs/plans/brainstorming.md`)
Gate: draw on the phone and watch it appear live in a browser on another device on the same Wi-Fi, with no
internet, no account and no cloud; stopping the share ends every connection.

- [ ] **BR-01 Brainstorming panel** — card on the main page; whiteboard-style surface (plain/dark/grid/lined
  paper, pages) using the editor's canvas and brushes; saved like any project.
- [ ] **BR-02 Local share server** — HTTP + WebSocket in a foreground service, Wi-Fi only, random token per
  session, auto-stop on Wi-Fi loss; nothing listens when not sharing.
- [ ] **BR-03 Browser viewer** — self-contained page (no CDN): live canvas, fit/zoom/pan, follow the phone's
  view, full-screen, auto-reconnect; Chrome, Edge, Firefox, Safari.
- [ ] **BR-04 Live stroke streaming** — in-progress points + brush settings live, committed tiles,
  undo/clear/pages mirrored, late-join snapshot; phone latency unchanged with 3 viewers.
- [ ] **BR-05 Share sheet** — link + QR, copy, optional PIN, viewer count, Stop sharing, "not on Wi-Fi" message.
- [ ] **BR-06 Presenter extras** — S Pen hover as a pointer dot in the browser, page thumbnails, save page as PNG.

## Phase 6 — On-device AI (optional module)
Gate: every AI result lands on a new layer and works without internet.

- [ ] **P6-01 `:feature:ai` module + `ReferenceProcessor` interface**, build flavour without AI
- [ ] **P6-02 Model download manager** (download on first use, delete, size shown)
- [ ] **P6-03 Reference line extraction** (classic edges first, then a LiteRT line-art model)
- [ ] **P6-04 Subject cutout** (ML Kit Subject Segmentation → new reference layer)
- [ ] **P6-05 Auto flat colour** under line art
