# What the hadruwaves extensions can take from the engine now

Written 2026-12-27 after the chart, architecture, 3D and circuit work. The external repository
(`ntexup-hadruwaves-extensions`) was **not** changed: `compat-check.sh` renders its showcase before and after every engine change and
stays green (COMPAT OK), so adoption can be done one class at a time, each step guarded by it. Solver extensions (qucs, openems, getdp,
scuffem, palace, hadruwaves, mw-simulator) are out of scope on purpose.

| Extension code | Engine feature that now exists | How to adopt | Size / risk |
|---|---|---|---|
| `rf.chart.SmithChartPainter`, `CircleGeometry`, `SmithTransform` | `chart` layer (`NTxChartSupport.paint`, `ChartPainter`, scales, legend, theming, grow animation) | Keep the Smith grid as a projection that maps (Re Γ, Im Γ) to the unit disc and draw curves, markers and labels with chart marks; add a `smith` type to `OtherCharts` (it already has `polar`) | Large; pixel changes unavoidable, so regenerate `compat-reference.md5` deliberately |
| `rf.plot.RectPlot`, `SParameterPlotBuilder` (**done 2026-12-27**: draws through the chart layer by default, `renderer: "classic"` keeps `RectPlot`; other `RectPlot` users remain) | `chart` with `line` series, log/linear axes, `y-format`, annotations (`hline`, `vline`, `label`) | Build a `ChartSpec` from the Touchstone data and call `NTxChartSupport.paint` | Medium; keeps the same data code |
| `antennas.phys.ColorRamp`, `FieldColorBarBuilder` (**done 2026-12-27**: `color-map` on `field-colorbar` and `wave-field`) | `NTxColorMaps` (viridis, plasma, magma, inferno, coolwarm, rdbu, turbo, gray, heat), `chart` heat map with a colour scale | Offer `color-map: "viridis"` next to the existing `low-color`/`high-color`; map `wave-field` intensity through `NTxColorMaps.at` | Small |
| `rf.chart.ChartProps.fontSize` (relative size with a readable floor) | `ChartSpec.fontSize` from the box (`chart-font-size` to override) | Nothing to move; align the floor formula so rf and chart look alike | Small |
| `rf.math.Complex`, `MatchingSolvers`, Touchstone/CSV reading in `rf.data.SweepData` | `chart` CSV source (`csv:`, `csv-file:`), circuit AC analysis (complex MNA) | A shared `ntexup-lib-data` was **not** created: the readers are tied to rf types; extract them when a second consumer needs them | Medium |
| `FilterLayoutBuilder`, `SmithCircuitBuilder`, `DirectionalCouplerBuilder`, `WilkinsonBuilder` schematics | `circuit` symbols (`Symbols`: resistor, capacitor, inductor, sources, ground, transformer...) and wires | Draw the lumped parts with `Symbols.draw`; transmission-line stubs stay private | Medium; `Symbols` is package-private today, make it public first |
| `antennas.DipoleCurrentBuilder`, `WaveFieldBuilder`, `RadiationPatternBuilder` animation loops | `clock` variable and `NTxReveal.localSeconds`, `spin` for 3D | Drive the phase from `ctx.pageElapsedSeconds()` (they already do) or `clock`; use `renderer: "raster"` for `antenna-3d-pattern` surfaces | Small to medium |
| Dimension lines, callouts, labelled arrows in antenna and microstrip drawings | `chart` annotations (`label`, `hline`), architecture `zone` boxes, connector `label` | Engine-wide annotation components are not built yet | Open |

## Known baseline issues in the external showcase (not caused by engine changes)

- `scene3d` pages fail with `NoClassDefFoundError: ...NTxNodeBuilderContextImpl` unless `import("shapes3d")` comes before the extension imports in `main.ntx` (an extension imported by full id before `shapes3d` is loaded in a loader that does not see the engine's `ext` package). `compat-check.sh` injects the import in a temporary copy.
- Pages `0040`-`0043` report 26 `unexpected token ';;'` errors: a `;` between declarations in inline `styles` blocks. Use a newline or a comma.

## Compat check and the Nuts jar cache

Nuts keeps the installed engine jars in `~/.local/share/nuts/lib/ws/default-workspace/id/net/thevpc/ntexup` (by id, not by content). Purging only `~/.cache/nuts/...` leaves them stale, so `nuts ntexup` keeps running an old engine while `mvn` tests use the new one. `compat-check.sh` now purges both and re-installs `ntexup` from `~/.m2`. The reference hashes were regenerated on 2026-12-27 with a verified fresh engine (the earlier ones came from a stale one; the pages look right).
