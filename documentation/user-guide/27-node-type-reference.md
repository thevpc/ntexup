# Node Type Reference

Complete catalog of element (node) types recognized by ntexup, organized by category.

## Document

| Node | Description |
|------|-------------|
| `page` | a slide or page |
| `pageGroup` | group of pages (auto splitting) |

## Layout Containers

| Node | Description |
|------|-------------|
| `group` | positioned container; has variable scope |
| `fragment` | transparent container; no scope; dissolves |
| `block` | scoped container; dissolves |
| `flow` | inline flow layout; `wrap: true` makes it a wrapping toolbar with `gap` and `flow-align` (see [Pages and Layout](06-pages-layout.md)) |
| `grid` | table grid |
| `table` | cells from data rows or child components (table extension) |
| `row` | horizontal stack |
| `col` / `column` | vertical stack |
| `hcenter` | horizontal centering |
| `vcenter` | vertical centering |
| `filler` | expands to fill remaining space |
| `void` | invisible spacer |

### Tables

After `import("table")`, a flat `header-data` array makes one header row.
A flat `data` array fills cells from left to right, wrapping at the header
width. The last row gets empty cells when needed.

```ntx
table(draw-grid, header-data: ["Item", "Status"],
    data: ["Build", text("Passed", color: green),
           "Tests", text("Pending", font-italic)])
```

#### Long tables

A table never splits itself over pages. One that is taller than its area runs past the page edge, and
`--check-layout` reports the table and every cell that crosses it (`table crosses page edge`). A row is never
cut in two: a row taller than the page stays in one piece and is reported the same way (shorten its text, give it
a smaller font, or give it a page of its own).

To spread a table over pages, cut the data with `chunks(array, size)` and write one page per part. Each page
builds its own table, so **the header repeats on every page**:

```ntx
rows = [["r1", "v1"], ["r2", "v2"], ... ]
parts = chunks(rows, 10)
page { table(header-data: ["Item", "Value"], data: parts[0]) }
page { table(header-data: ["Item", "Value"], data: parts[1]) }
```

To keep **row groups together**, chunk the groups, not the rows, and join each chunk with `flatten`. A group
whose first cell has a `rowspan` is then never split, whatever the chunk size:

```ntx
groups = [[[text("G1", rowspan: 3), "a"], ["b"], ["c"]], [[text("G2", rowspan: 2), "d"], ["e"]]]
parts = chunks(groups, 2)
page { table(header-data: ["Group", "Item"], data: flatten(parts[0])) }
```

A footer belongs on the last page only: pass `footer-data` to the last table. `chunks(rows, 1)` puts every row,
including a very tall one, on a page of its own.

| Function | Result |
|---|---|
| `chunks(array, n)` | consecutive arrays of at most `n` items, in order; `n < 1` or a non-array is reported and gives `[]` |
| `flatten(array)` | one level of nesting removed; items that are not arrays are kept |

A `for` loop cannot yet write these pages for you: the loop variable does not reach a `page` that the loop
generates (see the roadmap, ENGINE-01), so write the pages out or use an index.

#### Table inputs and what happens to odd ones

| Input | Result |
|---|---|
| Flat or nested `header-data`, flat or nested `data` | Every combination gives the same table. A flat header is one row; flat data wraps at the table width. |
| Last flat row incomplete; nested rows of different lengths | Padded with empty cells to the widest row. |
| `columns` larger than the content | The table is that wide; extra cells are empty. |
| `columns` smaller than the widest row | Warning `table columns: N is smaller than its widest row`; the widest row wins. |
| Multi-row header with `colspan` / `rowspan` | Spans are kept. A header cell can reach into the body; the body row then skips the covered column. |
| `colspan` wider than the table | Clamped to the table width in flat data; widens the table in a nested row. |
| `rowspan` past the last row | Empty rows are added to hold it. |
| Header only, empty `data: []`, no data, no arguments | Renders without error: only the rows that were given (nothing at all for an empty table). |
| Flat `footer-data` | One footer row (nested arrays give several). A footer wider than the table widens it. |
| A loose value among nested rows | Warning `table data mixes rows and single values`; it becomes a one-cell row. |
| `header-data`, `data` or `footer-data` that is not an array | Warning `table data must be an array ...`; the input is ignored. |
| Numbers, booleans, `null` | Shown as text (`null` as an empty cell). |
| Rendering or reloading again | The same rows every time; a reused `@define` gives each table its own rows. |

#### Table sizing compared with `grid`

A table measures its content (widest cell per column, tallest per row), so by default it is as small as its
content, like a grid with `grid-fit: both`; a grid fills its area by weights. Both take the same vocabulary:

