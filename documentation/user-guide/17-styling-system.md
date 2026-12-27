# Styling System

ntexup uses CSS-like style rules. Styles select nodes by **type**, **class**, or the universal selector, and cascade from themes → styles blocks → inline properties.

## Inline Styles

```tson
text("Hello", color: red, font-size: 24, font-bold)
```

## The `styles` Block

```tson
styles {
    "*":    { font-size: 10, color: black }   // or `(*)`
    source: { font-size: 3%P, background: "#0a192f", font-family: monospaced }
    page:   { background: "#ffffff" }
    @bordered        { stroke: basic(width: 2, dash: [8,4]) }
    @card-item(bordered) { margin: (4, 0), at: left }
}
```

Selectors:

| Selector | Meaning |
|----------|---------|
| `"*"` (or `(*)`) | all elements |
| `page`, `source`, `text`, ... | by node type |
| `@my-item` | **declares** a reusable style class |
| `@my-item(base1, base2)` | declares a class inheriting from the listed base classes |
| `table-row(row: header\|even\|odd\|first\|last\|"an+b")` | table rows (positions count over body rows only) |
| `table-header` / `table-footer` | header or footer rows and cells |
| `table-column(col: n)` | cells of the 1-based column `n` |
| `table-cell(row: r, col: c)` | the cell at 1-based row `r` / column `c` |
| `table(class: my-item)` | tables carrying the class `my-item` |

Legacy dot selectors (`.H1`) and `class-*` declarations are no longer supported;
declare `@H1` in a `styles` block and apply it with `@H1` in front of the component.

Nodes can carry multiple classes. Write them in front of the component, as repeated
annotations or an annotation list. The `class` property is the same thing written
as an argument and is kept for generated content:

```tson
@card @important text("Hello")
@(card, important) text("Hello")
text("Hello", class: [card, important])
```

Class order is significant: when classes define the same property, the later
class wins. Classes resolve like regular rules with inheritance flattening: the
closest enclosing `styles` block wins, `@a(b, c)` merges its base classes (listed
left to right, later base wins) plus its own properties, and the result behaves
like one virtual rule at the usage site. Inline node properties always win, and
an explicit type selector (e.g. `text { ... }`) beats a class at the same
distance.

## Switch themes with classes

Name what a component is once, in the content file, with `@` before it. A theme
defines a class with that name. Here both themes use the same `content.ntx` file.

```tson
page {
    @quiz grid {
        @question text("Which port does HTTPS use?")
        @answer text("443")
    }
}
```

In `handout.ntx`, put the answer alongside the question and show both immediately.

```tson
import("layout")
styles {
    @quiz { columns: 2; rows: 1; columns-weight: [3, 1] }
    @question { at: center; font-size: 3%P }
    @answer { at: center; font-size: 4%P; font-bold; color: "#075985" }
}
include("content.ntx")
```

In `projection.ntx`, stack the same two elements and reveal the answer after
one second. Still exports show the answer in full.

```tson
import("layout")
styles {
    @quiz { columns: 1; rows: 2; background-color: "#102942" }
    @question { at: center; font-size: 5%P; color: white }
    @answer {
        at: center
        font-size: 10%P
        font-bold
        color: "#77e4c3"
        reveal-after: 1
        wipe-duration: 0.5
    }
}
include("content.ntx")
```

Classes are applied in the order they are written, the later one winning when
two set the same property. Inline properties override all of them. An undefined
class contributes no properties. A class also scopes structural rules such as
`@quiz { grid-cell(row: 2) { font-bold } }` and
`@ledger { cell(row: odd) { background-color: "#e4effc" } }`.

There is no separate "role": a class named after what the component is does the
same job, and `@name` in front of the component is the way to write it.
Inspect the result with `pdf --dump-styles` and look for the corresponding
`@answer` declaration.

## Grid cell styles

Use `grid-cell(row: 1)`, `grid-cell(col: 2)`, or `grid-cell(row: 1, col: 2)`
to select a direct child by its one-based starting position in a grid, row
or column. A spanning component matches its upper-left corner. Descendants
inside a component retain their own styles.

