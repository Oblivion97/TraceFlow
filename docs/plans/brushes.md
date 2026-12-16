# Plan — Brush engine v2 and brush library

Owner request (2026-12-16): "slower pacing brush options like advanced apps … the pen is good for
writing, fast, sometimes too much ink … various brushes for the sketch artist, paint brushes for
painters and so on."

## Where we are
Five brushes. Pen, Pencil, Marker and Eraser are drawn as solid round-capped segments; Airbrush
stamps soft dots. Pressure changes only width (plus one fixed opacity per kind). There is no *flow*:
every stroke lays down its full colour at once, so you can't build tone up gradually, which is what
"too much ink" means.

## What "slower pacing" needs (the core idea)
Professional apps paint a stroke as many small stamps ("dabs") along the path, and separate:
- **Opacity** is the most a single stroke can cover (a cap).
- **Flow** is how much each dab adds. Low flow means a light touch gives a faint line that darkens as
  you press harder or go over it again. That gradual build-up is the "pacing".
- **Dynamics** map the pen to the dab. Pressure drives size, flow and opacity; speed thins fast flicks
  (brush pen); tilt broadens a pencil laid on its side; taper thins the start and end.
- **Tip and grain:** the dab's shape (round, chalky, bristly, flat) and a paper texture it's masked by,
  so pencil and charcoal catch the paper's tooth.

## Stages

### Stage A — now, on the current CPU renderer
| Task | What | Done when |
|---|---|---|
| **B-01 Stamp engine** | Every brush is drawn as dabs with spacing, *flow* and *opacity* kept separate, and seeded jitter so redraw and undo are identical. Works with the low-latency overlay's incremental deltas. | Low flow builds up over repeated passes (pixel test); latency stays at today's level on the S26 Ultra (dab budget per frame). |
| **B-02 Dynamics** | Pressure → size, flow and opacity curves; speed → size (thinning); taper in and out; tilt → size and angle where the S Pen reports it. | Domain tests for each curve; a light stroke is visibly paler than a hard one. |
| **B-03 Tips and paper grain** | Tip shapes (hard round, soft round, pencil, charcoal, chalk, bristle, flat) and a canvas-fixed paper grain. Generated procedurally, or CC0 with credits. | Pencil and charcoal show grain that stays fixed to the paper, not to the stroke. |
| **B-04 Sketching and inking sets** | Presets: HB, 2B and 6B pencil; mechanical pencil; charcoal; chalk/conté; blue sketch pencil; fineliner; technical pen; G-pen (dip pen); brush pen; ballpoint (low flow). Plus hard, soft and textured erasers. **Taper** (built in B-02, off by default) is switched on here: the brush pen tapers strongly in and out (thin entry, full belly, thin flick), the G-pen and inkers taper lightly, calligraphy tapers out only; Classic Pen/Pencil/Marker stay untapered (owner decision 2026-12-17). | Each preset looks distinct in a preview strip; the old Pen/Pencil/Marker stay available; a brush-pen stroke starts and ends thin (pixel test of taper widths). |
| **B-05 Dry painting set** | Round, flat and bristle brushes; gouache (opaque, flat); acrylic; palette knife; soft and hard airbrush; spray/splatter. No colour mixing yet. | Visible bristle and edge texture; pressure controls coverage. |
| **B-06 Brush library UI** | A panel with categories (Sketch, Ink, Paint, Airbrush, Erase), live stroke previews, favourites and recents. Each brush remembers its size, opacity and flow. A **Flow** slider joins the brush panel. | A brush can be found and picked in 2 taps; settings survive a restart. |

### Stage B — after P3-01 (GPU renderer)
Wet media need to read and mix the pixels already on the canvas for every dab, which is too slow on
the CPU renderer at 120 Hz.

| Task | What |
|---|---|
| **B-07 Wet media** | Smudge and blender; watercolour (transparent, wet edges, bleeding); colour pickup for oils; wet-on-wet. |
| **P3-08 Brush editor** (existing) | Custom brushes from all of the above, plus import and export. |

## Full library coverage (owner request 2026-12-17)
Owner: "see these brush options? I need all of them in my app too" — a reference screenshot of a
commercial app's library (~150 brushes in 17 categories). We match the **breadth**, with our own
brush designs, names, icons (live stroke previews, not product art) and tuning; we don't copy that
app's presets or icons one-to-one.

| Category (reference) | TraceFlow brushes | Task |
|---|---|---|
| Basic / Designer / Traditional | pencils, inkers, ballpoint, fineliner, technical pens (0.1–0.8), G-pen, brush pen, calligraphy flat nib (angle from tilt), hard/soft airbrush, erasers | B-04 (+ B-02 tilt) |
| Fine Art | graphite grades 4H, 2H, H, F, HB, B, 2B … 9B (hardness = grain bite + max darkness) | B-04 |
| Markers | fine, medium, bullet, chisel, wide/blade, brush-tip; overlap darkens only up to opacity | B-04 |
| Texture Essentials / Texture / Pastel | chalk, conté, charcoal (vine/compressed), crayon, soft pastel, oil pastel, rough/scratchy/dry texture stamps | B-03 → B-05 |
| Synthetic Paint / Artist | round, flat, filbert, fan, bristle, rigger, gouache, acrylic, oil (dry), palette knife | B-05 |
| **Half Tone** | dots, lines, crosshatch, grid, checker, stars, gradient screens; pattern fixed to the canvas, scale + angle | **B-09** |
| **Shape / Splatter** | grass, leaves, fur/hair, stars, sparkle, chain, rope, stitches, splats, drips; tip images with scatter, count, rotation (follow path or random), size/angle jitter | **B-10** |
| **Glow** | soft glow, hard glow, neon line, light rays, sparkle glow (additive "add/lighten" stroke) | **B-11** |
| Smudge / Colourless | smudge (soft, hard, bristle, textured), blenders without colour | B-07 (after P3-01) |
| Legacy | today's Pen, Pencil, Marker, Airbrush kept as "Classic" | B-04 |

Target: about 150 brushes across Sketch, Ink, Markers, Paint, Texture, Pattern, Shape, Splatter,
Glow, Smudge, Erase. B-06 must stay fast with that many (search, favourites, recents, lazy previews).
New stamp/pattern art is generated procedurally or CC0 with credits (`docs/credits.md`).

## Order and rationale
B-01 → B-02 first: together they fix "too much ink" for every brush, the Pen included (a low-flow Pen
gives a lighter, more controllable line). B-03 to B-05 add the variety. B-06 makes it usable. Wet
media wait for the GPU renderer rather than shipping slow.

## Risks
- **Latency:** dab rendering costs more than segments. Mitigations: a dab budget per frame, cached
  tip bitmaps per size bucket, and incremental overlay deltas (already in place). Measure on the S26
  Ultra after B-01 before going further.
- **Memory:** tip and grain textures are kept small (≤ 256 px), shared and created lazily.
- **Existing drawings:** unaffected. Strokes are baked into layer pixels, and the old brushes stay
  as presets.

## Tests (every behaviour change)
Domain: spacing, flow accumulation, dynamics curves, taper, deterministic jitter.
Robolectric pixel tests: build-up from repeated passes, grain fixed to the canvas, taper widths,
eraser presets. Device: latency vs Samsung Notes stays a pass, and a feel check per preset set.