| Property | On a table |
|---|---|
| `size` / `width` / `height` | Stretches the tracks to that size. Tracks with weights share it in proportion; without weights the surplus is added equally to every track. A size smaller than the content never shrinks the tracks. |
| `columns-weight`, `rows-weight`, `col-weight`, `row-weight` | With a `size`, share the available space exactly as a grid does. Without a `size` they only redistribute the content's own width and height. |
| `gap`, `col-gap`, `row-gap` | Space between the tracks, taken out of the size when one is given. |

Given the same size, weights and gap, a table and a grid place their cells identically. Differences that remain:
a table adds one pixel per column to its measured text width, a table has no `col-fit`, `row-fit` or
`cell-fit` (every track is already fitted), and without a `size` a table is content-sized while a grid
fills its parent. Note that a grid with an `origin` also shrinks its rows to their content.

For multiple header rows or explicit body rows, use nested arrays. You can
mix a flat header with nested data or a multi-row header with flat data.
The widest header row counts spanned columns. A larger explicit `columns`
value widens the table. With no header, flat data uses `columns` when given
and otherwise forms one row. You can set `columns` in a style class or inline.
A flat `footer-data` array is one footer row; use nested rows for several.

```ntx
table(header-data: [[text("Pipeline", colspan: 2)], ["Item", "Status"]],
      data: [["Build", "Passed"], ["Tests", "Pending"]])
```

Each cell can contain a scalar or a component. Import any extensions its
components require.

Alternatively, each direct child fills one cell, left to right. A container
with nested children occupies one cell. The last row is padded with empty cells.

```ntx
table(columns: 2, draw-grid) {
    "Build"
    text("Passed", color: green)
    "Tests"
    text("Pending", font-italic)
}
```

When combining both forms, child rows follow the body data and precede the
footer. The widest data row sets the minimum column count. Without `columns`
or data rows, all children share one row. An empty table draws nothing.

Set `rowspan`, `colspan`, `padding`, and `align` on the component that
occupies a cell. The same properties work inside data rows and on direct
children. Skip the positions covered by a span. For example, the second row
below starts in column two because “Build” occupies the first column twice.

```ntx
table(columns: 3, draw-grid) {
    text("Build", rowspan: 2, padding: 8px, align: center)
    "Compile"
    "Passed"
    "Package"
    "Passed"
    text("Ready for release", colspan: 3, align: right, padding: 6px)
}
```

Use `align: center` to center the component on both axes, or choose a position
such as `top-left` or `right`. A text component's `background-color` fills its
cell, including the padding. A shape keeps its own fill.

## Shapes (2D)

| Node | Description |
|------|-------------|
| `rectangle` | rectangle (optionally rounded) |
| `square` | square |
| `circle` | circle |
| `ellipse` | ellipse |
| `rhombus` | rhombus (alias `diamond`) |
| `triangle` | triangle |
| `pentagon` | regular pentagon |
| `hexagon` | regular hexagon |
| `heptagon` | regular heptagon |
| `octagon` | regular octagon |
| `nonagon` | regular nonagon |
| `decagon` | regular decagon |
| `rhombus` | rhombus / diamond |
| `trapezoid` | trapezoid |
| `parallelogram` | parallelogram |
| `polygon` | arbitrary polygon (points) |

### Solids (2.5D)

| Node | Description |
|------|-------------|
| `cylinder` | shaded cylinder (`ellipse-height`, `segment-count`) |
| `donut` | donut/ring with slices (`inner-radius`, `start-angle`, `extent-angle`) |
| `pie` | pie slice (`start-angle`, `extent-angle`) |

## Lines & Curves

