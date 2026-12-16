# Plan — Brainstorming panel (live share to a browser on the same network)

Owner request (2026-12-17): "I need an option where I use the phone like a Wacom art board, which gives
a link so I can view the drawing or writing in a browser. It has to be on the same network. The option
is called a **Brainstorming panel** and it shows on the main page." Comes after Google Drive (Phase 5),
before on-device AI (Phase 6 stays last).

## What it is
- A **Brainstorming** card on the main page (gallery), beside "Trace a photo" and "New canvas".
- It opens a drawing surface made for thinking out loud: writing, diagrams, quick sketches. The same
  canvas, brushes and S Pen feel as the editor.
- A **Share** button starts a live session and shows a **link and a QR code**
  (e.g. `http://192.168.0.24:8642/s/k7f3…`). Any browser on the same Wi-Fi opens it (laptop, TV,
  projector PC, another phone) and sees the drawing appear **live as it is drawn**, with no app or
  account needed.
- The phone is the drawing tablet, and the big screen is the display, like a Wacom with a screen
  elsewhere. **View only:** the browser watches and can't draw.

## How it works (no cloud, no backend)
- The phone runs a small **local web server** only while a session is shared (a foreground service with
  a "Sharing — Stop" notification). It serves one self-contained viewer page (HTML + JS, no CDN, works
  without internet) and a **WebSocket** for live updates.
- **Live strokes, not video:** the in-progress stroke is streamed as points plus brush settings, so the
  browser draws it with the same look and almost no delay; committed strokes are sent as changed tiles.
  A browser that joins late gets a snapshot first, then the live stream. Undo, clear, layer visibility
  and page changes are mirrored.
- Same network only: the server listens on the Wi-Fi address and refuses other networks. It stops on its
  own when Wi-Fi drops, the session ends or the app is closed.
- This doesn't break the "Google Drive is the only cloud, no backend server" rule: nothing leaves the
  local network and no TraceFlow server exists anywhere.

## Privacy and safety
- Each session has a long random **token** in the link. An optional **4-digit PIN** is asked in the browser.
- **Read-only** protocol: the browser can't send drawing data, files or commands.
- Viewer count shown on the phone ("2 watching"); **Stop sharing** ends every connection at once.
- No analytics, no logs leave the phone, and the token is never reused after a session.
- Reference layers stay hidden from viewers by default, the same rule as export.

## Tasks (Phase 5B)
| Task | What | Done when |
|---|---|---|
| **BR-01 Brainstorming panel** | Card on the main page; a whiteboard-style drawing surface (white/dark/grid/lined paper, pages) reusing the editor's canvas and brushes; saved like any project. | Opens from the gallery in one tap; work saves and reopens; the reference layer workflow still works. |
| **BR-02 Local share server** | Embedded HTTP + WebSocket server in a foreground service; Wi-Fi address only; random token per session; start/stop; auto-stop on Wi-Fi loss. | JVM tests: token check, refuses wrong token, stops cleanly, frees the port; no traffic when not sharing. |
| **BR-03 Browser viewer** | One self-contained page: live canvas, fit/zoom/pan, "follow the phone's view", full-screen, dark/light, reconnects automatically. Works in Chrome, Edge, Firefox and Safari. | Opens with no internet; a late joiner sees the full drawing; reconnect resumes. |
| **BR-04 Live stroke streaming** | In-progress stroke points + brush settings streamed live; committed tiles; undo/clear/page/layer-visibility mirrored; backpressure for slow viewers. | Viewer matches the phone's pixels after each stroke (pixel test); drawing latency on the phone unchanged with 3 viewers. |
| **BR-05 Share sheet** | Link + QR code, copy link, optional PIN, viewer count, Stop sharing; clear message when not on Wi-Fi. | Share and stop in 2 taps; the QR opens the viewer. |
| **BR-06 Presenter extras** | Pen hover shown as a pointer dot in the browser (laser pointer); page thumbnails; viewer can save the current page as PNG. | Pointer follows the S Pen while hovering; saved PNG matches the page. |

Order: BR-01 → BR-02 → BR-03 + BR-04 together → BR-05 → BR-06.

## Risks
- **Android local-network permission:** newer Android versions restrict local network access per app. Ask
  for it at "Share" with a plain explanation; if refused, say so and don't start.
- **Networks that block devices from seeing each other** (guest/office Wi-Fi, "client isolation"): the link
  won't open. Detect a viewer that never connects and suggest a phone hotspot instead.
- **Battery and heat** while sharing: stream only changes, stop when no one is watching for a while.
- **Latency:** streaming must never block the main thread or the low-latency ink overlay; encode on a
  background thread from snapshot copies only (Architecture rule 4).

## Later (not in this phase)
- Phone as an **input device for a computer** (drawing into desktop apps, as a real Wacom does) needs a
  driver or companion app on the computer. That's a separate project, if wanted.
- Two-way collaboration (viewers drawing too).
