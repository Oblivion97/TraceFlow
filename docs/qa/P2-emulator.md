# Phase 2 — emulator run (Android 14 tablet emulator, 2026-12-15)

Not the phase gate ("inking feels as fast as Samsung Notes side by side" needs the S26 Ultra).

| Task | Checked | Result |
|------|---------|--------|
| P2-01 | Front-buffer surfaces created; mid-stroke screenshot; no ghost after pen-up | ✅ (latency not measured) |
| P2-02 | Brush panel opens from the puck; settings persist | ✅ |
| P2-03 | Wobbly loop held still → perfect circle, one stroke | ✅ |
| P2-04 | Fill inside a snapped circle, outline stays on top | ✅ |
| P2-05 | Settings present; side button / palm rejection | ⏳ needs S Pen |
| P2-06 | Lite shows brush/eraser/undo/redo/layers; rail dragged right and back | ✅ |
| P2-07 | Floating window from a reference; tap picked #CFCFCF | ✅ |
| P2-08 | Settings screen; light theme; changes live in the editor | ✅ |

No TraceFlow crashes in logcat during the run.

## S26 Ultra (SM-S948W, Android 17 / One UI 9) — owner, 2026-12-16
- P2-01 low-latency ink: smooth, no lag, no stutter after the incremental-overlay fix (latency vs Samsung Notes still to compare).
- P2-05 S Pen settings: ✅ side button → Eyedropper samples, → Undo undoes; hover preview off/on; palm rejection Strict / Normal / Off behave as described.
- P2-03 hold-to-snap: ✅ after recogniser tuning — line, circle, ellipse, rectangle, arc snap; adjust-by-drag
  and one-step undo work; V shapes and squiggles stay freehand.
- P2-01 ink vs Samsung Notes side by side: ✅ owner, 2026-12-16 — Phase 2 gate passed.
