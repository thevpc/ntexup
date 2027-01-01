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
| `show` (aliases `open`, `play`) | Open a source deck in the live viewer or play a compiled `.ntxp` archive |
| `ntxp` | Export a deck as a portable playback archive |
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

## Playback

```bash
nuts ntexup -i . ntxp -o target/deck.ntxp
nuts ntexup play target/deck.ntxp
```

`play`, `show`, and `open` select the viewer from the input. A local `.ntxp`
file opens directly in the desktop player, with its images and animation timing
included. A source file or project opens in the live viewer. You can also use
`nuts ntexup -i target/deck.ntxp show`. Playback requires a graphical display.

Use **Space** or **Right** to advance, **Left** to go back, **Home** and **End**
to jump to the first and last pages, **F11** to toggle fullscreen, and **Esc**
to leave fullscreen.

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
nuts ntexup check --check-layout --pages=1-3
```

Renders every page in memory at low resolution (so render-time errors are caught too,
not only syntax errors) and reports. Same `--pages`, `--strict` and `--diagnostics` options
as `pdf`/`image`.

### Check how the content fits

`--check-layout` inspects the final render of each selected page. It uses 96 dpi
unless you specify `--dpi`. Ordinary `check` keeps the faster thumbnail render.
All measurements are in rendered pixels, with a one-pixel rounding tolerance.

- **Page edge** reports visible boxes crossing the slide boundary after rotation.
- **Text overflow** compares the laid-out lines with the space left after padding.
  A long word or one extra wrapped line can overflow a box that fits on the page.
- **Cell overflow** compares each child with its allocated grid, row, column or
  table cell. Coordinates are 1-based. Spans use the combined allocation.
- **Text overlap** identifies intersecting line boxes of visible siblings.
  It skips shapes behind text and `layout: none` overlays. A pair is reported
  once even when several lines intersect.

For example, an inherited caption can fit its width and still need more height.

```tson
styles {
    @caption { font-size: 19px; text-wrap: wrap }
    @small(caption) { size: (92px, 16px) }
}
page { text("A long caption for two lines", name: "caption", class: small) }
```

Run `nuts ntexup -i slides.ntx check --check-layout --strict --diagnostics=layout.json`.
Look for the page, component name or text excerpt, affected edges, and properties
such as `size` from `@small` and `font-size` from `@caption`. Use `--dump-styles` to
inspect the full cascade.

Every finding ends with a location block, in the text report and in the json:

```
page 2 rectangle 'wide' in part.ntx crosses page edge (x=300, y=160, width=480, height=80 px) [rectangle size inline]
  {path: page > rectangle[2] 'wide'; file: /deck/part.ntx:3; expected: (x=-1, y=-1, width=602, height=402 px); measured: (x=300, y=160, width=480, height=80 px)}
