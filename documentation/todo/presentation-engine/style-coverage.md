# Style property coverage

[Presentation roadmap](README.md) · STYLE-06

Which component families resolve their appearance through the style cascade, and the test that proves it. Each test renders the same content with direct properties, a class, a role and an inline override. It asserts that the first three match and that the override changes the result. [style-reads.md](style-reads.md) explains which direct reads are deliberate.

| Family | Nodes | Cascaded properties checked | Test |
|---|---|---|---|
| Flat shapes | rectangle, square, circle, ellipse, triangle, rhombus, trapezoid, parallelogram, pentagon to decagon | background-color, stroke, draw-contour, line-color | `TestShapeStyles.basicShapesAppearanceFollowsTheCascade` |
| Polygon | polygon, hexagon | count, preserve-aspect-ratio | `polygonSidesAndAspectRatioCanBeThemed` |
| Solids 2.5D | cylinder, donut, pie | top-color, ellipse-height, segment-count, inner-radius, angles, dash, slices, colors | `cylinderFacesAndSegmentsFollowTheCascade`, `donutGeometryAndPaletteFollowTheCascade`, `weightedSlicesKeepTheirProportionsInBothShapes` |
| Lines and curves | line, polyline, quad-curve, cubic-curve | line-color, stroke | `lineFamilyAppearanceFollowsTheCascade` |
| Arc and arrow | arc, arrow | line-color, stroke | `arcAndArrowAppearanceFollowTheCascade` |
| Connectors | connector | route, via, bend-radius, end-arrow, line-color, stroke, endpoints stay fixed | `connectorRouteAndArrowFollowTheCascadeWithFixedEndpoints` |
| Connector flow | connector `flow` | dots count, size, period, speed, color; static frame pixels | `TestConnectorDeck.flowAnimationFollowsTheCascadeWithFixedEndpoints`, `connectorFlowStaticFrameFollowsTheCascade` |
| 3D scene | scene3d, box | camera, scale, rotate, mesh-visible, mesh-precision | `sceneCameraAndSolidTransformFollowTheCascade` |
| 3D solids | prism, pyramid, uvsphere | rotate, scale | `solids3dAppearanceFollowsTheCascade` |
| 3D lines and faces | line, polygon, triangle, helix | line-color, stroke, background-color, rotate, scale | `lines3dAppearanceFollowsTheCascade`, `polygonTriangleAndHelix3dFollowTheCascade` |
| Plots | plot2d | line-color, stroke, size | `plotInkAndDiagramBoxFollowThemeAndOverride` |
| Diagrams | uml, mindmap, wbs, regex, gantt, ebnf, chen, nwdiag, wireframe, ditaa | size, background-color | `plotInkAndDiagramBoxFollowThemeAndOverride`, `otherDiagramTypesFollowSizeFromTheCascade` |
| Images | image (png, gif, svg) | size, preserve-aspect-ratio | `imageSizeAndAspectFollowThemeWithTheSameAsset` |
| Text, lists, equations | text, ul, ol, equation, source | font, spacing, padding, alignment | `TestTextStyles` (STYLE-03) |
| Containers | grid, row, column, table, scoreboard, progress | inherited typography, selectors, skins | `TestContainerStyles`, `TestStyleSystem` (STYLE-04) |

## Not covered, with reason

- Animated flow frames. Frame position comes from wall-clock page time, so only the static frame is compared.
- 3D `arc`. It registers the node name `line`, shared with the 3D line, so a deck cannot address it.
- `chronology`. PlantUML 1.2024.5 returned an error page for every syntax tried.

## Regression guard

`TestStyleDirectReads` counts direct property reads (`getPropertyValue`, `getProperty`, `ofProp`) in production Java and compares each file with `style-direct-reads.txt` in the test resources. A new file or a higher count fails the build with instructions. After reviewing the read as authored content, geometry data or bookkeeping, accept it:

```sh
mvn -pl test/ntexup-test test -Dtest=TestStyleDirectReads -DargLine="-Dntexup.updateStyleReads=true"
```

Commit the changed `style-direct-reads.txt`. The guard allows a count to drop, so remove lowered entries when you notice them. It cannot tell a styleable read from a content read. That judgement stays with the reviewer, using the rules in the developer guide, section 4.8.
