# Positioning and Geometry

Coordinates start at the **top-left** of the parent; x grows right, y grows down.

## Anchor Points (`at`)

```tson
text("top-left",     at: top-left)
text("top",          at: top)
text("top-right",    at: top-right)
text("left",         at: left)
text("center",       at: center)
text("right",        at: right)
text("bottom-left",  at: bottom-left)
text("bottom",       at: bottom)
text("bottom-right", at: bottom-right)
```

## `position` + `origin`

`position` is absolute `(x, y)`; `origin` is the element's reference point (point or anchor word):

```tson
rectangle(origin: (50, 50), position: (50, 50), size: (30, 30))
rectangle(origin: (100, 100), position: (50, 50), size: (30, 30))
rectangle(origin: left, position: (6, 14))
text("...", origin: center, position: (50, 65))
```

## Offsets from Anchors

> There are no anchor-offset properties (`up`/`down`/`leftOf`/`rightOf` are rejected as
> `invalid argument`). To place something relative to an anchor, use `position` + `origin`:

```tson
text("Below title",     position: (50, 20), origin: top)      // ~ at: top, pushed down
text("Above bottom",    position: (50, 90), origin: bottom)
text("Left of center",  position: (30, 50), origin: right)
text("Right of center", position: (70, 50), origin: left)
```

## Size

```tson
rectangle(size: 100)                 // square
rectangle(size: (200, 100))          // w, h
rectangle(size: (50, 25))            // points
rectangle(size: 15%P)                // % of page
text("...", font-size: 3%P)
```

## Units

| Suffix | Meaning | Example |
|--------|---------|---------|
| (none) | points | `size: 50` |
| `%` | percent of parent | `size: 50%` |
| `%P` | percent of page | `size: 15%P`, `font-size: 3%P` |

## Margin

```tson
rectangle(margin: 10)                // all sides
rectangle(margin: (5, 30))           // h, v
rectangle(margin: (5, 30, 0, 0))     // top, bottom, left, right
rectangle(margin: [10, 20])          // bracket syntax
```

## Rotation

```tson
arrow(at: center, rotate: -45)
rectangle(size: (100, 50), rotate: 45)
```

## Grid Geometry

### Grid size form

```tson
grid(2, 2)            // 2 columns, 2 rows
grid((6, 3))          // same, tuple form
```

### Weights

```tson
grid(4, 2, columns-weight: [1, 1.5], rows-weight: [1, 2])
grid(2, 3, columns-weight: [1, 1.2])
```

### Fitting grid content

`grid`, `row`, and `column` divide space by weight by default. Put the layout
decision on a direct child or its style. The following example puts the sizing
rules in a reusable class so the page only needs the six values.

```tson
styles {
    @tasks {
        columns: 3
        rows: 2
        grid-cell(col: 1) { col-fit: min }
        grid-cell(row: 1) { row-fit: min; font-bold }
        grid-cell(col: 2) { col-weight: 2 }
        grid-cell(row: 2, col: 3) { cell-fit: both }
    }
}
page {
    grid(class: tasks) {
        "Owner"
        "Task"
        "Due"
        "Sam"
        "Review the release notes"
        "Friday"
    }
}
```

The first column fits the widest label, and the top row fits the tallest
heading. The task column gets twice as much of the remaining width as the
due date. Inline declarations work too. For example, `text("Owner", col-fit:
min, row-fit: min)` requests both a compact column and a compact row.

| Where | Property | Effect |
|---|---|---|
| Container | `grid-fit: both` | Pack both axes. Use `width` or `height` to pack one axis. |
| Direct child | `col-fit: min` or `row-fit: min` | Fit the column or row occupied by the child. |
| Direct child | `cell-fit: both`, `width` or `height` | Limit this child's layout box to its measured size within its slot. |
| Direct child | `col-weight` or `row-weight` | Request a share of the remaining space on that axis. |

