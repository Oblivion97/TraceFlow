---
description: Run only the tester agent on a task or area (e.g. /test P1-04 or /test layers)
argument-hint: <task-id or area>
---

Call the `tester` subagent for **$ARGUMENTS**, following `.claude/agents/tester.md`.
If $ARGUMENTS is a task id, test it against that task's acceptance criteria.
If it is an area name (for example "layers", "export", "undo"), write a regression test plan for
that area, add missing tests, run them, and report in `docs/qa/area-$ARGUMENTS.md`.
Reply with the Result line, bugs found and the report path.
