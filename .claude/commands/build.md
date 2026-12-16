---
description: Build one task end to end with the engineer and tester agents (e.g. /build P1-04)
argument-hint: <task-id>
---

Run task **$ARGUMENTS** from `docs/TASKS.md` through the TraceFlow agent loop.

1. Find task $ARGUMENTS in `docs/TASKS.md`. If it is missing or already ticked, stop and say so.
   If it depends on an unticked task, stop and name the dependency.
2. Call the `engineer` subagent with: the task id, its full text and acceptance criteria, and the
   instruction to follow `.claude/agents/engineer.md`.
3. When the engineer finishes, call the `tester` subagent with: the task id, the acceptance
   criteria and the instruction to follow `.claude/agents/tester.md`. Do not pass the engineer's
   change note; the tester judges the code against the criteria on its own.
4. If the tester reports FAIL, send the report path back to the `engineer` to fix, then re-run the
   `tester`. Stop after 3 rounds and summarise what is still failing.
5. On PASS: tick the task in `docs/TASKS.md` and reply with
   - what was built (2–3 lines)
   - test counts
   - the "Device checks" list from the QA report for me to run on my S26 Ultra
   - a suggested commit message (conventional commits, e.g. `feat(layers): merge down`).
Do not commit or push; I do that after testing on the phone.
