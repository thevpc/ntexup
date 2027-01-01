# Property Reference

The complete list of node properties observed in ntexup.

## Size

| Property | Values | Description |
|----------|--------|-------------|
| `size` | `n` or `(w,h)` | width & height / single value |
| `width` / `height` | number | single dimension |
| `font-size` | number or `%P` | font scale |

## Position

| Property | Values | Description |
|----------|--------|-------------|
| `at` | anchor word | `center`, `top`, `top-left`, `bottom-right`, ... |
| `position` | `(x, y)` | absolute coordinates |
| `origin` | `(x,y)` or anchor | element reference point (`left`, `center`, `top-left`, ...) |

## Font & Text

| Property | Values | Description |
|----------|--------|-------------|
| `font-family` | string | font family (`monospaced`, ...) |
| `font-size` | number or `%P` | font size |
| `font-bold` | bare flag | bold |
| `font-italic` | bare flag | italic |
| `font-underlined` | bare flag | underline |
| `color` | color | text color |
| `text-wrap` | `wrap`/... | wrapping |
| `reveal-easing` | `linear` (default), `ease-in`, `ease-out`, `ease-in-out`, `step` | easing of the enter wipe (`wipe-duration`, after `reveal-after`); see the motion timeline specification in the roadmap folder |
| `motion` | `full` (default), `reduced`, `instant` | on a page or any component: the most motion this deck plays; the nearest declaration applies. A viewer setting (`--motion`, `NTEXUP_MOTION`) can only reduce it further. See the motion timeline specification |
| `transition` | `none` (default), `fade`, `slide-left`, `slide-right`, `slide-up`, `slide-down` | on a page: how the window arrives at it from the previous page (played in reverse when going back). Independent of the effects inside the pages |
| `transition-duration` | seconds (default 0.4) | length of the page's transition |
| `transition-easing` | as `reveal-easing` (default `ease-in-out`) | easing of the page's transition |
| `reveal-effect` | `wipe` (default), `fade`, `slide-up`, `slide-down`, `slide-left`, `slide-right` | how the component enters; a slide moves from the named side's opposite into place (`slide-right` arrives from the left) and fades in. Layout is the final one in every frame |
| `reveal-distance` | number (percent, default 25) | how far a slide starts from its place, as a share of the component's own width (left, right) or height (up, down) |
| `reveal-children` | `together` (default), `delay`, `step` | on a container: reveals its children in order without numbering them. `delay`: child *i* starts `i x reveal-stagger` seconds after the first. `step`: each child has its own click, in document order, nested sequences continuing the numbering. A table's children are its body rows (the header stays). A child that sets `reveal-step` or `reveal-after` itself is left out |
| `reveal-stagger` | seconds (default 0.3) | gap between children of a `reveal-children: delay` container |
| `reveal-skip` | number (default 0) | leading children a `reveal-children` sequence leaves out; they show from the start |
| `text-fit` | `none` (default), `shrink` | `shrink` reduces the font until the text fits its sized box (`size`, `width`/`height`, minus padding); a text with no box is left alone. Never below `min-font-size`. |
| `min-font-size` | size, as `font-size` | floor of `text-fit: shrink`; default 60 % of the font size. When even the floor does not fit, the text is drawn at the floor and the layout check reports it. |
| `text-align` | `start` (default), `end`, `left`, `center`, `right`, `justify` | alignment. `start` is the left edge under `dir:ltr` and the right edge under `dir:rtl`; `end` is the opposite; `left`/`right` are always physical |
| `dir` | `ltr` (default), `rtl`, `auto` | base direction of text, inherited. `rtl` starts lines at the right edge and orders mixed Arabic/Latin lines by the Unicode bidirectional algorithm; `auto` takes the direction of the first strong character. It also mirrors the layout of `grid`, `row`, `col`, `ul`/`ol` and `table` (see `mirror`) |
| `mirror-position` | `true`, `false` (default) | inherited. Under `dir:rtl`, reflects the box computed from `position`, `origin` and `size` across the parent's box, for the node and its descendants. Themes set it on their pages; `mirror:false` switches it off for a subtree |
| `flip-x` | `true`, `false` (default) | not inherited. Draws the node and its children mirrored left to right about the middle of its own box; for decorative polygons, curves and pictures. Do not put text in it |
| `locale` | language tag (`ar`, `ar-MA`, `fr`, `en`) | inherited. The language of the text a component generates (legends, headers, titles) and of `t()` lookups on that node. Strongest first: this property, the `--locale` option, the deck variable `locale`, `en`. Messages come from `messages.<language>.tson` next to the deck and from each extension's own bundles |
| `mirror` | `true` (default), `false` | inherited. Under `dir:rtl`, `mirror:false` keeps a container (and everything inside it) laid out left to right: a diagram, a plot, a grid of figures. Has no effect under `ltr` |
| `digits` | `latin` (default), `arabic-indic`, `auto` | digit shapes, inherited. `arabic-indic` shows 0-9 as ٠-٩; `auto` does so under `dir:rtl` |
| `font-fallback` | list of families | tried in order for characters `font-family` cannot display (default `["Noto Sans Arabic", "DejaVu Sans", "SansSerif"]`); italic is dropped when a fallback font has none. A character no font can draw is reported by `check` |
| `letter-spacing` | number | letter spacing |

