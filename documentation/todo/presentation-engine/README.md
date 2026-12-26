# NTeXup presentation roadmap

**Next up — GRAPH-02.** Obstacle-aware connector routing (section 8). LAYOUT-01 starts section 3.

This checklist tracks the working tree. Mark an item `[x]` when its acceptance check passes. Add the test name, example or command that proves it on the same line. Keep partial work open and record the specific remaining case. When a decision rules out an optional feature, record the decision and retire its conditional task. Update this file in the same change as the work.

## 1. Authoring and layout baseline

- [x] **TABLE-01** Accept one header row as a flat array and multiple rows as nested arrays. Check both forms in the table showcase.
- [x] **TABLE-02** Split flat body data by header width, then explicit column count, with a single row as fallback. Preserve nested rows. See the table extension's model examples.
- [x] **TABLE-03** Render text and components from model cells and flow children. Exercise mixed component cells in `0060-component-cells.ntx` in the documentation deck.
- [x] **TABLE-04** Allow cell content to carry its own span, padding and alignment. Check the component examples in `0060-component-cells.ntx`.
- [x] **GRID-01** Support opt-in minimum sizing for the whole grid, individual rows and columns, and each cell's content. Exercise `grid-fit`, `row-fit`, `col-fit` and `cell-fit` in `TestGridWeight`.
- [x] **GRID-02** Distribute surplus space using weights supplied on children or through styles. Check default sizing and weighted tracks in `TestGridWeight` and `0167-grid-styles.ntx`.
- [x] **STYLE-00** Resolve roles, ordered classes, scoped rules and inline overrides. Check precedence in `TestStyleSystem` and `0166-style-classes.ntx`.
- [x] **SELECT-01** Select individual, odd and even rows and columns in grids and tables. Check body striping separately from headers in `0168-stripes.ntx` and `0070-style-stripes.ntx`.
- [x] **DEBUG-01** Show which rule supplied a computed property with `--dump-styles`. See `0169-style-winners.ntx`.
- [x] **THEME-01** Render shared content with handout, projection and presenter styles. See `examples/role-themes/` and `0171-theme-switch.ntx`.
- [x] **CHECK-01** Detect page overflow, text overflow and overlapping line boxes with `--check-layout`. Verify strict mode and JSON diagnostics with `TestRenderBackends` and `0170-layout-check.ntx`.
- [x] **MOTION-01** Group reveals by step, support timed reveals and wipes, and reserve space for hidden content. See `TestCascadeAnimation` and `0172-click-groups.ntx`.
- [x] **PLAY-01** Open source decks and packaged `.ntxp` presentations through the show, play and open commands. See the [CLI reference](../../user-guide/25-cli-reference.md) and `TestNtxpContainer`.
- [x] **EXPORT-01** Exercise interactive HTML and packaged playback plus final-state static rendering. See `TestHtmlStaticExport`, `TestNtxpContainer` and `TestRenderBackends`.
- [x] **DOC-01** Demonstrate class composition, selectors, precedence, theme switching, layout checks and click groups in the showcase. The last recorded strict layout pass covered 58 pages with zero warnings.

## 2. Make appearance controllable from styles

Completion test for each component family — render the same content with direct properties, a class and a role. Compare geometry and pixels, then check that an inline override wins and that an unstyled deck keeps its defaults.

