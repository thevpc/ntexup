# LAYOUT-01: current containers against three reference cases

Measured on a 400 x 200 px page with the containers as they are today. `TestLayoutCases` pins the behaviours that
work (cases A and C and track spacing); the failures below are described, not asserted.

## The cases

| | Case | What the author wants |
|---|---|---|
| A | Compact label and expanding value | One label column as wide as the widest label, the value taking all the rest, a short label keeping its natural width and sitting centred in its slot. |
| B | Wrapping toolbar | Chips of different widths laid left to right, starting a new line when the next chip does not fit, with a gap. |
| C | Two-row diagram with aligned columns | Boxes of different widths in two rows, column *n* of row 2 under column *n* of row 1, each column as wide as its widest box. |

## Results

| Case | Container | Result | Verdict |
|---|---|---|---|
| A | `grid(columns: 2)` + `col-fit: min` on the labels | Label column 45.2 px (the widest label), value 354.8 px, both rows share the column. | Works. |
| A | `col` of `row`s with `grid-weight: 1 / 4` | Aligned, but the label column is 1/5 of the width, not the label width; a longer label is cut. | Alignment by ratio only. |
| A | `col` of `row`s with `col-fit: min` | Each row sizes itself: the value starts at 24.8 px in one row and 45.2 px in the other. | Rows cannot share a track. |
| A | short label centred in its slot (`cell-fit: both`, `at: center`) | Label stays at the slot's top-left (y 0 of a 40 px row). | **Gap:** no in-slot alignment. |
| A | label wider than the grid | Label keeps 117 px, value column gets 0 px. | Documented rule; belongs to LAYOUT-02. |
| B | `flow` of 7 sized rectangles | Children placed 10 px apart in x (a 10 px default stands in for a missing minimum size), so they overlap; no wrap; no gap. | **Gap:** `flow` is a one-line text flow, not a toolbar. |
| B | `grid(columns: 3)` | Equal 133 px tracks, so a 110 px chip gets a 133 px slot; wrapping happens by count, not by width. | Not a wrapping flow. |
| B | `row` | One line, children spread evenly (57 px apart for 60 to 110 px chips): they overlap and run past the page (right edge 443 px on a 400 px page). | Not a wrapping flow. |
| C | `grid(columns: 3, grid-fit: both)` | Column starts 0 / 100 / 220, each as wide as its widest box; boxes of one column share x. | Works. |
| C | per-cell `col-fit: min` in a fixed-size grid | Same column starts, rows share the grid height. | Works. |
| C | two independent `row`s in a `col` | Equal-width tracks per row (133 px); columns line up only when both rows have the same count, and never follow the content. | Rows cannot share a track. |
| C | space between tracks | No `gap` property exists. A child `margin: 4px` adds 8 px to its track and does work as spacing. | **Gap:** spacing needs a container property. |

## Which cases need independent flow

- **Only B.** A and C are about *shared tracks*, which `grid` already provides; the missing pieces are small
  (spacing between tracks and alignment of a compact child in its slot). Independent flow would make A and C
  worse: rows that size themselves cannot share a column.
- **B** needs a container that measures each child, places it after the previous one, and wraps. No existing
  container does it, so it is a new behaviour, not a new option on `grid`.

## Proposed design (to be agreed before any property is added)

1. **Shared tracks stay in `grid`.** `row` and `col` keep their weight semantics. Nothing is added to them for A or C.
2. **Track spacing:** `gap`, `col-gap`, `row-gap` on `grid`, `row`, `col` and the flow container. Plain numbers and units like other sizes, default `0`, so existing decks keep their positions.
3. **In-slot alignment:** a grid child with `cell-fit` (or `col-fit` / `row-fit` on its track) is positioned in its slot by the existing `at` / `align` vocabulary, so `at: center` centres a compact label in its row. No new property name; the change is that `at` is honoured inside a slot, which it is not today.
4. **Wrapping toolbar:** the existing `flow` container becomes the independent flow. Each child is measured (explicit `size`, else minimum, else preferred size), placed left to right, and moved to the next line when it would cross the right edge. Properties: `wrap` (default off, so a `flow` that exists today keeps its single line), `gap`, and `flow-align` (`start`, `center`, `end`) for the line. Rejected alternative: a `wrap` mode on `row`, because `row` is a grid layout and weights, tracks and spans do not make sense once children keep their own width.
5. **Out of scope until a case needs it:** grow, shrink, basis and per-item ordering. None of the three cases needs them, so LAYOUT-06 would be limited to wrap, gap and alignment.
6. **Order of work:** LAYOUT-02 (conflict rules on one track, including the overflow case above) and LAYOUT-03 first, then `gap` and in-slot `at` under LAYOUT-04 with the legacy-position check, LAYOUT-05, then LAYOUT-06 (wrapping `flow`).

## Decision

Accepted by the owner as proposed (all four questions answered yes): `at` for in-slot placement, `gap` / `col-gap` / `row-gap`, `flow` as the wrapping container, grow and shrink retired from LAYOUT-06.

## Questions that were asked

1. Reuse `at` for in-slot placement (proposed), or add a separate `cell-align`?
2. `gap` / `col-gap` / `row-gap` as the names?
3. `flow` as the home of wrapping (proposed), or a new node name such as `toolbar`?
4. Retire grow/shrink from LAYOUT-06 as proposed?
