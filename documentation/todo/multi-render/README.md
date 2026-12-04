# Task: multiple renders in one `ntexup` invocation (PDF + screen, etc.)

## Goal

Allow one command line to run several independent render jobs on the same document, e.g.

```bash
nuts ntexup show . pdf . -o dist/deck.pdf
nuts ntexup pdf . -o deck.pdf image . -o pages/ --dpi=150
nuts ntexup show . check . --strict
nuts ntexup pdf . -o deck.pdf pdf . -o deck-raster.pdf --pdf-raster
```

Each subcommand stays exactly the option set it has today; what changes is that a
subcommand no longer ends the command line, and more than one `generate` job can
coexist. Existing invocations must behave identically.

## Why it does not work today

Two independent blockers, both in `core/ntexup-desktop`:

1. **Parsing stops at the first subcommand.** Every sub-parser
   (`continueParsingShow`, `continueParsingGeneratePdf`, …) loops
   `while (!cmdLine.isEmpty())` and its fallback `whenNonOption().asArg(...)` adds
   the token as a *path*. So `show . pdf` records a document path literally named
   `pdf`, and `pdf . -o x.pdf show .` never sees `show` as a command.
   See `cmdline/NTexupOptionsParser.java`.
2. **One job per action type.** `Options.actionOptions` is already a `List`, but
   `NTexupOptionsProcessor.process` collapses it with
   `Collectors.toMap(x -> x.action, x -> x, (v1, v2) -> v2, …)`, i.e. **last wins**;
   and the parser calls `getOrCreate(GenerateActionOptions.class)`, so a second
   `pdf` overwrites the first one's `-o`, `--pdf-mode`, … rather than adding a job.
   The dispatcher also switches on `Action`, so `SHOW_FRAME`/`SHOW_DOCUMENT`/`GENERATE`
   are each executed at most once.

