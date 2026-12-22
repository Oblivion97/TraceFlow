# TraceFlow architecture

How TraceFlow is put together: modules, data model, rendering and save pipelines, and the rules every
change follows. The roadmap is in `docs/TASKS.md`.

## Modules
```
:app                (Android app)    MainActivity / TraceFlowApp: navigation (gallery <-> editor), share intent
:feature:gallery    (Android lib)    project grid, new canvas (memory-aware presets), Trace a photo
:feature:settings   (Android lib)    settings screen (reads/writes SettingsStore)
:feature:canvas     (Android lib)    EditorScreen (Compose HUD), DrawingView, TransformController, pucks,
                                     LayersPanel, ColorPickerDialog, ImageDrop, EditorViewModel
:core:ui            (Android lib)    theme (TfColors, TraceFlowTheme) and shared chrome components
:core:data          (Android lib)    ProjectStore (.tflow ZIP, crash-safe), ImageIO, ProjectManifest (pure)
:core:engine        (Android lib)    Editor (layers, history, compositing, transforms), BrushEngine, Layer
:core:domain        (Kotlin/JVM)     models, AppSettings, LayerTransform, Stabilizer, UndoStack, MemoryBudget,
                                     PuckMath, ThumbnailPlan, ImageMime, FloodFill, ShapeRecognizer, PenRules,
                                     DockMath, PipMath, LowLatencyPolicy, list ops
:core:testing       (Android lib)    TestPixels: Robolectric helpers for engine and data tests
```
Dependencies go downward only (feature -> data -> engine -> domain; features -> ui). `:core:domain` is a
plain Kotlin/JVM module, so it cannot use `android.*` even by accident.

## Document model
- `Editor(width, height, name)` owns `layers` (bottom → top), `activeLayerId`, `UndoStack<Command>`.
- `Layer(props, bitmap, source?)` — bitmap is canvas-sized ARGB_8888; `pixelVersion` is bumped on every
  pixel change (thumbnails watch it). `source` is a reference's original image (immutable).
- `LayerProps`: id, name, type (RASTER | REFERENCE), opacity, visible, locked, excludeFromExport, grayscale,
  transform (`LayerTransform`: centre, scale, rotation, flipH/V — references only).
- Reference layer defaults: locked, opacity 0.35, excludeFromExport = true, inserted at the bottom,
  a new ink layer is added on top and selected.

## Stroke pipeline
1. `DrawingView.onTouchEvent`: stylus (or finger if enabled) → canvas coords via inverse view matrix,
   including all historical samples. Side button / eraser tip → eraser for that stroke.
2. `Editor.beginStroke` checks the active layer (exists, visible, unlocked), creates a `LiveStroke`.
3. Each point → `Stabilizer` → `BrushEngine.extend` (adds line segments or airbrush dabs, grows dirty rect).
4. While drawing, the live stroke is rendered as geometry on top of its layer inside `saveLayer`
   (cheap on the GPU, no bitmap upload per frame).
5. Pen-up → `Editor.endStroke` renders the stroke into the layer bitmap once, inside `saveLayerAlpha`
   so stroke opacity never darkens overlaps; stores before/after pixels of the dirty rect for undo.