```tson
styles {
    @form {
        columns: 2
        grid-cell(col: 1) { col-fit: min; font-bold }
        grid-cell(row: 1, col: 2) { color: green }
    }
}
page {
    @form grid {
        "Owner"
        "Sam"
        "Task"
        "Review the release notes"
    }
}
```

The grid class scopes these selectors to its own children. A derived class
inherits them. Use `grid-cell` in a top-level `styles` block to target every
grid. Layout participation and spans determine placement first. Declare
`layout`, `rowspan`, and `colspan` directly or in a component class so the
renderer can place the child before it applies coordinate rules.

## Alternating rows and columns

Use `odd` for positions 1, 3, 5, … and `even` for 2, 4, 6, … on either
axis of `grid-cell` or `table-cell`. A spanning cell uses its starting
position. A rule with both coordinates wins over a single-axis rule in the
same scope. For the same number of axes, more exact indices win.

```tson
styles {
    @report {
        columns: 2
        grid-cell(row: odd) { background-color: "#e4effc" }
        grid-cell(col: even) { font-bold }
        grid-cell(row: odd, col: 2) { color: green }
    }
    @ledger {
        table-row(row: odd) { background-color: "#e4effc" }
        table-cell(row: even, col: 2) { font-bold }
    }
}
```

Table stripes start at the first body row and skip headers and footers.
Use `table-cell(col: odd)` to stripe body columns. Grid stripes include the
first row even when its content serves as a heading.

## Position selectors

Every position can be written four ways, on either axis of `grid-cell`, `table-cell`,
`table-header` and `table-footer`, and as `row:` of `table-row` (body rows):

| Value | Matches |
|---|---|
| `3` | exactly position 3 (positions start at 1) |
| `first`, `last` | position 1, and the final position of the axis |
| `odd`, `even` | 1, 3, 5 … and 2, 4, 6 … |
| `"an+b"` | every `a`-th position from `b`: `"3n"` is 3, 6, 9; `"3n+1"` is 1, 4, 7; `"n+2"` is 2, 3, 4 … |

Write `"an+b"` as a quoted string. Unquoted, `3n+1` reads as an expression and the rule is rejected.
Name both axes to combine them, and combine a section with an axis through
`table-header` and `table-footer`:

```tson
styles {
    @ledger {
        table-row(row: "2n") { background-color: "#eef2ff" }
        table-cell(row: last, col: last) { font-bold }
        table-header(col: last) { color: "#991b1b" }
        table-footer(col: first) { font-bold }
    }
}
```

How positions are counted:

- **Sections.** `table-cell` and `table-row` count body rows only, so `row: first` is the first
  data row and `row: last` the last data row, never a header or footer. `table-header` and
  `table-footer` count inside their own section, so `table-header(row: last)` is the last header row.
- **Last.** `last` is the final row or column of the grid or table. In a grid it is the extent
  after placement, so an incomplete final row still counts as the last row, and a cell in a
  column that this row does not reach does not exist: with 8 children in 3 columns,
  `grid-cell(row: last, col: last)` matches nothing, while `grid-cell(row: last, col: 2)` matches the
  eighth child. In a table it is the widest row of the table.
- **Spans.** A spanning cell uses the position where it starts. A cell that spans columns 1 and 2
  matches `col: 1` and `col: first`, not `col: 2`, and a cell that starts in an earlier row but
  reaches the last row does not match `row: last`.
- **Nested grids.** A grid counts only its own layout children. A rule scoped by a class applies
  to each grid that uses the class, and each of them has its own first and last row and column.
- **Specificity.** `first` and exact numbers count as exact positions. `last`, `odd`, `even` and
  `"an+b"` rank below them and equal to each other. A rule naming both axes beats a rule naming one,
  as before.

### Placement order

A grid works in this order, so a rule can only use what is already known:

1. **Spans.** `colspan` and `rowspan` are read from the cascade (inline value, class, type rule) for every
   child, then every child is placed. Positions and the grid extent now exist.
