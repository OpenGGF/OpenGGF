# Archived engineering records

`docs/archive/2026/` holds historical plans, audits, research notes and
validation records moved out of `docs/architecture/`. Each file is a rename
only: the text is the text it had in the active tree, and `git log --follow`
still reaches that history.

These records are frozen. They describe the commits and disassembly pins they
were written against, and they are not current contributor guidance.

- `tools/disasm/disasm_citations.py` skips `docs/archive/` in `check`,
  `check-staged`, `repair` and `remap`. A citation inside an archived file
  stays at the line numbers it was written with.
- `TestLiveDocumentationLinksGuard` does not walk `docs/archive/` as a link
  source. Links from the live documentation trees are still checked, so a
  live document has to name a path that exists.

Nothing currently cited belongs here. Current architecture references stay in
the top-level `docs/architecture/*.md` files. Active designs stay in
`docs/architecture/designs/`. Level validation matrices stay in
`docs/architecture/validation/levels/`. The S3K zone research catalogue stays
in `docs/architecture/research/s3k-zones/`. A dated note that source, tests,
tools, skills or a live document still names stays in `docs/architecture/`
as well.

The folders mirror the old categories: `plans/`, `validation/`, `audits/`
and `research/`.