Brush dynamics (B-02): `BrushSettings.dynamics` (null = the kind's `BrushDynamics.forKind`) holds separate
pressure → size, flow and opacity curves (`DynamicsCurve`), speed thinning, taper in/out and tilt gains; the
maths is in `DynamicsMath` (pure). `BrushEngine` applies size, speed, tilt and the start taper per point as it
extends the stroke (so the overlay's incremental deltas stay exact); the end taper is applied in `finish` from
each piece's stored untapered size and distance along the stroke. A pressure → opacity ("graded") line
keeps the strongest ink within the stroke: each piece's strength is drawn as a grey level into a black
layer with `LIGHTEN` (a per-pixel max), and a colour-matrix filter on that layer turns grey into the stroke
colour's alpha. Graded strokes go to the overlay as whole frames, not deltas. Hold-to-snap shapes skip
taper, speed and tilt.

Tips and grain (B-03): `BrushSettings.tip` (`BrushTip`: hard/soft round, pencil, charcoal, chalk, bristle,
flat), `grain` (`PaperGrain`) and `jitter` (`BrushJitter`) are all null by default, which is the classic
brush, pixel for pixel. Tip images and the grain tile are procedural (`TipShapes`, `PaperTexture`, pure) and
turned into shared ALPHA_8 bitmaps by `TipBitmaps` (lazy, ≤ 256 px, one per size bucket, lock free, drawn
from the main and overlay threads). Jitter is `JitterMath`: a pure function of the stroke's seed (its first
point) and the stamp's index, baked into each `Dab` (`x`, `y`, `r`, `spin`), so redraw, live preview and
commit agree. Grain is a stroke-level mask: after the stroke is drawn into its opacity layer, `GrainCutter`
draws the tile with DST_OUT through a repeating `BitmapShader` in canvas coordinates, so the grain is fixed
to the paper under any view matrix. Grained strokes go to the overlay as whole frames (`LiveInfo.textured`).

Brush sets (B-04): the brushes a user picks are data, `BrushPresets` (pure): each `BrushPreset` is a named
`BrushSettings` (kind, tip, grain, jitter, dynamics with taper, flow, opacity) plus a size range, grouped Sketch / Ink /
Markers / Erase / Classic. The Classic brushes and the Hard eraser are exactly `BrushSettings(kind)`; the tool rail
picks them. `AppSettings.brushPreset` and `presetMemory` (size, opacity, flow per brush; the Classic ones keep size
and flow in the old per-kind maps) bring the brush back after a restart. `BrushDynamics.nibAngle` holds flat tips at
a fixed angle (calligraphy, chisel markers) unless the pen reports a lean. `BrushPreviews` draws each brush's
`PresetPreview` stroke in a private `Editor` for the brush list (off the main thread; it shares nothing with the
open drawing). Whole-frame overlay previews of stamped strokes go through a `StampCache` (QA B-03 O1): the main
thread queues only the stamps added since the last frame (lock-free); the render thread draws them once into
ARGB tiles (256 px, 20 px apron, made where the stroke goes) and each frame blits the tiles, the bridge to the
nib, then grain and opacity, so a frame costs the new stamps, not the stroke. A dropped frame loses nothing (its
stamps stay queued); a snap rebuild starts a new cache. Memory: `StampCache.scaleFor` picks a scale per canvas so
tiles over the whole canvas fit 40 MB: full resolution for every preset and trace canvas (≤ 2560 px), ½ or ¼ for
bigger custom canvases; there is no whole-stroke fallback. Low-flow stamps are weighted by the tip's reach along
the path (`TipReach`; flat and bristle tips reach less than their diameter), so a flat nib lays down its flow.

## Transforms (P1-03)
`Editor.beginTransform(id)` opens a `TransformSession` (source bitmap + start/current `LayerTransform`).
While open, `composite` draws the source through the live matrix and `TransformController` turns touches
into transform changes (move, corner scale, rotate handle, two-finger pinch/rotate). `commitTransform`:
- reference: stores the new transform and re-renders the layer from its original — never resampling the
  already-resampled pixels; undo/redo swap the transform and re-render;
- raster: bakes the transformed copy into the pixels with a full-layer pixel undo step.
Painting into a reference (only possible after unlocking it) drops its original so that paint can't be
lost by a later re-render.

## Phase 2 additions
- **Settings**: `AppSettings` (pure) persisted by `SettingsStore` (one JSON value in SharedPreferences,
  process-wide StateFlow). The editor view model collects it, so changes apply to an open drawing.
- **Low-latency ink**: `InkOverlay` (SurfaceView, `CanvasFrontBufferedRenderer`) sits under `DrawingView`
  in a FrameLayout; its surface shows above the window. Eligible strokes (`LowLatencyPolicy`) are drawn
  there from immutable `LivePreview` copies (render thread) plus `MotionEventPredictor` tails; the canvas
  view skips the live stroke (`composite(drawLive = false)`) and repaints on pen-up.
- **Hold to snap**: `DrawingView` restarts a 500 ms timer on movement; on fire, `Editor.snapLiveStroke()`
  runs `ShapeRecognizer` on the raw points and rebuilds the live stroke from the shape; later moves scale
  and rotate it about the start; `endStroke` commits it as one step.
- **Fill**: `Editor.fillSource` copies pixels on main → `FloodFill.region` on Default → `Editor.applyFill`
  on main (skipped if the revision changed), one pixel undo step; rim pixels drawn DST_OVER.
- **S Pen**: `PenRules` maps eraser tip / side button / setting to DRAW, ERASE, SAMPLE or UNDO and decides
  palm rejection; `DrawingView` applies it.

## Compositing
`Editor.composite(canvas, forExport)` draws visible layers bottom → top with opacity and optional
grayscale filter. `forExport` skips `excludeFromExport` layers and the live stroke.

## Persistence
- `.tflow` = ZIP: `manifest.json` (versioned), `layers/<id>.png`, `refs/<id>.png` (reference originals),
  `thumb.png`.
- Saves: capture the layer list on the main thread, then per layer copy its pixels on main and compress
  on IO (one extra layer in memory at a time) → write `X.tflow.tmp` + fsync → move the old file to
  `X.tflow.bak` → rename tmp into place → delete bak. `ProjectStore.recover()` (run before the gallery
  lists projects) restores whichever complete version a crash left; one process-wide lock keeps it from
  ever touching a save in progress.
- Autosave 3 s after the last edit, on leaving the editor, and in `onStop`.
- Export: flattened PNG to `Pictures/TraceFlow` via MediaStore (no permission on API 29+).

## Threading
Editor and bitmaps: main thread only. Background threads get copies (`ProjectStore.snapshot` / per-layer
`LayerCapture.copy`). The one exception is a reference's `source`: it is immutable and never drawn into,
so it is compressed on IO without a copy.

## Limits (Phase 1)
- `MemoryBudget(heap)` decides per canvas size how many layer slots fit (max 24; a reference's original
  takes slots too), refuses bitmaps over Android's 100 MB draw limit, and sizes the undo budget (25% of
  the usable heap). New-canvas presets that leave fewer than 4 layers are disabled; trace canvases (2560 px
  long side) shrink to fit.
- Undo: 100 steps and at most the undo budget in bytes (oldest dropped first), stored as dirty-rect pixel
  copies.