- [x] **STYLE-01** Resolve cylinder, donut and pie appearance through the cascade. `TestShapeStyles` passed three pixel comparisons covering classes, roles, inline overrides and weighted slices. A one-page PDF smoke test rendered with zero engine errors and warnings.
- [x] **STYLE-02** Inventory direct property reads in the engine and extensions. See the [renderer audit](style-reads.md) for content, early layout inputs, remaining presentation work and the command to repeat the scan.
- [x] **STYLE-03** Verify typography, wrapping, padding and alignment in text, source code, lists and equations. All five `TestTextStyles` tests passed, including item overrides, blank lines and padded equation alignment. Visually checked the typography PDF.
- [x] **STYLE-04** Pass typography from grids, lists, rows and table cells to their contents while keeping local overrides. Resolve scoreboard appearance and progress skins through styles. Five `TestContainerStyles` tests passed for nested grids, flat and component cells, selector precedence, scoreboard themes and progress skins. The percentage-font regression in `TestRenderBackends` passed.
- [x] **STYLE-05** Cascade coverage for diagrams, connectors, shapes, charts, images and media. Evidence, all in `TestShapeStyles` unless noted: `lineFamilyAppearanceFollowsTheCascade` (line, polyline, quad and cubic curves); `connectorRouteAndArrowFollowTheCascadeWithFixedEndpoints` (route, via, bend radius, arrow, ink; endpoints fixed); `TestConnectorDeck.flowAnimationFollowsTheCascadeWithFixedEndpoints` and `connectorFlowStaticFrameFollowsTheCascade` (flow from role, class and override); `basicShapesAppearanceFollowsTheCascade` (14 flat shapes); `arcAndArrowAppearanceFollowTheCascade`; `solids3dAppearanceFollowsTheCascade` (prism, pyramid, uvsphere); `lines3dAppearanceFollowsTheCascade`; `polygonTriangleAndHelix3dFollowTheCascade`; `otherDiagramTypesFollowSizeFromTheCascade` (mindmap, wbs, regex, gantt, ebnf, chen, nwdiag, wireframe, ditaa) with `uml` and `plot2d` in `plotInkAndDiagramBoxFollowThemeAndOverride`; `imageSizeAndAspectFollowThemeWithTheSameAsset` (png, gif, svg); scoreboard, progress and equation under STYLE-03/04. Multi-line PlantUML sources must use `"""` blocks, since an escaped `\n` reaches PlantUML as one line and returns its random error page. Known gaps, not defects of the cascade: animated flow frames are driven by wall-clock page time, so only the static frame is compared (comparing animated frames needs an injectable clock); the 3D `arc` builder registers the node name `line`, the same as the 3D line, so it cannot be addressed by name; `chronology` produced a PlantUML error page for every syntax tried on 1.2024.5 and is left out. `chen` now defaults to the pure-Java smetana layout so no diagram needs an installed Graphviz.
- [x] **STYLE-06** Publish the property coverage list and guard against new direct reads of styleable properties. See [style-coverage.md](style-coverage.md). `TestStyleDirectReads` compares per-file direct-read counts with the reviewed baseline `style-direct-reads.txt` (52 files). Verified by adding a read to `NTxPieBuilder`, which failed the test with the fix instructions, then reverting it. The extension API (`computePropertyValue` versus raw reads) is documented in developer guide section 4.8 and in the user guide's extension chapter.
- [x] **DEBUG-02** Extend style inspection with the inherited source, scope, class or role and overridden candidates. `NTxEngine.computeStyleCandidates` returns every declaration that competed for each property, winner first, with kind (inline, class, rule, default), scope (declaring node) and rule. `--dump-styles` adds `kind`, `scope` and an `overridden` list to each property. `TestStyleInspection` covers a nested text whose winning rule comes from the document-level `styles` block, an inline value that beats a class, a base-class attribution, agreement between the reported winner and the value renderers read, and the dump output. Class and role candidates are attributed to the declaring class rule; the scope of an inherited class is the ancestor that declares it.
- [x] **SELECT-02** Combined position selectors. `first`, `last`, `odd`, `even` and quoted `"an+b"` work on both axes of `grid-cell`, `table-cell`, `table-header` and `table-footer`, and as `row:` of `table-row`. Grid and table builders publish the extent (`section-rows`, `col-count`) so `last` resolves. `TestPositionSelectors` (9 tests) covers grid first/last/periodic, an incomplete final row, column and row spans, nested grids, body rows, header and footer sections and mixed axes. Indexing rules for spans, nested grids and incomplete rows are in the styling guide under "Position selectors". The grid now places every child before publishing positions, so `last` sees the final extent. The whole `ntexup-test` module passes (165 run, 3 skipped as before). Found and fixed on the way: `name(params) { ... }` rules (`grid-cell(col: 2) { ... }`, `table-row(row: odd) { ... }`, `table-cell`, `table-header`, `table-footer`) written directly in a top-level `styles` block were rejected as an invalid style rule, so the guide's statement that a top-level block targets every grid and table was false; they parse now (`TestPositionSelectors.topLevelStructuralRulesTargetEveryGridAndTable`). The shipped decks and templates only used the class-nested or `name(params): { }` forms, so none of them changes. Still open: a flat `footer-data` array is silently ignored (footers need nested rows), which belongs to TABLE-05.
- [x] **THEME-02** Reusable theme values for color, typography, spacing and motion. A theme value is a scoped variable (`=`, or `:=` for an overridable default) and `token("name", fallback)` reads it from style rules and node properties; rules that use it are resolved when compiled, in the scope that declares them (`NTxThemeValues`, `NTxFunctionToken`). `TestThemeValues` (10 tests) renders one shared quiz lesson with a handout and a projection value set and compares color, font size, padding and `reveal-after`, checks that authored content is identical, that `:=` defaults yield to earlier values, that a local override stays inside its group (styles and properties), that a missing value uses the fallback or warns and drops only that declaration, that self and mutual references end as missing values, and that decks without `token(` are untouched. Decision: values are evaluated at assignment, so cycles cannot occur and no lazy value registry was added; override a base value before the values derived from it. Full `ntexup-test` module passes (176 run, 3 skipped as before). Documented in the user guide under "Theme values in styles". Still open: bare variable names in styles are not resolved (only `token(...)`), and the shipped templates (`ntexup-templates`) have not been moved onto `token(...)` yet; that belongs to THEME-03.
- [x] **THEME-03** One network-design lesson as a handout, a projected lecture and a group exercise, changing only the theme. `test/ntexup-test/src/test/resources/network-lesson/` holds `content.ntx` (three pages) and `styles.ntx` (rules that read `token(...)`), shared by `handout.ntx`, `lecture.ntx` and `exercise.ntx`, which differ only in their value lines (colors, sizes, spacing, columns, `reveal-after`, `hide-answers`). `TestNetworkLessonThemes` (2 tests) checks that the texts of every page are identical in the three builds, that computed color, size, padding, reveal and `disabled` differ pairwise, and spot-checks the intent (lecture large and timed, exercise hides answers, handout shows them). Not covered: pixel or PDF comparison of the three builds, and the shipped `ntexup-templates` themes still use plain variables rather than `token(...)`.