## Colors

| Property | Values | Description |
|----------|--------|-------------|
| `color` | color / `#hex` | text color or contour of polygon shapes |
| `background` | color / `#hex` | fill color |
| `background-color` | color / `#hex` | fill color (2.5D solids: cylinder, donut, pie) |
| `line-color` | color / `#hex` | grid/stroke color |
| `contour-color` | color / `#hex` | 3D wireframe color |
| `grid-color` | color / `#hex` | grid line color |

## Drawing

| Property | Values | Description |
|----------|--------|-------------|
| `stroke` | `dashed` / `basic(width:, dash:, cap:)` / `hand(width:, roughness:, passes:)` / number | stroke style. `hand` traces the outline like a marker (`roughness` 1 calm, 3 shaky; `passes` 1 to 4, default 2). `hand`, `sloppy` and `wobble` are deterministic: the same shape is drawn the same way on every render |
| `draw-contour` | bare flag | draw outline |
| `draw-grid` | bare flag | draw grid lines |
| `dash` | pattern | dash pattern |
| `round-corner` | number | corner radius |
| `shadow` | `{distance:(x,y), radius:, color:}` | drop shadow |
| `fill` | boolean | filled flag |
| `theed` / `raised` | flag | visual effect |

## Spacing

| Property | Values | Description |
|----------|--------|-------------|
| `margin` | `n` / `(h,v)` / `(t,b,l,r)` / `[h,v]` | outer spacing |
| `padding` | `n` / `(h,v)` / `(t,b,l,r)` | inner spacing (content box) |

## Layout (grid)

| Property | Description |
|----------|-------------|
| `columns-weight` | `[w1, w2, ...]` column expansion weights; positive entries override child weights |
| `rows-weight` | `[h1, h2, ...]` row expansion weights; positive entries override child weights |
| `col-weight` / `row-weight` | positive per-cell weight for one axis |
| `gap` / `col-gap` / `row-gap` | space between the tracks of a `grid`, `row` or `col`: pixels or units, a plain number is a percentage of the grid; `col-gap` and `row-gap` override `gap` per axis; default `0` |
| `allow-overlap` | `true` (or the bare flag) lets the component and everything inside it overlap other components without a `--check-layout` warning; nearest declaration wins, default `false` |
| `at` (on a `cell-fit` child) | places the compact child inside its slot: `center`, `top-left`, `bottom-right`, ... |
| `grid-weight` | positive per-cell weight for both axes; used when the matching axis weight is absent |
| `colspan` | columns a cell spans |
| `rowspan` | rows a cell spans |
| `draw-grid` | draw grid lines |

## Source Code

| Property | Description |
|----------|-------------|
| `source-primary/keyword/string/comments/number/separator-color` | token colors |
| `source-<token>-font-bold/italic/underlined` | token fonts |

## 3D

| Property | Description |
|----------|-------------|
| `transform` | `{ rotate(to:(x,y,z), angle:), scale:, translate() }` |
| `faces` | `{ top:, bottom:, front:, back:, left:, right: }` |
| `meridians` / `parallels` | sphere tessellation |
| `radius` | sphere radius `(x,y,z)` |
| `turns` | helix turns |

## Solid / Chart (2.5D)

| Property | Description |
|----------|-------------|
| `inner-radius` | donut inner radius |
| `start-angle` | donut/pie start angle |
| `extent-angle` | donut/pie sweep |
| `ellipse-height` | cylinder cap ellipse height |
| `segment-count` | cylinder segment count |

## Lines / Curves

