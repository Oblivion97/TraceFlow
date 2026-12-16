# Device checklist (Galaxy S26 Ultra + S Pen)

Run on a real device before closing a phase. Mark each line ✅ / ❌ with a note.

## Reference layer (must always pass)
1. Gallery → Trace a photo → pick a portrait photo. Canvas opens with the photo dimmed, a "Reference 1"
   layer at the bottom (locked, 35%, "not exported") and "Layer 1" selected above it. ✅ S26 Ultra, 2026-12-16
2. Draw over the photo. Lines appear on Layer 1, never on the reference. ✅ S26 Ultra, 2026-12-16
3. Select the reference layer and try to draw → "Layer is locked" message. ✅ S26 Ultra, 2026-12-16
4. Layers → reference → opacity slider 0–100% updates live; undo restores the previous value in one step. ✅ S26 Ultra, 2026-12-16
5. Reference → "Show in grayscale" works. ✅ S26 Ultra, 2026-12-16
6. Menu → Export PNG → open Gallery: the image shows only your lines on white, no photo. ✅ S26 Ultra, 2026-12-16
7. Reference → "Include in export" → export again: photo now appears. ✅ S26 Ultra, 2026-12-16
8. Gallery app → Share a photo → TraceFlow opens it in Trace Mode. ✅ S26 Ultra, 2026-12-16
9. Editor → Add reference (photo icon) on an existing drawing: new reference at the bottom, new ink layer on top. ✅ S26 Ultra, 2026-12-16

## Pen and gestures
10. Pressure: light stroke is thin, hard stroke is thick (Pen brush). ✅ S26 Ultra, 2026-12-15
11. Hold the S Pen side button while drawing → erases. Release → draws again. ✅ S26 Ultra, 2026-12-16
    (pressing the button mid-stroke keeps that stroke as ink — the button is read at pen-down, by design)
12. Hover the pen: a brush-size circle follows it; it disappears when the pen leaves. ✅ S26 Ultra, 2026-12-16
13. Rest your palm on the screen while drawing: no stray marks, stroke not cancelled. ✅ S26 Ultra, 2026-12-16
14. One finger pans; two fingers zoom and rotate smoothly; Menu → Fit canvas resets. ✅ S26 Ultra, 2026-12-16
15. Two-finger tap = undo; three-finger tap = redo. ✅ S26 Ultra, 2026-12-16
16. Toolbars fade out while drawing and come back after. ✅ S26 Ultra, 2026-12-16

## Brushes
17. Marker at 60%: overlapping parts of one stroke do not get darker. ✅ S26 Ultra, 2026-12-16
18. Airbrush builds up softly; eraser at small and large sizes. ✅ S26 Ultra, 2026-12-16
19. Stabilizer: (once P2-02 adds the slider) level 10 makes slow wobbly lines smooth. ✅ S26 Ultra, 2026-12-16

## Saving
20. Draw, press Home, force-stop the app, reopen → drawing is there. ✅ S26 Ultra, 2026-12-16
21. Back to gallery: thumbnail shows the latest drawing; rename and delete work. ✅ S26 Ultra, 2026-12-16

## Stability
22. 30 minutes of drawing with 10+ layers: no crash, no visible slowdown. ✅ S26 Ultra, 2026-12-16 — owner: well over 30 min of drawing across today's test session, no crash

---
**Run 2026-12-16 — Galaxy S26 Ultra (SM-S948W, Android 17 / One UI 9), owner:** all 22 items ✅.
Fixes made during the run: gallery/brush panel phone layouts, low-latency ink (lag, then stutter),
overlay readiness after app switch, recent colours, hold-to-snap recogniser (tuned on recorded strokes),
false "Save failed" during autosave.