## 3. Settle layout semantics before adding syntax

**Proposed rule for discussion.** A cell can size its own content independently on either axis. A shared column needs one width across all rows. A shared row needs one height across all columns. For example, a short label can stay centered at its natural width while a longer label below it determines the column width. Keep constraints on the component or in a style. Keep minimum sizing opt-in.

- [ ] **LAYOUT-01** Compare the current grid and row/column containers against three cases — a compact label and expanding value, a wrapping toolbar, and a two-row diagram with aligned columns. Document which cases need independent flow and agree on the design before adding properties.
- [ ] **LAYOUT-02** Specify conflict resolution for minimum size, fill, explicit size and weight on the same track. Include two different cells requesting different behavior, spanning cells and zero available space. Capture expected rectangles in tests.
- [ ] **LAYOUT-03** Verify styled spans resolve before placement. Apply coordinate selectors after placement and report circular placement requests with a source location.
- [ ] **LAYOUT-04** Check compact cells inside stretched tracks, nested grids, narrow wrapped text and multi-track spans. Verify legacy decks retain their original positions with all new options omitted.
- [ ] **LAYOUT-05** Compare table sizing to grid sizing using equivalent model and child inputs. Close agreed gaps in cell, row, column and whole-table fitting with the same style vocabulary.
- [ ] **LAYOUT-06** If LAYOUT-01 identifies a need for flexible flow, implement the agreed grow, shrink, wrap and alignment behavior. Test each axis, constrained space and nested components.
- [ ] **TABLE-05** Test mixed flat and nested inputs, incomplete final rows, multirow headers with spans, empty bodies and repeated compilation. Document error or fallback behavior for each.
- [ ] **TABLE-06** Define overflow behavior for long tables. Verify repeated headers and row grouping across page breaks, including the case of a single row taller than the available area.

