# CLI Reference

Common ntexup commands, executed through the Nuts launcher.

## Invocation

```bash
nuts ntexup <command> [options]
```

`nuts -y` auto-confirms prompts (useful in scripts/containers).

## Commands

| Command | Description |
|---------|-------------|
| `new` | Create a new project from a template |
| `show` (alias `open`) | Render a document/folder in the Swing viewer |
| `html` | Render a document/folder to HTML in the browser |
| `documentation` | Render the bundled documentation deck |
| `documentation-pdf` | Generate the bundled documentation deck to PDF/images |
| `reopen` | Re-open the last viewed project in the viewer |
| `build-repo` | Build a local template repository |
| `list-templates` | List available templates |
| `bundle` | Vendor assets/includes **in place**; versioned remote themes kept |
| `normalize` (alias `vendor`) | Vendor themes/assets/includes **in place** |
| `portable` | Verify that every resource lives inside the project (exit 1 otherwise) |
| `pdf` | Render to PDF |
| `image` | Render to a set of images (PNG per page by default, or N-up sheets) |
| `check` | Render every page in memory to surface errors; writes nothing |
| `zip` | Raw source archive, nothing rewritten |
| `ntxb` | Source archive: assets vendored, versioned remote themes kept |
| `ntxn` | Source archive: every external resource vendored |
| `dump` | Dump the parsed document model to the console |
| `install-editor-syntax` | Install syntax highlighting for editors |
| `--gui` | Force GUI mode |
| `--help` | Show help |

With no command at all, ntexup opens the viewer on the source (the current directory by default).

## Source and chained renders

One command renders **one source**, given with `-i` (alias `--input`, `--source`): a `.ntx` file,
a project folder or a git url. Without `-i`, the source is the current directory.
`-i` may appear anywhere on the line, and only once.

Every bare word is a command, so the rendering and source-archive commands (`show`, `html`, `pdf`, `image`,
`html-folder`, `html-standalone`, `ntxp`, `check`, `dump`, `zip`, `ntxb`, `ntxn`) chain:
each one adds a target.

```bash
nuts ntexup -i deck.ntx show pdf -o dist/deck.pdf        # viewer + pdf
nuts ntexup -i deck.ntx -o dist/ pdf image --dpi=96 -o dist/png/ html-standalone
nuts ntexup pdf show                                     # both on the current directory
```

- **Outputs go under `target/` by default.** `pdf`, `image`, `html`, `ntxp`, `zip`, `ntxb`, `ntxn` and `dump` never write into the sources unless you pass `-o` (use `-o ./` for the current folder).
- **Options keep their value until redefined.** A target takes the options as they stand when
  the next command starts (or the line ends): options written after a command configure it *and*
  the targets after it. In the second line above, `pdf` writes `dist/deck.pdf`, `image` writes
  96 dpi pages into `dist/png/`, and `html-standalone` inherits both (`dist/png/deck.html`).
- An empty value resets an option to its default: `--dpi=`, `--pages=`, `-o=`.
- `-o` ending with `/` sets a folder that every following target writes into, each under its own
  name (`deck.pdf`, `deck.html`, `deck.ntxp`, `deck/`). `-o dist/deck.pdf` names the file of the
  current target only; its folder (`dist/`) is kept for the following ones.
- A dpi inherited from an earlier target does not turn a pdf raster: only `--pdf-raster`
  (or `--pdf-mode=raster`) or a `--dpi` written for that pdf does.
- Format specific options (`--html-width`, `--pdf-mode`, `--format`, `--page-labels`, ...) apply to
  the targets that understand them ; ntexup warns when no target uses one.
- The document is compiled once for all targets ; two targets writing the same file fail before
  anything is rendered.
- `show` starts first and does not block ; the other targets run in command line order. When the
  viewer is open, errors are reported but do not end the process (that would close the viewer).
  Without a display, the other targets still run and the command exits with code 1.
- An unknown word is an error with a suggestion (`unknown command 'poen' ; did you mean 'open' ?`).
  A positional source (`ntexup show deck.ntx`) still works but is deprecated: use `-i`.

## `new`

```bash
nuts ntexup new -t=classic:medium
nuts ntexup new --template=classic
nuts ntexup new myproject -t=classic:small show pdf -o dist/
nuts ntexup new --template=classic --documentation
```