| Node | Description |
|------|-------------|
| `line` | straight segment with arrowheads (`from`, `to`) |
| `polyline` | connected segments (`points`) with arrowheads, label, flow |
| `connector` | line between named nodes, clipped to their layout outlines; endpoints support sides, edge percentages, and radial angles (`from`, `to`, `via`) |
| `graph` | places named child nodes automatically and draws its `connector` children as edges; `graph-layout`, `direction`, `node-size`, `node-gap`, `layer-gap` (see [Automatic graph layout](13-lines-arrows.md#automatic-graph-layout)) |
| `arc` | arc between angles (`from`, `to` degrees) |
| `quad-curve` | quadratic Bezier (`ctrl`) with arrowheads, label, flow |
| `cubic-curve` | cubic Bezier (`ctrl1`, `ctrl2`) with arrowheads, label, flow |
| `arrow` | arrow shape |

## Text

| Node | Description |
|------|-------------|
| `text` | text content |
| `plain` | unformatted text |
| `ntf` | NTx Text Format (flavored) |
| `source` / `src` | syntax-highlighted code |
| `equation` / `eq` | LaTeX equation |

## Lists

| Node | Description |
|------|-------------|
| `ul` / `unordered-list` | bulleted list |
| `ol` / `ordered-list` | numbered list |

## Media

| Node | Description |
|------|-------------|
| `image` | PNG/JPEG/SVG/GIF image |

## Diagrams (plantuml extension)

| Node | Description | Example |
|------|-------------|---------|
| `uml` | UML (use-case/class/sequence/activity) | `uml(at:center, size:(100,50) """...""")` |
| `gantt` | Gantt charts | `gantt(size:(95,70), at:center """...""")` |
| `nwdiag` | network diagrams | `nwdiag(size:(100,50), at:center """...""")` |
| `wireframe` | UI wireframes | `wireframe(size:(90,30), at:center """...""")` |
| `mindmap` | mind maps | `plantuml` |
| `wbs` | work breakdown | `plantuml` |
| `regex` | regex diagrams | `plantuml` |
| `ebnf` | grammar diagrams | `plantuml` |
| `chronology` | chronology | `plantuml` |
| `chen` | ER diagrams | `plantuml` |
| `ditaa` | ASCII diagrams | `plantuml` |

Requires `import("plantuml")`.

## 3D (shapes3d extension)

| Node | Description |
|------|-------------|
| `scene3d` | 3D scene root (`transform`, `draw-contour`) |
| `box` | cuboid with per-face `faces` colors |
| `sphere` | UV sphere (`radius`, `meridians`, `parallels`) |
| `pyramid` | pyramid with per-face `faces` colors |
| `helix` | spiral (`radius`, `height`, `turns`, `line-color`) |
| `prism` | prism |
| `surface` | parametric surface |
| `concat` | concatenated primitives |
| 3D equivalents | `line3d`, `polyline3d`, `polygon3d`, `triangle3d`, `arc3d` |

Requires `import("shapes3d")`.

## Plots (plot2d extension)

| Node | Description |
|------|-------------|
| `plot2d` | plot container (`x: dtimes(a,b,c)`) |
| `curve` | line trace with `f(x)` and `title` |
| `area` | filled-area trace with `f(x)` and `title` |

Requires `import("plot2d")`.

## Control Directives

| Node | Description |
|------|-------------|
| `assign` | set a variable (`x = 42`) |
| `for` | loop (`for(i: [1 -> 5]) {...}`) |
| `if` | conditional |
| `@define` | component/function definition |
| `include` | include a file |
| `import` | import an extension module |
| `theme` | include a theme resolved from `theme-repositories` |
| `theme-repositories` | ordered theme repository list |
| `extension-repositories` | ordered extension repository list |
| `return` | produce a result |

## Components (from themes/templates)

| Node | Description |
|------|-------------|
| `cover-slide` | cover page |
| `content-slide` | content page with `body` |
| `agenda-slide` | agenda page |
| `thankyou-slide` | closing page |
| `card(accentColor:)` | container with accent bar |
| `kicker(...)` | overline label in cards |
| `stat(value:, label:)` | KPI number box |
| `quote(author:)` | quote with attribution |
| `hint-info(...)` / `hint-warning(...)` | callouts |
| `panel` | light canvas container |
| `miniPage` | doc-slide preview page |
| `miniCodeNative` | doc-slide code preview |

> The exact set of theme components depends on the theme — inspect the theme's `.ntx` files.

## Model Reference (how types map)

Internal node type constants (API):

```
PAGE_GROUP, PAGE, FRAGMENT, GROUP, BLOCK, FLOW, GRID, ROW, COLUMN
RECTANGLE, SQUARE, CIRCLE, ELLIPSE, TRIANGLE, PENTAGON, HEXAGON,
HEPTAGON, OCTAGON, NONAGON, DECAGON, RHOMBUS, TRAPEZOID, PARALLELOGRAM,
SPHERE, ELLIPSOID, CYLINDER, DONUT, PIE
LINE, POLYLINE, POLYGON, QUAD_CURVE, CUBIC_CURVE, ARC, ARROW
ORDERED_LIST, UNORDERED_LIST
PLAIN, TEXT, IMAGE, SOURCE, NTF, VOID, FILLER, SCENE3D
CTRL_ASSIGN, CTRL_FOR, CTRL_DEFINE, CTRL_INCLUDE, CTRL_IMPORT,
CTRL_IF, CTRL_EXPR, CTRL_CALL
PLOT2D, EQUATION
```