| Property | Description |
|----------|-------------|
| `from` | start point (or angle for `arc`) |
| `to` | end point (or angle for `arc`) |
| `ctrl` | quadratic curve control point |
| `ctrl1` / `ctrl2` | cubic curve control points |
| `start-arrow` | `simple()`, `triangle()`, `triangle-full()`, `oval()`, `oval-full()`, `rectangle()`, `rectangle-full()`, `diamond()`, `diamond-full()`, `none` |
| `end-arrow` | same as `start-arrow` |
| `arrow` | sets both arrows at once (unless `start-arrow`/`end-arrow` is given) |
| `points` | polyline points as percentages of the polyline box (`((x1,y1), (x2,y2), ...)`); use the `%P` suffix on a coordinate for a percentage of the page/slide |
| `via` | connector waypoints in the parent's coordinate space |
| `route` | connector route: sharp/polyline (default), orthogonal, or rounded; see the Connector table for aliases |
| `bend-radius` | rounded-route corner radius (default `12`), reduced to fit short adjacent segments |
| `label` | line/polyline/curve/connector label: string or `{text, position, offset, color, font-size, bold, italic, font-family}`; connectors place it along the final route |
| `flow` | flow animation: `dots(count, size, period, speed, reverse, color, static: hide)`; connectors follow the final route |

## Connector

| Property | Description |
|----------|-------------|
| `from` | named node reference `"name"`, `"name@side"`, `"name@edge(percent)"`, `"name@radial(degrees)"`, or a free `(x,y)` point in the parent's coordinate space |
| `to` | same as `from` |
| `via` | optional waypoints in the parent's coordinate space; routing determines how they are joined |
| `route` | case-insensitive mode: sharp/polyline (`straight`, `direct`, `line`, `none`, `auto`, `polyline`, `sharp`; default `auto`), orthogonal (`orthogonal`, `ortho`, `right-angle`, `elbow`), or rounded (`rounded`, `curve`, `curved`) |
| `bend-radius` | rounded corner radius (default `12`); each waypoint change of direction is rounded, with the radius reduced near short segments |

Endpoint names may be dotted (`"block.node"`) to select a node inside a named ancestor.
A bare name (or `@auto`) aims its border anchor toward the other endpoint, or toward the
first/last `via` point when present. `top/right/bottom/left(percent)` selects a point on
that edge; percentages run clockwise from the top-left and must be in `0..100`.
`radial(degrees)` uses clockwise-positive local angles (`0` right, `90` down) and
intersects the transformed layout outline. Explicit anchors also guide the opposite
automatic anchor. Hidden endpoints suppress the connector silently; unresolved names
and malformed parametric anchors log a warning.

Routing is waypoint-based and does not avoid obstacles or choose alternate corridors.
Unsupported route names warn and fall back to sharp waypoint routing. Painting, arrowheads,
labels, flow, debug bounds, and render dumps share the final routed geometry; label
`position` and flow distance are measured along that geometry, including rounded bends.

## Plot

| Property | Description |
|----------|-------------|
| `x` | sampler `dtimes(start, stop, count)` |
| `f(x)` | function expression (trace property) |
| `title` | trace label (plot or trace property) |

## Automation / Control

| Property | Description |
|----------|-------------|
| `include(...)` | include files |
| `import(...)` | import extensions |
| `@define` | define components |
| `for(i: ...)` | loop |
| `if(...)` | conditional |

## Async Computation

| Property | Description |
|----------|-------------|
| `pending` | `true` or a string/object: static placeholder instead of the node. A name, as in `pending: myResult`: shows an animated label until that computation finishes, then the node |
| `pending-text` | text of the animated label, or `false` to hide it |
| `pending-color` | text color of the animated label |
| `pending-background` | background of the animated label |

A plot waiting on a solver shows this label by itself. In `show`, a corner badge also lists what is still running, on every slide.

## Document/Theme Variables

| Variable | Description |
|----------|-------------|
| `documentColors[i]` | 12-color palette |
| `documentColorAccent` | active palette index |
| `documentSurface` | panel color |
| `documentLine` | line color |
| `documentTitle` / `documentSubtitle` / `documentAuthor` / `documentDate` / `documentVersion` | cover metadata |
| `documentShowRunningTasks` | `false` hides the running-tasks badge in `show` |

## Architecture and network properties

| Property | On | Meaning |
|---|---|---|
| `zone` | any graph vertex | name of the zone box the vertex belongs to |
| `kind`, `state`, `then-state`, `then-step`, `badge`, `sublabel`, `encrypted`, `accent` | `node` | stencil, state ring and decorations |
| `label-size`, `sublabel-size`, `badge-size` | `node` | factors (default 1) on the automatic text sizes; text wider than the card always shrinks to fit |
| `protocol`, `port`, `bandwidth`, `encrypted`, `bidirectional`, `state` | `connector` | link vocabulary (label, colour, padlock, arrows, dashed when down) |
| `shape`, `once` | `flow` | marker shape (`packet`, `square`, `diamond`, `arrow`, `circle`); one crossing per click |
| `graph-layout: star` | `graph` | hub-and-spoke layout |

See [Architecture and network diagrams](31-architecture-diagrams.md).

The properties `dir`, `mirror`, `digits`, `font-fallback` and `locale` are explained with examples in [Languages and directions](33-languages-directions.md).