## 4. Make layout problems easy to find

- [ ] **CHECK-02** Include the input file, source line, page, component path, expected bounds and measured bounds in text and JSON reports. Test diagnostics from included files and reusable components.
- [ ] **CHECK-03** Account for clipping, rotation, transformed groups and nested padding. Add paired examples where the same geometry is intentionally clipped and accidentally cut off.
- [ ] **CHECK-04** Detect unintended diagram and component overlaps. Give authors a scoped way to allow deliberate overlays and test that unrelated warnings still appear.
- [ ] **CHECK-05** Calibrate tolerances across page sizes, font metrics and output resolutions. Check that small rounding differences pass and visibly clipped labels fail.
- [ ] **CHECK-06** Agree on opt-in overflow policies for text. Test wrapping, minimum readable size and a diagnostic when content cannot fit.

## 5. Author motion through themes

Use one shared lesson to test every effect through a role, a class and a direct override. Require deterministic forward, backward and replay behavior.

- [ ] **MOTION-02** Specify the timeline for enter, emphasis and exit effects, including duration, delay, easing and the visibility of each step. Define the initial frame and the printable frame.
- [ ] **MOTION-03** Add fade and directional movement with a stable layout. Check start, midpoint and end frames in the renderer and HTML player.
- [ ] **MOTION-04** Support simultaneous and sequential effects, staggered children and nested groups. Demonstrate revealing table rows in order from a style without numbering every row.
- [ ] **MOTION-05** Handle rapid clicks, reverse navigation, page jumps and replay. Verify that an old timer cannot change the newly displayed page.
- [ ] **MOTION-06** Add reduced-motion and instant playback settings. Verify that all information remains reachable through the same navigation steps.
- [ ] **MOTION-07** Define slide transitions independently of component effects. Verify cancellation and backward navigation across consecutive animated pages.
- [ ] **EXPORT-02** Offer an opt-in static export of each reveal step. Verify page order, labels and final-state defaults for PDF and images.
- [ ] **EXPORT-03** Compare source, packaged and HTML playback at identical cue positions. Check fonts, embedded assets, connector flow and nested animations offline.

## 6. Expand the player after engine verification

- [ ] **PLAY-02** Run a live desktop smoke test for source and packaged input. Verify full screen, keyboard navigation, back, replay, resize and exit on a projector.
- [ ] **INK-01** Add a presenter overlay with marker, straight line and editable curve tools. Verify dragging, stroke width, color and pointer alignment after resizing and zooming. See the [annotation design](../rt-annotations/README.md).
- [ ] **INK-02** Add undo, redo, erase and clear for the current page. Verify annotations stay attached to the correct slide through navigation and replay.
- [ ] **INK-03** Define session persistence and explicit saving. Verify a clean export and an annotated copy can both be produced from one session.
- [ ] **PLAY-03** Add presenter view with notes, current and next slide, next cue and timer. Test audience and presenter windows on separate displays.
- [ ] **PLAY-04** Verify keyboard-only use, shortcut discovery, focus recovery and readable controls at classroom projection sizes.

## 7. Documentation and release checks

