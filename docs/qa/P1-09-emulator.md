# P1-09 Phase 1 gate — partial run on an emulator

Not the real gate: the gate must run on the Galaxy S26 Ultra with an S Pen. This records what was checked on
an Android 14 Pixel Tablet emulator (2560x1600, 576 MB heap) on 2026-12-15, using adb stylus input.

| # | Item | Result |
|---|------|--------|
| 1 | Trace a photo → reference bottom, locked, 35 %, not exported, Layer 1 selected | ✅ |
| 2 | Draw over the photo lands on Layer 1 | ✅ (stylus input; layer thumbnail updates) |
| 3 | Drawing on the reference → "Layer is locked" | ✅ |
| 4 | Reference opacity slider + single-step undo | ✅ 35 → 80 % live, one undo back to 35 % |
| 5 | Show in grayscale | ✅ |
| 6 | Export PNG has no photo | ✅ exported 1920x2560 PNG: 0 photo-coloured pixels |
| 7 | Include in export → photo appears | ✅ re-export: 0 white pixels (photo present, in grayscale as set) |
| 8 | Share from Gallery opens Trace Mode | ⏳ device (adb's shell can't grant media URI access; same code path as Trace a photo, which passes) |
| 9 | Add reference to an existing drawing | ✅ reference at bottom (35 %, not exported), new ink layer on top |
| 10–13 | Pressure, side-button erase, hover outline, palm rejection | ⏳ device only (needs S Pen) |
| 14–15 | Pan/zoom/rotate, fit, 2-/3-finger tap undo/redo | ⏳ device (adb has no multi-touch) |
| 16 | Toolbars fade while drawing | ✅ seen during transform/drawing sessions |
| 17–18 | Marker overlap, airbrush, eraser | ✅ marker self-overlap uniform grey; airbrush soft; eraser clean |
| 20 | Kill and reopen keeps the drawing | ✅ autosave wrote Trace.tflow; reopened after force-stop earlier |
| 21 | Gallery thumbnail, rename, delete | ✅ |
| 22 | 30 min, 10+ layers, no crash | ◐ short stress: 21 layers (the device limit) with strokes on each, saved and reopened, ~190 MB, no crash/OOM; the 30-minute run needs the device |
| — | Transform (P1-03): move, rotate handle, Done, undo | ✅ |
| — | Paste menu (P1-04), no crash opening the editor | ✅ |

P1-06 AC on the emulator: New canvas shows per-size limits (19–23 layers); filling Square to its 21-layer limit
and drawing on every layer caused no OutOfMemoryError; the document saved and reopened intact.

No TraceFlow crashes in logcat during the session (one crash came from a pre-fix APK, see P1-04).