```

| Field (json `layout`) | Meaning |
|---|---|
| `kind` | `crosses-page-edge`, `text-overflow`, `cell-overflow` or `overlap` |
| `page` | page number, as numbered by `--pages` |
| `path`, `component`, `type`, `name` | where the component sits (`page > grid[1] > text 'label'`: type, 1-based position among siblings, name or text excerpt) |
| `file`, `line` | the file the component is written in (an included file or a library, not the main deck) and its line |
| `calledFrom` | for a component made by a reusable `@define`, the file that called it; `file` is where the definition is written |
| `expected`, `measured` | the box it should fit (the page, the text's content box, the grid cell) and the box it occupies, in pixels of the checked page (`x`, `y`, `width`, `height`) |
| `excess` | which edges are off and by how much, for example `30 px right` |
| `overlaps` | for `overlap`, the path of the other component |

`line` is a best effort: the parser keeps no positions, so the line is the only one in the file that
declares `name: "x"` for the component or contains its text literal. When the name or text appears on several
lines, or the component has neither, `line` is left out instead of guessing. Give components a `name` to get
exact lines. The json diagnostics entry keeps its `level`, `source` and `message` fields and adds
`layout` for these findings.

### Clipping, rotation, groups and padding

The check measures what the page shows, so geometry that changes the picture changes the report:

| Geometry | What the check does |
|---|---|
| **Declared crop** (`overflow: hidden`, `clip` or `fade`, with `overflow-margin`) on a group or any ancestor | Intentional. A child is judged by the part left after the crop, so a child that runs past the page edge only inside the cropped-away area is not reported. The crop box itself, and what stays visible of its children, still must fit the page. |
| **Declared crop on a text** | Intentional. A text that is cut at its own box by `overflow: hidden`, `clip` or `fade` is not reported as exceeding its content box. |
| **No crop declared** | The same geometry is an accident and is reported: the child past the page edge, the text wider than its box. |
| **Rotation, rotated groups** | Page-edge checks use the rotated extent (a 168 x 16 px bar turned by 30 degrees is measured as about 154 x 98 px). Text is measured in its own frame, so a rotation never creates or hides an overflow. |
| **Padding, nested padding** | A text sized to its slot is judged against the content box left after every level of padding. A text with no `size` grows to its ink and cannot overflow its own box. |

So to keep a deliberate bleed out of the report, declare the crop; to find an accidental cut-off, leave it
out. A `fade` crop extends past the box by its feather, so a faded box that touches the page edge still crosses it.

### Exporting reveal steps

A static output shows the finished page. `--steps` (pdf and image targets) exports a page that builds once per step instead, in presentation order: step 1 is what shows before any click, step *k* the state after the *k - 1*-th click, and the **last step is the finished page, identical to the default output**. Click groups that are skipped in the numbering (1 and 3) make no empty step; sequences from `reveal-children` count too. Pages that do not build are exported once, as before.

| Target | Names and labels |
|---|---|
| images, one per file | `page-03-step-02.png` (a page that does not build keeps `page-03.png`) |
| images, `--grid` / `--page-labels` | every step is a cell; captions read `page 3 - source - step 2/4` |
| pdf (vector) | one pdf page per step, labelled `slide 3 - step 2/4` at the bottom of the page |
| pdf (raster) | one page per step in order, without the drawn label |

The layout check (`check`) and the HTML bundle are not affected by the option; the bundle already ships every step.

### Annotated copies

`--ink <file>` (pdf and image targets) draws the marks of a saved presenter session onto the pages: slide *n* of the deck gets the marks of slide *n* of the session, at the same place on every page size, and on every step with `--steps`. Without it the export is clean. See *Presenting* in the rendering guide for how to draw and save marks.

### Motion

`--motion <full|reduced|instant>` (or the environment variable `NTEXUP_MOTION`) sets how much reveal motion the window and every HTML export of the run play. `reduced` replaces wipes and slides with a short fade and removes delays; `instant` jumps to the final state on each click. The clicks are the same in every mode. A deck can also declare `motion: reduced` (on the page or a component); the strictest of the settings applies.

`--locale <language>` (for example `ar`, `ar-MA`, `fr`; or the environment variable `NTEXUP_LOCALE`) sets the language of the run: `t()` and `tl()` messages and the text components generate. It is stronger than the deck's `locale` variable. `t()` and `tl()` read only the run and deck locale; a node's own `locale` affects how that node draws (digits, direction), not message lookup. Messages come from `messages.<language>.tson` next to the deck, falling back from `ar-MA` to `ar` to `en`; `check` warns about keys no bundle defines. `nuts ntexup pdf --locale=ar -i deck/` renders the same source in Arabic.

### Text overflow policies

The default is to draw text as written and report it when it leaves its box (`text overflow`). Two opt-in policies change what happens before the report; both can be set inline or on a class:

| Policy | Effect |
|---|---|
| `text-wrap: wrap` | breaks lines to the box width; growing height may then overflow |
| `text-fit: shrink` | reduces the font (all sizes in the text, including rich-text runs) until width and height fit the sized box, never below `min-font-size` (default 60 % of the font size) |

They combine: wrap first, then shrink until the wrapped lines fit the height. If the text cannot fit even at the minimum it is drawn at the minimum and the finding says so: `text-fit: shrink reduced it to 60 % of its size, the minimum (min-font-size), and it still does not fit`. Texts without `text-fit` are unchanged.

### Tolerances

The check ignores differences that are rounding, not layout. The tolerance is measured in rendered pixels and follows the page, so the same deck gives the same findings at 72 dpi, at 300 dpi and on a 4K canvas:

| Finding | Passes while the difference is at most |
|---|---|
| page edge, cell, overlap | the larger of 1 px and 0.2 % of the page's shorter side (1 px up to 500 px, 2.2 px at 1920 x 1080, 4.3 px at 3840 x 2160) |
| text outside its content box | the larger of that tolerance and 5 % of the height of its first line, so a label cut by a visible part of a line is always reported |

Authored sizes are percentages of the page, so a deck keeps its proportions whatever the resolution; only the pixel tolerance changes. A shape 0.1 % wider than the page passes at every size, 1 % wider is reported at every size.

### Overlaps and `allow-overlap`

Two kinds of overlap are reported, between components that sit in the same container:

- **Text against text:** the printed lines of two labels cover each other (as before).
- **Shape against shape:** two components (rectangles, images, diagrams...) whose boxes partly cover each other.
  A component that lies completely inside another is layering (a badge on a card), edges that only touch are fine,
  and connectors, which have no layout of their own, never count. Boxes are bounding boxes in the page frame, so
  two circles whose corners overlap diagonally are reported although the circles do not touch.

A deliberate overlay is declared with `allow-overlap`, on the component, on a class, or on a container:

```tson
styles { @highlight { allow-overlap } }
page {
    group(allow-overlap) {           // everything inside this group may overlap
        rectangle(name: "photo", size: (40, 30))
        rectangle(name: "caption-bar", position: (0, 25), size: (40, 10))
    }
    @highlight rectangle(name: "marker", ...)   // this one may overlap anything
}
```

The allowance covers the component and everything inside it; the nearest declaration wins, so
`allow-overlap: false` inside an allowed group turns the check back on for that subtree. It only silences overlaps:
page-edge, text and cell findings on the same components, and overlaps elsewhere on the page, are still reported.
Components in different containers are not compared with each other.

Intentional bleed or layered labels can trigger warnings. This is a geometry
check. It cannot decide whether a visual effect was intentional or measure
every glyph on a curved text path.

`--pages` keeps the original page numbers in the report. Unknown renderers and
other exceptions caught while painting are errors even when checking without
`--check-layout`. A file written by an export can still contain an incomplete page.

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

### Inspect the style cascade

The page’s `layout` array includes named and anonymous components when you
request styles. Give a component a `name` to find it quickly in the dump.

```bash
nuts ntexup -i slides.ntx pdf --dump-styles --pages=1 -o target/layout.tson
```

`--dump-styles` includes each placed node's winning properties next to its
bounds. Each entry contains a `name`, a `value`, the winning `origin` (inline,
a class definition, a selector, or a computed value), and the source file
when available. For an inherited class, the origin identifies the base class
that declared the property. Values are recorded after the cascade, before
conversion to device pixels. Renderer-specific fallback values may be absent.

Each entry also says where the winner comes from and what it beat:

| Field | Meaning |
|---|---|
| `kind` | `inline` (on the node), `class` (a class, including a base class), `rule` (a selector rule in a `styles` block) or `default` (built into the engine) |
| `scope` | `self` for inline values, otherwise the declaring node as `type` or `type:name`, or `default` |
| `overridden` | the other declarations that applied to this property, best first, each with its `value`, `origin`, `kind`, `scope` and `source` |

`overridden` is omitted when nothing competed. To see why a value is not what you expect, find the
property in the dump and read its `overridden` list: the entry you wanted is there with the rule that beat it.
The flag requires layout information and conflicts with `--dump-no-infos`.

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