A request for `min` on any cell fits that track. On flexible tracks the largest
positive weight wins, with a default of 1. Use `at: center` on the grid to center
it as a unit. When the content exceeds the available space, fitted tracks keep
their measured sizes and flexible tracks receive zero space.

The renderer uses the child's minimum size, falling back to its preferred
size when the minimum is zero. A shape that fills its parent has no intrinsic
dimensions. Give it a size such as `size: (40px, 24px)` for predictable packing.

### Track conflicts

Cells of one track can ask for different things. These rules decide, for columns (rows work the same with
`row-fit`, `row-weight`, `rowspan` and heights). `TestGridTrackRules` holds the expected rectangles.

1. **Compact or flexible.** A track is *compact* when any cell in it asks for `col-fit: min` (or the grid has
   `grid-fit` on that axis). Otherwise it is *flexible*. A fit request on a spanning cell makes every track it
   covers compact. A compact track ignores weights.
2. **Compact width.** A compact track is as wide as its widest cell, including cells that did not ask. A cell
   measures as its minimum size (an explicit `size` counts), else its preferred size, plus its margins.
3. **Fillers.** A cell with no intrinsic size (a bare `rectangle`) measures as the share of the grid it would get
   from the weights. Beside a fitted label it keeps its track wide, so give it a `size`, or keep fillers out of
   compact tracks.
4. **Explicit size.** `size` and `cell-fit` place the cell inside its slot, they never resize a track. In a flexible
   track the cell keeps its own size inside the weighted slot.
5. **Flexible shares.** Flexible tracks share what the compact ones leave, in proportion to their weight. A
   track's weight is the largest positive weight requested by its cells; an entry in `columns-weight` or
   `rows-weight` wins over child weights. Zero, negative or missing weights count as `1`.
6. **Spans.** Single-track cells are measured first. A span over compact tracks only adds the missing amount,
   split equally between them. A span that touches a flexible track adds nothing.
7. **No room.** When the compact tracks need more than the grid, they keep their size, flexible tracks get `0`,
   and the grid overflows. A grid of size `0` gives compact tracks their size and flexible ones `0`; no value is
   ever negative or `NaN`.

### Gaps and alignment inside a slot

`gap` puts space between tracks on both axes; `col-gap` and `row-gap` set one axis and win over `gap`. Plain
numbers are percentages of the grid, so `gap: 20px` and `col-gap: 5` both work. Gaps are taken out of the
space before tracks are shared, so the grid keeps its outer size, and a span covers the gaps inside it.
`row` and `col` accept the same properties. Without them nothing moves.

```tson
grid(2, 2, gap: 8px) { ... }
grid(columns: 3, col-gap: 4, row-gap: 0) { ... }
```

A child that limits itself to its measured box (`cell-fit`) can be placed inside its slot with `at`, in both
axes: `at: center`, `top`, `bottom-right`, or a percentage pair. Without `at` the box stays in the slot's
top-left corner.

```tson
grid(columns: 2, rows: 2) {
    text("Name:", col-fit: min, cell-fit: both, at: center)
    ...
}
```

### Grid lines

```tson
grid(3, 2, draw-grid, line-color: documentColors[0])
```

### Spanning

```tson
rectangle(colspan: 2)
rectangle(rowspan: 2)
```

## Container Positioning Summary

| Property | Purpose |
|----------|---------|
| `at` | alignment anchor |
| `position` | absolute `(x, y)` |
| `origin` | reference point within element |
| `size/width/height` | dimensions |
| `rotate` | degrees (clockwise) |
| `margin` | outer spacing |

## Practical Example

```tson
content-slide(title: "Positions", variant: 4) {
    body {
        grid(6, 3, columns-weight: [1, 3]) {
            styles {
                "*": { margin: 2 }
            }
            miniPage {
                rectangle(at: center, size: (30, 30),
                          background: documentColors[4],
                          color: documentColors[2])
            }
            miniPage {
                rectangle(origin: (50, 50), position: (50, 50),
                          size: (30, 30),
                          background: documentColors[4],
                          color: documentColors[2])
            }
        }
    }
}
```