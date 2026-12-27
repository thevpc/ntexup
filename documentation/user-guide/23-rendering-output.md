# Rendering and Output

ntexup can render documents to multiple output formats.

## Output Formats

Generated files go under **`target/`** by default (`target/<name>.pdf`,
`target/<name>.ntxb`, `target/html/`, ...). Pass `-o` to write elsewhere; `-o ./`
writes beside the sources. In-place transforms (`bundle`/`normalize`) are the
only commands that edit the project, and they do so explicitly.

| Format | Renderer | Command |
|--------|----------|---------|
| On-screen (Swing) | `screen` | `nuts ntexup show <file>` |
| PDF | `pdf` | `nuts ntexup pdf ...` |
| HTML | `html` | `nuts ntexup html ...` |
| Web (browser) | `web` | `ntexup-viewer-backend` |
| Image (PNG, JPG, ...) | image renderer | `nuts ntexup image ...` |

## The Screen Viewer

### Show a Project

```bash
nuts ntexup show .
```

### Show a Single File

```bash
nuts ntexup show slides.ntx
```

### Viewer Features

- Live auto-refresh on file change
- Page navigation (arrow keys / mouse)
- Fullscreen
- Display source file and page index (HUD)

## PDF Generation

```bash
nuts ntexup pdf . -o output.pdf                    # vector PDF (default)
nuts ntexup pdf . -o output.pdf --pdf-mode=raster --dpi=150
```

PDF output is vector-based by default, preserving selectable text and scalable geometry.
Raster mode embeds page images instead, producing larger files with non-selectable text.

### PDF Options

| Option | Effect |
|--------|--------|
| `-o FILE` | output file |
| `--pdf-mode <vector\|raster>` | PDF encoding; aliases: `native` for vector, `image` for raster |
| `--pdf-vector` / `--pdf-raster` | Explicit PDF-mode flags |
| `--dpi <n>` | Raster PDF resolution; a positive value also selects raster mode unless `--pdf-mode` is set |
| `--page-size` | `A4`, `A3`, `LETTER`, ... |
| `--landscape` / `--portrait` | page orientation |
| `--margin` | page margins |
| `--grid` | pages per sheet (`colsxrows`) |

> PDF and image rendering work headless; the Swing viewer requires a display such as X11.

## HTML Generation

```bash
nuts ntexup html .           # writes pages into ./target/html (default)
nuts ntexup html path/to/slides.ntx
```

The HTML renderer:

- Emits `.html` files into the target directory (default `./target/html`)
- Embeds rendered page images
- Suitable for static hosting

## Image Outputs

Each page can be rendered to an image, either via the CLI, or programmatically:

```bash
nuts ntexup image . -o target/img       # one PNG per page
nuts ntexup image . -o pages.png -p 2-5 # only pages 2 to 5
nuts ntexup image . --grid=4x2 --page-labels -o target/review/   # 8 captioned pages per image
```

```java
BufferedImage img = engine.renderImage(compiledPage, config);
```

## Source Archives

Besides rendered output, ntexup can package the sources themselves:

| Command | Contents | Extension |
|---------|----------|-----------|
| `zip` | the project as-is, nothing rewritten | `.zip` |
| `ntxb` | external assets/images/includes vendored; versioned remote themes kept | `.ntxb` |
| `ntxn` | every external resource vendored, themes included | `.ntxn` |

```bash
nuts ntexup zip . -o dist/src.zip       # raw
nuts ntexup ntxb . -o dist/src.ntxb     # bundle (themes stay versioned)
nuts ntexup ntxn . -o dist/src.ntxn     # fully normalized
nuts ntexup -i . -o dist/ zip ntxb ntxn # all three in one pass
```

Archives are deterministic (sorted entries, fixed timestamps) and exclude
`.git`, the top-level `target/` folder and the archive itself. Like `pdf`,
`zip`/`ntxb`/`ntxn` never edit the source and default to `target/<name>.<ext>`.
To transform the project itself use the explicit `bundle` / `normalize` verbs;
`--dry` (after `ntexup`) previews them.

## Web Viewer (Experimental)

The `ntexup-viewer-backend` is a Spring Boot application exposing a REST API + Git service for browsing repositories of `.ntx` files.

- `RepositoryController` — serves document content/pages
- `GitService` — clones and updates github-hosted documents

There is also an Angular frontend module (`ntexup-viewer-frontend-ng`).

## Presenting: keys, marks and the presenter window

`F1` (or `?`) lists every key of the window; the list is the one the window binds. Everything can be done from the keyboard.

**Drawing on the slide.** `Ctrl+D` starts and stops drawing; the slide keeps its own clicks and navigation while you draw. Tools: `P` pen, `M` marker (wide and see-through), `L` line (hold Shift to snap to 45 degrees), `C` curve (drag a line, then drag the round handle at its middle to bend it), `E` eraser (drag across marks), `V` move (drag a mark). `1` to `6` choose a colour, `[` and `]` the width. `Ctrl+Z` and `Ctrl+Shift+Z` (or `Ctrl+Y`) undo and redo on the current slide; `Delete` clears its marks, and that can be undone too. `Esc` leaves drawing.

Marks belong to the **slide**, not to a click: they stay while you step through the reveal clicks, go back, jump to another slide or replay. A mark is stored as a fraction of the slide, so it stays where you drew it when the window is resized and in every export.

**Saving.** Marks live in memory until you save: `Ctrl+S` writes them to a file you choose the first time (`Ctrl+Shift+S` asks again, `Ctrl+Shift+D` loads one). Closing the window with unsaved marks asks first. The deck is never changed. A clean export is the default; draw the saved marks onto the pages of an annotated copy with `--ink`:

```sh
nuts ntexup -i deck.ntx pdf -o deck.pdf                       # clean
nuts ntexup -i deck.ntx pdf -o deck-notes.pdf --ink talk.ntxink.json
nuts ntexup -i deck.ntx image --steps --ink talk.ntxink.json -o review/
```

**The presenter window.** `F2` opens a second window, on another display when there is one: the slide on screen, the next slide, the page's `notes` property, what the next press does (`click 2 of 3 on this slide`, `next slide: Layout`) and a timer. `Space` and the arrows still move the talk from there; `T` pauses the timer, `R` resets it, `Esc` closes the window.

## Command Line Usage

### List templates

```bash
nuts ntexup list-templates
```

### Create a new project

```bash
nuts ntexup new -t=classic:medium
nuts ntexup new --template=classic show
```

### Open documentation

```bash
nuts ntexup documentation
nuts ntexup documentation-pdf -o out.pdf
```

### Install editor syntax

```bash
nuts ntexup install-editor-syntax=vim
nuts ntexup install-editor-syntax=vscode
```

## References

- [Renderer modules](../../renderers/) — source for pdf, image, html, screen, web
- [CLI Reference](25-cli-reference.md)

## Notes and Limitations

- Animated GIFs animate on-screen only; PDF captures a static frame.
- SVG renders via the `svg` extension (`Salamander` rasterizer).
- 3D scenes render with an orthographic projection; quality settings live in the provided shapes3d extension.
- Rendering a very large document grid (many pages per sheet / big N-up) increases memory usage.