- [ ] **DOC-02** Add a runnable showcase comparison for every completed style family. Show the source rule, its visible effect and one override using the same content.
- [ ] **DOC-03** Demonstrate independent cell sizing and shared track sizing side by side. Include a spanned cell, a nested grid and a wrapping example if approved.
- [ ] **DOC-04** Add a motion gallery with cue instructions, a reduced-motion variant and static output examples. Demonstrate live annotations once INK-01 is available.
- [x] **VERIFY-01** The offline Maven reactor passed `verify` with 229 passing tests, zero failures, zero errors and three skipped tests. The skips were two pending cascade suites and the optional comparison with external benchmark decks. The standalone `TestStyleSystem` run passed all 202 assertions.
- [x] **VERIFY-02** Changed seven showcase slides and their code examples to use comma-separated properties. The strict layout check passed all 58 pages with zero errors and warnings using the rebuilt engine and extensions. Reviewed pages 24–29 and 54 in the PDF and labelled image sheets.
- [ ] **VERIFY-03** Run the network-design deck's `make-pdf` with the updated engine. Verify page count, tables, diagrams and dense pages against the previous successful output.
- [ ] **VERIFY-04** Repeat the lesson test on a clean installation with the packaged player offline. Record the tested versions, unresolved defects and any compatibility changes.

## 8. Automatic diagram layout

Diagrams today need manual coordinates. These two items go together: a layout without obstacle-aware routing still produces crossing and overlapping edges, so plan and verify them as a pair. Both must be pure Java, with no dependency on an installed Graphviz or other external tool.

- [x] **GRAPH-01** Native graph layout and edge model. Decision: `graph` is a container in the shapes2d extension; a vertex is any named non-connector child and an edge is a `connector` child, so edges reuse the whole connector vocabulary and cascade (no new edge type). The graph chooses each vertex box and, in orthogonal mode, supplies the edge `route` and an elbow `via` when the author gave none. Properties: `graph-layout` (`hierarchical`, `orthogonal`, `circular`), `direction`, `node-size`, `node-gap`, `layer-gap`. `NTxGraphLayout` is pure geometry (layering with back-edge reversal, barycenter ordering, circle placement, no randomness). `TestGraphLayout` (11 tests): no overlapping vertices in any mode and direction over nine sample graphs (tree, diamond, cycle, two cycles, self loop, disconnected, wide, single, empty), everything inside the box, cyclic graphs deterministic and terminating, direction ordering, right-angled waypoints, one circle, and rendering of one source under each mode (resolved edges, different pictures, deterministic, unknown mode warns and falls back). Checked visually on the diamond-with-back-edge sample in all three modes. `style-direct-reads.txt` gained `NTxGraphBuilder=3` (edge `from`/`to`, route/via presence). Whole `ntexup-test` module passes (189 run, 3 skipped as before). Documented under "Automatic graph layout" in the lines and arrows chapter. Known limits, left to GRAPH-02: edges are straight or elbow, long edges can cross vertices, parallel and overlapping edges are not separated; per-vertex sizes other than a child's own `size` are not part of the layout; no crossing minimisation beyond barycenter sweeps.
- [ ] **GRAPH-02** Obstacle-aware connector routing. Route connectors around node bounds instead of through them, minimising crossings and overlaps, and keep the result deterministic. Success test: edges between nodes with an obstacle in the straight path avoid it, parallel edges stay separated, and the routed points still agree with the label and flow geometry. Usable standalone by hand-placed `connector` nodes as well as by GRAPH-01. Existing connector decks must render unchanged when routing is not requested.

## Verification workflow

Run from the engine repository. Refresh the Nuts installation and imported extensions after local builds so the checks exercise the current code. The documentation deck is a sibling checkout.

```sh
mvn verify
nuts ntexup -i ../ntexup-doc-slides/ check --check-layout --strict --diagnostics=target/layout.json
nuts ntexup -i ../ntexup-doc-slides/ pdf -o target/showcase.pdf
nuts ntexup -i ../ntexup-doc-slides/ image --grid=4x2 --page-labels -o target/review/
```

For each change, run the focused regression first. Update its checkbox and evidence when it passes. Repeat the release checks against the final build and reopen any item that regresses.