Nothing in the engine needs to change: renderers are cheap to instantiate and
`NTxCompiledDocument` is reusable across renderers, so running several
`NTxDocumentStreamRenderer`s over one compiled document is already legal
(the viewer's own export dialog does PDF + image from one document).

## Target model

**A job = (action kind, its own targets, its own renderer options).**

`Options.actionOptions` becomes an ordered list of jobs; the existing option DTOs
are reused unchanged as the per-job config (`GenerateActionOptions`,
`ShowActionOptions`, `ShowFrameActionOptions`, …). No new DTOs are required for the
MVP; only the *container semantics* change.

### 1. Parser: subcommand boundaries

- Introduce one source of truth for keywords, e.g.
  `NTexupOptionsParser.SUBCOMMANDS = {show, open, html, pdf, image, html-folder,
  html-standalone, check, ntxp, dump, documentation, documentation-pdf, new,
  list-templates, normalize, portable, build-repo, reopen, install-editor-syntax}`.
- Add a boundary test used by every sub-parser:
  `atSubCommand(cmdLine)` = next token is non-option **and** equals a keyword
  (case-insensitive). Sub-parsers loop `while (!cmdLine.isEmpty() && !atSubCommand(cmdLine))`
  and return without consuming the boundary token.
- The top-level loop then continues and dispatches the next subcommand.
- **Path vs keyword ambiguity** keeps today's rule: a bare word is a command when it
  is a keyword, otherwise a path only when it contains `/`, a `\`, or starts with
  `./` / `../` (existing `whenArg` fallback). Document that a folder literally named
  `pdf` is addressed as `./pdf`.
- Support `--` as an explicit "everything after this is a path" terminator.
- Global options (`--git-provider`, `--prefer-system-git`, `--var-*`) stay global:
  accepted inside any job and applied to the whole run. Document that `--var-*` is
  not per-job in the MVP (a later `--job-<n>-var-*` can be added if needed).

### 2. Options: append instead of merge

Replace `getOrCreate` *for job-creating subcommands* with an explicit
"start a new job" call, e.g. `Options.push(GenerateActionOptions::new)` returning
the new instance, and `Options.current(Class)` for options that belong to the job
being parsed. `getOrCreate` stays for real singletons (`DumpDocumentOptions`,
`ShowFrameActionOptions`, `EditorActionOptions`).

Result: `pdf . -o a.pdf pdf . -o b.pdf --pdf-raster` yields two generate jobs with
independent outputs and modes.

**Sticky target (ergonomics, recommended):** a job that lists no target inherits
the most recent target seen in an earlier job, falling back to the user directory.
That is what makes `show . pdf -o out.pdf` read naturally. Keep the inheritance
explicit in the help text, and give each job its own target list once parsed.

### 3. Processor: run jobs in command-line order

- Delete the `toMap` collapse; iterate `options.actionOptions` in order.
- Singleton actions keep their "run once" guard (`visitedOptions`).
- **Viewer jobs are non-blocking.** `runActionOpenInViewer` builds a
  `ScreenDocumentRenderer` and calls `openDocument(renderer.renderPath(path))`;
  `renderPath` → `renderSupplier` constructs a `DocumentView`, which owns its own
  `JFrame` and calls `reloadDocumentAsync()`, so the call returns immediately and a
  following stream job is unaffected.
  Note `runActionShowFrame` currently never calls `displayFrame()` (`if (false)`);
  `show` is visible only through that per-document window. The one thing to verify
  in implementation is lifetime: `MainFrame.tryEffectiveExit()` / `effectiveExit()`
  dispose every `Window` when no documents are open, so a show job must not be
  considered "done" (closing its window) before the remaining jobs finish.
- **Stream jobs run sequentially on the calling thread**, in CLI order, so
  diagnostics and exit codes stay deterministic and identical to today's
  single-job behaviour.
- **Pre-flight output conflict check:** resolve every job's output path(s) before
  rendering and fail fast (exit 1, no partial output) when two jobs target the same
  file. Directory targets may repeat; timer/zip targets may not.
- **Headless handling:** if `GraphicsEnvironment.isHeadless()` and a viewer job was
  requested, run all stream jobs first, then fail with a clear message ("the screen
  viewer needs a display; PDF/image jobs were completed") instead of dying inside
  AWT. Ordering note: run stream jobs before the viewer job in headless mode only;
  with a display keep strict CLI order.
- **Diagnostics per job:** today `runActionGenerate` attaches one
  `NTxDiagnosticsCollector` to the engine for the whole run. With several generate
  jobs, give each job its own collector (same `addLog`/`removeLog` bracket), print
  one summary block per job prefixed by its target, and write `--diagnostics=FILE`
  per job — disambiguate a repeated `--diagnostics` by appending
  `-<n>` or by nesting under a job index. Final exit code = worst of all jobs
  (1 if any job failed or, with `--strict`, warned).

### 4. Reuse compiled documents (optional, after it works)

Sequential jobs on the same target currently re-load and re-parse the document per
job. A small per-run cache keyed by normalized path + variables
(`NTxCompiledDocument`) makes `pdf` + `image` + `check` over one folder pay for
parsing once. Pages are lazy, so a viewer job opening the same document must not
share the cached instance (screen renderer holds its own view state) — key the
cache on (path, vars, print/live mode). Treat this as a follow-up, not a
prerequisite: measure first.

## Suggested syntax recap

```bash
# viewer plus PDF of the same deck
nuts ntexup show . pdf -o dist/deck.pdf

# several export variants in one pass
nuts ntexup pdf . -o deck.pdf pdf . -o deck-raster.pdf --pdf-raster image . -o pages/

# validate while a viewer stays open
nuts ntexup show . check . --strict --diagnostics=target/diag.json
```

## Out of scope

- Parallel job execution (jobs share one `NTxEngine`; keep sequential).
- Per-job variables/theme overrides.
- A "watch and re-render" mode (a viewer job is already live-refreshing; a second,
  file-watching export job is a different feature).

## Implementation steps

1. `Options`: add `push`/`current` job helpers; keep `actionOptions` ordered.
2. `NTexupOptionsParser`: keyword set + `atSubCommand` boundary + `--` terminator;
   refactor every `continueParsingX` loop to stop at a boundary; call `push` for
   `pdf`/`image`/`html-*`/`check`/`ntxp`/`dump`-as-job and for viewer jobs.
3. `NTexupOptionsProcessor`: ordered iteration, no `toMap`; per-job diagnostics;
   conflict pre-flight; headless guard.
4. Docs: `documentation/user-guide/25-cli-reference.md` (new "several renders in one
   run" section, ambiguity and `--` rules) and `23-rendering-output.md` (short note).
5. Verification: parser cases (`show . pdf -o x`, `pdf . pdf . -o a.pdf`,
   `show pdf` → path, `show ./pdf`, `--` terminator, option belonging to the wrong
   job), plus real renders: `show .` + `pdf` in one run on `ntexup-doc-slides`
   (compare the PDF against a standalone `pdf` run), `check . --strict` exit codes
   with and without `--strict`, and a headless run (no `DISPLAY`) asserting the
   stream job still produced its file and the exit message names the display problem.