2. **Coordinates.** `grid-cell`, `table-cell`, `table-row`, `table-header` and `table-footer` rules are matched
   with those positions. They can change weights, fit, color, font and so on.

A coordinate rule therefore cannot set a span: its selector needs the position, and the position needs the span.
Such a rule is ignored for placement and reported once as a warning, for example
`circular placement request: colspan of child 1 (rectangle "a") is 2 once the cell has a position ... 1 is kept`.
To widen a cell, set `colspan` on the child or its class.

## Click-driven reveals

Set `reveal-step` to a positive integer in a style or directly on a component.
The page starts with ordinary content. Each Next action reveals the next
distinct number in ascending order. Reuse a number to reveal several elements
together. Numbers 1 and 5 take two actions. The next action advances the page.

```tson
styles {
    @result { reveal-step: 1; font-bold }
    @reason { reveal-step: 2; wipe-duration: 0.5 }
}
page {
    column {
        "Which build can ship?"
        @result text("Build 42")
        @result text("All checks passed")
        @reason text("Build 41 failed the integration test.")
    }
}
```

Use Space, Right Arrow or a click to advance. Left Arrow or Shift-click
restores the preceding group. Moving back across a page boundary shows the
previous page's completed state. Re-entering it from the start resets its groups.
Use a later number for a child that should appear after its parent.

`reveal-after` starts at the click for a numbered group and at page entry
for other components. Until the click, a hidden group keeps its layout space
and requests no animation frames. The live viewer, HTML static player and
NTXP player support these steps. PDF, PNG and exports with animation disabled
show the completed page. A still PDF cannot demonstrate a click.

## Timed reveals

Set `reveal-after` to the delay in seconds from page entry. Set
`wipe-duration` to the number of seconds a left-to-right wipe takes.
Each defaults to zero. A delay alone makes the component appear instantly
when the delay ends. A wipe alone begins on page entry.

```tson
styles {
    @answer { reveal-after: 1; wipe-duration: 0.6 }
}
page {
    column {
        "What is six times seven?"
        @answer text("42")
    }
}
```

The component reserves its final space throughout the reveal. Animated
views and baked animation frames follow the page clock. PDF, still images
and renders with animation disabled show the complete component. Keep the
delay plus wipe within the capture window for baked exports. Static HTML
uses an eight-second window by default.

## Text dimensions

```tson
styles {
    @label { width: 125px; height: 48px; font-size: 18px; padding: 4px }
}
page {
    @label text("Owner")
    @label text("Due date", width: 150px, at: bottom-left)
}
```

The text renderer uses the resolved width for both wrapping and placement.
An explicit axis overrides the corresponding dimension of `size`. With no
dimensions, text measures its content and padding.

## Reusable Table Styles

A class can style the table itself and its generated rows and cells. Direct
properties apply to the table; nested `row`, `header`, `footer`, `column`, and
`cell` sections use the existing structural selectors without changing row or
cell node types:

```tson
styles {
    @tableBase {
        background-color: white
        row { color: "#1e293b" }
        cell { padding: 1 }
    }

    @tableStriped(tableBase) {
        row(row: even) { background-color: "#eef2ff" }
        header { font-bold }
        column(col: 1) { color: "#7c3aed" }
    }
}

@tableStriped table(data: [
    ["Alice", 30],
    ["Bob", 25]
])
```

`@tableStriped` inherits the nested rules from `@tableBase`. A nested table is
matched only against its own nearest table class, so inner and outer tables keep
independent styles. The full selector names (`table-row`, `table-header`,
`table-footer`, `table-column`, `table-cell`) are also accepted inside a class.

## Theme Digital Colors

Themes expose a **12-color accent palette** through `documentColors`:

```tson
text("Accent 1", color: documentColors[0])
text("Accent 2", color: documentColors[1])
rectangle(size: (30, 30), background: documentColors[4], color: documentColors[2])
```

| Variable | Meaning |
|----------|---------|
| `documentColors[0..11]` | palette colors |
| `documentSurface` | panel/surface color |
| `documentLine` | line color |

You can set the active accent in `main.ntx`:

```tson
documentColorAccent = 1   // 0..11
```

