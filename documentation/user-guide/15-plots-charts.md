# Plots and Charts

The `plot2d` extension provides 2D plots of functions. Import it:

```tson
import("plot2d")
```

## Basic Plot (curve)

```tson
plot2d(x: dtimes(-5, 5, 100)) {
    curve {
        f(x): sin(x)
        title: 'sin'
    }
}
```

`dtimes(start, stop, count)` produces the x samples.

## Plots with Multiple Traces

```tson
plot2d(x: dtimes(-5, 5, 100)) {
    curve {
        f(x): sin(x)
        title: 'sin'
    }
    area {
        f(x): cos(x)
        title: 'cos'
    }
}
```

## Area Plot

```tson
plot2d(x: dtimes(-10, 10, 500)) {
    area {
        f(x): "100*abs(cos(pow(abs(x),1.5))/(1+0.2*abs(x)))"
        title: "my function"
    }
}
```

## Plot Elements

| Element | Description |
|---------|-------------|
| `curve` | line chart of `f(x)` |
| `area` | area chart of `f(x)` |

Each trace defines:

| Property | Description |
|----------|-------------|
| `f(x)` | the function expression to plot |
| `title` | legend label |

## Function Syntax

Expressions support standard math functions:

```
sin(x) cos(x) tan(x)
sqrt(x) pow(x, n) abs(x)
exp(x) log(x)
```

Strings also accepted: `f(x): "100*abs(cos(...))"`.

## Complete Example

```tson
content-slide(title: "Plot lines", variant: 8) {
    body {
        grid(2, 1, columns-weight: [1, 3]) {
            styles {
                "*": { margin: 2 }
                source: { at: left }
            }
            miniPage {
                plot2d(x: dtimes(-10, 10, 500)) {
                    area {
                        f(x): "100*abs(cos(pow(abs(x),1.5))/(1+0.2*abs(x)))"
                        title: "my function"
                    }
                }
            }
            miniPage {
                plot2d(x: dtimes(-5, 5, 100)) {
                    curve { f(x): sin(x) title: 'sin' }
                    area  { f(x): cos(x) title: 'cos' }
                }
            }
        }
    }
}
```

## In Grids and Groups

Plots compose with any layout:

```tson
grid(2, 2, draw-contour, background: white) {
    plot2d(x: dtimes(-5, 5, 100)) {
        curve { f(x): sin(x) title: 'sin' }
    }
}
```

## Notes

- Ranges use `dtimes` sampler (start, stop, count).
- `curve` draws lines; `area` fills beneath the curve.
- Use `line-color` and `stroke` on the plot or its class to supply defaults for its series.
  Each series can override these with its own `color` and `stroke`. Without a plot-wide line color,
  series without an explicit color keep their distinct palette entries.

# The `chart` node

`chart` draws data charts from engine primitives (no external library), so they follow the theme, classes, reveal cues and layout checks like any other node, and render identically on every machine. `plot2d` now draws through the same layer (`engine: jfreechart` keeps the old drawing).

```tson
chart(title: "Monthly visitors", categories: ["Jan", "Feb", "Mar"], y-label: "thousands") {
    line(name: "2025", values: [12, 18, 15])
    bar(name: "target", values: [15, 15, 20], color: "#dc2626")
}
```

## Series

Children are series: `line`, `step`, `smooth`, `area`, `bar`, `scatter`, `box`, `candle`, or `series(type: ...)`. Series mix freely (bars with a line on a second axis).

| Property | Meaning |
|---|---|
| `name` | legend label (also the first string parameter) |
| `values` or `y` | the values; `x` gives x positions (numbers, or dates on a time axis) |
| `f(x): expr` with `range: [lo, hi]`, `samples:` | a function sampled over a range |
| `color`, `width`, `dash` (`solid`, `dashed`, `dotted`), `opacity`, `marker` (`circle`, `square`, `diamond`, `triangle`, `cross`, `none`) | look |
| `axis: "right"` | plot on the second value axis |
| `group` | series with the same group stack together |
| `error` | symmetric error bars; `size` bubble sizes; `color-values` colour by value with the chart's `color-map` |
| `labels` | text for each point |
| `median`, `q1`, `q3`, `low`, `high` | box plot; `open`, `high`, `low`, `close` candlestick |

Data may also come from `json: "[{x: 'a', u: 1, v: 3}, ...]"` or `json-file:` (an array of objects: the first key is the x axis or the categories, the other keys are series), from `table: [["x", "u"], ["a", 1], ...]` (first row is the header) or from a file or text of any of those kinds in one property: `file:`, `source:` (also `csv:`, `json:`, `table:`) take the data itself or the path of a file relative to the document, and the format comes from the extension (`.json`, `.csv`, `.tsv`, `.txt`) or the content. `scatter3d(data: "points.txt")` reads one `x y z` point per line. Or from CSV: `csv: "x,a,b\n1,2,3"` or `csv-file: "data.csv"` (first column is the x axis or the categories, other columns are series; `columns: [...]` picks some).

## Chart properties

`type` (default series type or a whole-chart type), `title`, `categories`, `legend` (`top`, `bottom`, `right`, `none`), `stack` (`stack` or `percent`), `horizontal`, `data-labels`, `label-format` (printf, e.g. `"%.1f"`), `bar-gap`, `palette`, `color-map` (`viridis`, `plasma`, `magma`, `inferno`, `coolwarm`, `rdbu`, `turbo`, `gray`, `heat`), `chart-font-size`, `grid-color`, `axis-color`, `text-color`, `chart-background`, `grow-duration` (marks grow after the chart's click group, seconds).

Axes `x`, `y`, `y2` take `-label`, `-min`, `-max`, `-scale` (`linear`, `log`, `time`), `-grid`, `-ticks`, `-zero`, `-reverse`; for example `y-scale: "log"`, `x-label: "hours"`.

## Whole-chart types

`type: "pie" | "donut" | "radar" | "polar" | "heatmap" | "treemap" | "funnel" | "gauge" | "sparkline" | "histogram" | "waterfall"`.

- pie, donut (`hole:`), treemap, funnel, gauge (`gauge-min`, `gauge-max`), sparkline: `categories` and `values`.
- radar, heat map: one `series` per polygon or row, `categories` for the spokes or columns.
- polar: `series(x: [degrees], y: [radius])`.
- histogram: raw samples, `bins:`; waterfall: deltas, `totals: [indexes]` marks the bars that are totals.

## Annotations

`hline(at:, text:, color:)`, `vline`, `hband(from:, to:)`, `vband`, `label(x:, y:, text:)` (callout to a point), `trend(series: 0)` (least squares line with its equation and R²), `moving-average(series: 0, window: 3)`.

## Limits

A chart that is too small for its text, or whose x labels mostly overlap, logs a layout warning (`chart: ...`).


Classes cannot yet style the parts of a chart separately (use the colour properties above); value morphs between two data states and axis tick formats other than the automatic ones are not available; the Smith chart stays in the `rf` extension.