Supported `-t/--template` values — a **template** name optionally followed by a **layout** (the project file structure: `small` = single file, `medium` = sections as files, `large` = sections as subfolders):

- `lucid:small`, `lucid:medium`, `lucid:large`
- `classic:small`, `classic:medium`, `classic:large`
- `ibtihel:small`, `ibtihel:medium`, `ibtihel:large`
- `eniso:small`, `eniso:medium`, `eniso:large`
- `meridian:small`, `meridian:medium`, `meridian:large`
- a bare template name (e.g. `classic`) resolves to the recommended layout (`classic:medium`)
- a `-` is accepted as an alias separator (`classic-medium` = `classic:medium`); a plain number or `#number` picks by index in `list-templates`; a path (any value with `/` or `\`) is used verbatim

**What `new` does:** creates a new project folder (the current directory, or the given path) from the template. Rendering commands written after it (`show`, `pdf`, `image`, ...) apply to the new project, with the usual options:

- `new myproject show` — open the newly created project in the viewer
- `new myproject pdf -o dist/` — render it to `dist/myproject.pdf`
- `--documentation` — also open the ntexup documentation deck in the viewer
- `--documentation-pdf[=<out>]` — render the documentation deck to PDF

`--show` and `--pdf[=<out>]` still work but are deprecated: use `show` and `pdf -o <out>`.

So `nuts ntexup new -t=classic show --documentation` creates `./main.ntx` (plus `pages/`), then opens two viewer windows: the new project and the documentation deck.

## `show`

```bash
nuts ntexup show                       # current folder
nuts ntexup show -i path/to/project
nuts ntexup show -i slides.ntx         # single file
```

Opens the live rendering viewer that refreshes on file change.

## `html`

```bash
nuts ntexup html                  # current folder, written to target/html
nuts ntexup html -i path/to/slides.ntx -o out/
```

## `documentation`

```bash
nuts ntexup documentation
```

Shows the full documentation slides prepared by the project authors.

## `documentation-pdf`

```bash
nuts ntexup documentation-pdf -o out.pdf
```

Generates the documentation deck (same options as `pdf`/`image`).

## `reopen`

```bash
nuts ntexup reopen
```

Re-opens the most recently viewed project in the viewer.

## `build-repo`

```bash
nuts ntexup build-repo path/to/templates
```

Builds a local template repository from a folder of templates. It writes a
compact `ntexup-repository.tson` table (name, version, binaries, layouts,
recommended), one derived `ntexup-repository-<binaryVersion>.tson` per
referenced binary version, and one `ntexup-theme.tson` per theme version,
discovering layouts from the `templates/` folders.

It also renders thumbnails for every theme version, so a reader can see what a
theme looks like before using it:

| File | Content |
|---|---|
| `<theme>/<version>/thumbnails/cover.png` | the first page |
| `<theme>/<version>/thumbnails/overview.png` | the first four pages, 2x2 |

Thumbnails are rendered from a preview deck (`vars.ntx` + `pages/`):
`<theme>/<version>/preview/` when the theme ships one, otherwise the shared
`<repository>/preview/`, otherwise the theme's recommended template layout.
A theme that fails to render is reported as a warning and does not fail the
build. Pass `--no-thumbnails` to only rebuild the index files.

## `portable`

```bash
nuts ntexup portable .
nuts ntexup portable . --strict
```

Loads and renders every page, then reports resources that live outside the
project folder: remote `github://`/`http(s)` references, absolute paths,
external theme repositories, and includes that resolve outside the project.
Exits with code **1** when the deck is not portable.

## Source archives: `zip`, `ntxb`, `ntxn`

These three commands produce a deterministic zip of the project sources (`.git`,
the top-level `target/` and the archive being written are excluded). They work
standalone or chained with the rendering commands:

```bash
nuts ntexup zip .                    # raw source archive -> ./name.zip
nuts ntexup zip . -o dist/src.zip

nuts ntexup ntxb .                   # target/name.ntxb archive
nuts ntexup ntxb . -o dist/          # dist/name.ntxb
nuts ntexup ntxb . -o dist/src.ntxb

nuts ntexup ntxn .                   # target/name.ntxn archive
nuts ntexup ntxn . -o dist/src.ntxn

# all three archives in one pass, source untouched
nuts ntexup -i . -o dist/ zip ntxb ntxn
```

Like `pdf`, `zip`/`ntxb`/`ntxn` **always write an output and never change the
source**. To transform the project itself, use the explicit verbs:

```bash
nuts ntexup bundle .                 # bundle in place (versioned remote themes kept)
nuts ntexup normalize .              # normalize in place (themes vendored)
nuts ntexup vendor .                 # alias of normalize
nuts ntexup bundle . -o dist/        # transform into a copy instead
```

| mode | assets / images / includes | themes | extension |
|------|----------------------------|--------|-----------|
| `zip` | untouched | untouched | `.zip` |
| `ntxb` (bundle) | vendored | versioned remote themes kept; local/absolute/unversioned themes copied to `./themes` | `.ntxb` |
| `ntxn` (normalized) | vendored | vendored | `.ntxn` |

`zip`/`ntxb`/`ntxn` are output verbs: standalone or chained, they always write
an archive and never edit the source, exactly like `pdf`. No `-o` means
`target/<name>.<ext>`; a folder `-o` writes `<dir>/<name>.<ext>`.

The in-place transforms are the separate verbs `bundle` (keep versioned remote
themes) and `normalize`/`vendor` (vendor everything). With no `-o` they edit the
project; with an `-o` folder they write a copy; with an archive name they write
an archive.

**Mutation is decided by the verb, not by `-o`.** `ntxb`/`ntxn`/`zip` never
modify the source. Only `bundle`/`normalize` without `-o` do, and that is the
only way to request an in-place transform.

`--dry` prints what would be copied/rewritten without touching anything. Put it
**after** `ntexup` (`nuts ntexup --dry ...`); before `ntexup`, Nuts only prints
the command line and never runs the transform.

Bundle vs normalize, on a theme resolved from a local or absolute path: `ntxb`
copies it to `themes/<name>/v<version>/theme` and rewrites the include/theme
declaration; `ntxn` vendors every external resource. A versioned theme coming
from a remote repository is left as declared by `ntxb` (the version is expected
to resolve to the same theme later). Imports are canonicalized to their full
NId in both modes.

## `bundle` / `normalize` (in-place transforms)

```bash
nuts ntexup bundle .                 # bundle in place (versioned themes kept)
nuts ntexup normalize .              # normalize in place (everything vendored)
nuts ntexup normalize . -o dist/     # normalized copy
nuts ntexup normalize . -o dist.ntxn # normalized archive
nuts ntexup normalize . --force      # overwrite a non-empty output
```

These are the only commands that edit the project by default; `vendor` is an
alias of `normalize`. The operation is idempotent (a second run is a no-op,
apart from canonicalizing `import(...)` ids inside a newly vendored theme on the
first repeat).

## `pdf` / `html` / `image`

```bash
nuts ntexup pdf -o out.pdf             # vector PDF (default)
nuts ntexup pdf -o out.pdf --pdf-mode=raster --dpi=150
nuts ntexup image -o target/img/        # render every page to an image
nuts ntexup image -o page.png --pages=2-5     # render a page range
nuts ntexup -i slides.ntx pdf -o out.pdf --page-size=a4
```

Common options:

| Option | Effect |
|--------|--------|
| `-i` / `--input <src>` | The source: file, project folder or git url (default: current folder) |
| `-o` / `--output <out>` | Output file (or folder if it ends with `/`, kept for the following targets); default is `target/` |
| `-p` / `--pages <range>` | Page range, e.g. `2-5`, `3,5,8-10`, `all` |
| `--dpi <n>` | Image resolution; for PDF, raster resolution (a positive value selects raster mode unless `--pdf-mode` is explicit) |
| `--pdf-mode <vector\|raster>` | PDF encoding (default `vector`); aliases `native` and `image` |
| `--pdf-vector` / `--pdf-raster` | Select the PDF encoding explicitly |
| `--type` / `--format <fmt>` | Image format (png, jpg, ...) |
| `--size <WxH>` | Page size in pixels |
| `--page-size <name>` | Named page size: `a0..a6`, `letter`, `legal`, `ledger`, `executive`, `folio`, `statement` |
| `--page-width` / `--page-height <n>` | Page size per dimension |
| `--grid <colsxrows>` | Pages per output sheet: N-up pdf sheets, or `sheet-NN.png` images |
| `--page-labels` | (image) caption each page with `page N · file.ntx` (the file that produced it) |
| `--strict` | Exit 1 on warnings too (default: only on errors) |
| `--diagnostics <file>` | Write the error/warning report as json |
| `--dry` | For `zip`/`ntxb`/`ntxn` and in-place transforms, print what would change and write nothing (place it after `ntexup`) |
| `--margin[-top|bottom|left|right] <n>` | Page margins |
| `--landscape` / `--portrait` | Page orientation |
| `--show-page-number` | Draw page numbers |
| `--var-<name>=<value>` | Define a document variable as if the document began with `name = value`: the document's own `name = ...` replaces it, `name := ...` keeps it. The value is read as TSON (`1.0mm`, `3`, `"a b"`, `red`); anything else is taken as a plain string |
| `--dump` | Write the rendered primitives (`.tson`) instead of this target |

Global options (any command): `--git-provider=<jgit|system>` and `--prefer-system-git`

- `jgit` (**default**) — clone/pull `github://` includes with the embedded JGit implementation; no system `git` required.
- `system` — prefer the native `git` executable; falls back to JGit with a warning when `git` is not installed.

The same preference can be set without the flag via the `ntexup.git.provider` system property or the `NTEXUP_GIT_PROVIDER` environment variable.

## `check`

```bash
nuts ntexup check                      # validate every page, write nothing
nuts ntexup check --strict --diagnostics=target/diag.json
```

Renders every page in memory at low resolution (so render-time errors are caught too,
not only syntax errors) and reports. Same `--pages`, `--strict` and `--diagnostics` options
as `pdf`/`image`.

## Diagnostics and exit code

`pdf`, `image`, `html-*`, `ntxp`, `zip`, `ntxb`, `ntxn` and `check` end with a summary:

```
ntexup: 2 error(s), 0 warning(s)
  error   [main.ntx] syntax error : missing rbrace, in page{ul{¶ a ¶ b } }...
```

and exit with code **1 when errors were logged** (with `--strict`, also when warnings were),
unless the viewer was opened by the same command. One summary covers every target.
The engine keeps rendering after most errors, so the output file may exist even when the
command fails. `--diagnostics=FILE` writes the same report as json:

```json
{"status": "errors", "errorCount": 2, "warningCount": 0, "outputs": [],
 "diagnostics": [{"level": "error", "source": "main.ntx", "message": "..."}]}
```

## Images for review (N-up sheets)

```bash
nuts ntexup image --grid=4x2 --page-labels -o target/review/   # sheet-01.png = pages 1-8
```

Lays pages out 4 per row, 2 rows per image, each captioned with its page number and source
file. Sheets are capped at 2400px wide unless `--dpi` is given. With `--page-labels` alone
(no grid) each page image gets its caption.

## `dump`

```bash
nuts ntexup dump                       # dump the engine (extensions, services)
nuts ntexup pdf --dump -o out/         # write the rendered primitives of the source as out/<name>.tson
```

Alone, `dump` prints the engine. Within a target (`pdf --dump`, `dump` right after a rendering
command), it replaces that target's output by its rendered primitives (useful for debugging).

## `install-editor-syntax`

```bash
nuts ntexup install-editor-syntax=all
nuts ntexup install-editor-syntax=vim
nuts ntexup install-editor-syntax=vscode,jedit
nuts ntexup install-editor-syntax all
```

> Note: this is a **subcommand**, the old `--install-syntax=` option no longer
> exists.

Supported editors: `vim`, `kate`, `intellij`, `gedit`, `vscode`, `jedit`,
`notepad-plus-plus` (`all` installs every family).

Editor support files live under the main project at
`documentation/integration/ntx-support/<editor>/`.

## Environment Variables

| Variable | Effect |
|----------|--------|
| `NUTS_CONTAINER_VERBOSE=1` | verbose bootstrap output in container |

## Exit Codes

0 = success; 1 = errors were logged (or warnings, with `--strict`), see *Diagnostics and exit code*. First-run messages (template repository clones, caches) are informational and do not affect the exit status.

## Global Nuts options

See `nuts --help`. Useful ones:

- `-y` — assume yes
- `-c` — clean
- `--verbose` — verbose output

## Developer / Test Notes

The repo includes `test-commands.md` and `todo.md` with maintainer scratch notes (not user documentation).