## Color Functions

From the `stdlib` extension (`import("stdlib")`):

| Function | Usage |
|----------|-------|
| `linearGradientColor(c1, c2[, angle])` | gradient fill |
| `lighterColor(color, amount)` | lighten |
| `darkerColor(color, amount)` | darken |
| `complementaryColor(color)` | complementary |
| `invertColor(color)` | invert |
| `rotateHueColor(color, degrees)` | hue rotation |
| `sinebowColor(t)` | sinebow palette |

```tson
rectangle(background: linearGradientColor(documentColors[1], documentColors[4], 45))
rectangle(background: darkerColor(documentColors[0], 0.4))
rectangle(background: complementaryColor(documentColors[1]))
```

## Property Reference by Category

### Typography

| Property | Example |
|----------|---------|
| `font-family` | `font-family: monospaced` |
| `font-size` | `font-size: 2%P` |
| `font-bold` | bare flag |
| `font-italic` | bare flag |
| `font-underlined` | bare flag |
| `text-wrap` | `text-wrap: wrap` |
| `text-align` | `text-align: justify` |

### Colors

| Property | Example |
|----------|---------|
| `color` | text/contour color |
| `background` | fill color |
| `background-color` | fill color (solids) |
| `line-color` | stroke color |
| `grid-color` | grid lines (with `draw-grid`) |

### Drawing

| Property | Example |
|----------|---------|
| `stroke` | `stroke: dashed` / `stroke: basic(width: 2, dash: [8,4], cap: round)` |
| `draw-contour` | bare flag |
| `draw-grid` | bare flag (grids) |
| `round-corner` | `round-corner: 8` |
| `shadow` | `shadow: { distance:(4,4), radius:6 }` |
| `dash` | pattern |

### Sizing / Positioning

| Property | Example |
|----------|---------|
| `size` | `size: (100, 50)` |
| `at` | `at: center` |
| `position` | `position: (50, 50)` |
| `origin` | `origin: left` |
| `margin` | `margin: 10` / `margin: (5, 30)` / `margin: (5,30,0,0)` |
| `padding` | `padding: (1%P, 0.5%P)` |
| `rotate` | `rotate: -45` |

### Grid Layout

| Property | Example |
|----------|---------|
| `columns-weight` | `columns-weight: [1, 3]` |
| `rows-weight` | `rows-weight: [1, 2]` |
| `row-weight` / `col-weight` | per-cell weight |
| `colspan` | `rectangle(colspan: 2)` |
| `rowspan` | `rectangle(rowspan: 2)` |
| `draw-grid` | `grid(3, 2, draw-grid)` |
| `line-color` | grid line color |

## Precedence

1. Theme default styles (lowest)
2. User `styles` blocks and style classes, resolved by scope, specificity, and rule order
3. Node inline properties (highest)

Later-defined rules win when scope and specificity are equal.

## Font Sizing in Page Context

Font sizes are often relative to the page using `%P`:

```tson
text("Title", font-size: 4%P)
text("Body", font-size: 2%P)
text("Caption", font-size: 1%P)
```

## Debugging Bounds

Draw the computed bounds of elements with `debug`:

```tson
group(debug: true) {
    circle(size: 60, color: red)
}
```

(Requires the renderer debug support; if unsupported it is ignored.)

## Example: Complete Override

```tson
styles {
    // Base
    "*": { font-family: "SansSerif", font-size: 2%P }

    // Page
    page: { background: documentSurface }

    // Content
    @title { font-size: 4%P, font-bold, color: documentColors[1] }
    ul:    { font-size: 2%P, margin: 2 }
    source:{ font-size: 3%P, background: "#0a192f", at: left }
}

@(title) text("Title")
@(title) text("Nested title")
```

## Source-Code Token Colors

The `source` element uses themed token properties:

| Property | Description |
|----------|-------------|
| `source-primary-color` | base text color |
| `source-keyword-color` | keywords (optional `-font-bold`) |
| `source-string-color` | strings |
| `source-comments-color` | comments |
| `source-number-color` | numbers |
| `source-separator-color` | punctuation |
