# Fix — false "Save failed" during autosave (2026-12-16)

**What:** Autosave sometimes showed "Save failed" on the S26 Ultra.
**Why:** Every edit restarted the autosave countdown by cancelling the previous autosave job. If that
job was already writing a large drawing, the cancellation interrupted the write and was reported as
a failure. No work was lost: the partial temp file was discarded and the last good save kept.
**How:** New `Autosaver`. An edit restarts only the countdown; a save that has started always runs to
completion (`NonCancellable`). Cancellation is no longer reported as an error. Real save errors are
now logged (`EditorViewModel` tag) and the message says the last saved version is safe.
**Verify:** `AutosaverTest` (an edit during a save doesn't cancel it; quick edits debounce to one
save; a pending countdown can be dropped). On device: draw continuously on a large multi-layer
drawing for a few minutes; no "Save failed".
