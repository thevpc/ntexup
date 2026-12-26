# Style property audit

[Presentation roadmap](README.md) · STYLE-02

A renderer that reads a value directly from the node can miss a role, class or scoped rule. For appearance, use `NTxValue.of(ctx.computePropertyValue(name))` in the renderer. Resolve geometry from the same computed values during measurement and painting. A helper that only receives a node needs the computed values passed in by its caller or access to the appropriate resolution context.

## How to repeat the audit

From the engine repository, review the following matches and follow any helper receiving a variable property name back to its callers.

```sh
rg -n -g '*.java' -g '**/src/main/**' '\.(getPropertyValue|getProperty|ofProp)\(' core/ntexup-engine extensions
```

The scan covers direct node access and the convenience wrapper in production Java. Exclude comments. A raw lookup can be a presence check, a compiler operation or a read of an already resolved node. Confirm a visible difference with a focused rendering test before changing behavior. The list below records candidates for testing.

## Properties to check by renderer

- **Text, equations and lists — STYLE-03.** The text and equation builders read source text directly. The list helper reads size, colors and text in diagnostic output. Compare actual measured line breaks and painted text for the same inherited font, line spacing and padding. Check inline code and equations at the wrapping boundary.
- **Grid and table — STYLE-04 and LAYOUT-03.** Grid construction checks for explicit row and column counts when inferring dimensions. The table builder reads columns, spans and column positions during model expansion and measurement. Verify styled dimensions reach both stages. Resolve any span that affects placement before assigning row and column selectors. A cell cannot select itself by the coordinate its own span would change.
- **Scoreboard and progress — STYLE-04.** The scoreboard style helper reads appearance through a node passed to its typed readers. Trace colors, sizes, fonts and formatting to the computed theme. Progress view and monitor read the skin during setup and rendering. Check both paths with the same role.
- **Lines, curves and connectors — STYLE-05.** Check flow on straight lines, polylines, quadratic and cubic curves and connectors. Test connector route, via points and bend radius together with arrow base and head geometry. Keep authored endpoint references stable when changing a theme. Confirm the resolved path agrees with the geometry index used by labels and connectors.
- **Polygons and 3D scenes — STYLE-05.** Check aspect preservation, mesh visibility and precision, fill, contour, scene size, camera and transforms. Inspect shared 3D readers that accept an arbitrary property name. Resolve visual transforms before calculating bounds. Verify a diagram built from the same points and camera under two themes.
- **Images, diagrams and media — STYLE-05.** Image, equation and PlantUML builders read their source values directly. Check sizing, cropping, alignment and decoration with fixed source assets. Other components using computed helpers still need the visual comparisons in the roadmap.

## Direct reads to retain

- **Authored content.** Text values and files, image sources, equation and diagram source, table headers and body data, labels, scoreboard entries and source format determine what the author supplied. Changing a theme should preserve that material.
- **Geometry data.** Point arrays, control points, endpoint identifiers, region outlines, polygon holes, primitive counts and arc endpoints describe the object being drawn. Keep the authored geometry as input when applying a visual transform. Revisit parameters used for both data and decoration with a separate example for each use.
- **Execution and identity.** Compiler assignments, pending state, registry names, geometry identifiers, import paths and source serialization need the original declarations for evaluation, lookup and round trips. Debug output that explicitly reports an authored value also needs that value.
- **Progress state.** Values, elapsed and estimated times, selection, aggregation weights and completion actions determine application state. Skin selection controls how the state appears.
- **Parser and layout bookkeeping.** Testing whether an author supplied a dimension or a rotation supports default insertion and source diagnostics. Retain that check where the question concerns explicit syntax. Use the computed dimension to lay out the component.

## Regression check

`TestShapeStyles` compares rendered images for direct properties, a class, a role and a local override. It also measures the red and blue areas of a 3-to-1 chart. Use the same comparison for each migration and add a family-specific assertion so an empty or default rendering cannot pass by equality alone.
