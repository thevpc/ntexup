# 3D Scenes

The `shapes3d` extension provides 3D scene rendering with primitives, camera transform, and per-face colors.

Import it:

```tson
import("shapes3d")
```

## The `scene3d` Element

```tson
scene3d(draw-contour) {
    box(size: (45, 35, 25), background: documentColors[3])
}
```

## Transform (camera & object)

```tson
scene3d(
    draw-contour,
    transform: {
        rotate(to: (0, 100, 0), angle: 35)
        scale: 0.75
        translate(-30, -41, -30)
    }
) {
    // primitives
}
```

| transform key | Description |
|---------------|-------------|
| `rotate(to: (x,y,z), angle: deg)` | rotation around vector |
| `scale: v` | uniform or `(x,y,z)` scale |
| `translate(x, y, z)` | offset |

## Primitives

### Box (with per-face colors)

```tson
box(position: (-22.5, -17.5, -12.5),
    size: (45, 35, 25),
    background: documentColors[3],
    faces: {
        top:   { background: documentColors[0] }
        front: { background: documentColors[4] }
        right: { background: documentColors[1] }
    }
)
```

### UV Sphere

```tson
sphere(radius: (28, 28, 28),
       meridians: 24, parallels: 16,
       background: documentColors[2],
       contour-color: documentColors[10])
```

### Pyramid (with per-face colors)

```tson
pyramid(position: (-22.5, -20, -17.5),
        size: (45, 40, 35),
        background: documentColors[7],
        faces: {
            front: { background: documentColors[4] }
            right: { background: documentColors[1] }
            left:  { background: documentColors[0] }
        }
)
```

### Helix

```tson
helix(position: (0, -22, 0),
      radius: (20, 20, 20),
      height: 45,
      turns: 3.5,
      line-color: documentColors[0],
      stroke: basic(width: 2))
```

## Layering Primitives

3D scenes compose naturally — boxes stack, spheres float above:

```tson
scene3d(draw-contour, transform: {
    rotate(to: (0, 100, 0), angle: 30)
    translate(-30, -41, -30)
    scale: 0.65
}) {
    // Base pedestal
    box(size: (60, 12, 60), position: (0,0,0),
        background: documentColors[10],
        faces: { top: { background: documentColors[1] } })
    // Second tier
    box(size: (44, 14, 44), position: (8, 12, 8),
        background: documentColors[5],
        faces: { top: { background: documentColors[6] } })
    // Crowning pyramid
    pyramid(size: (32, 28, 32), position: (14, 26, 14),
            faces: {
                front: { background: documentColors[0] }
                right: { background: documentColors[3] }
                left:  { background: documentColors[4] }
            })
    // Floating orb
    sphere(radius: (16, 16, 16), position: (30, 66, 30),
           meridians: 24, parallels: 16,
           background: documentColors[2])
}
```

## Helix Monument

```tson
scene3d(draw-contour, transform: {
    rotate(to: (0, 100, 0), angle: 25)
    translate(-25, -41, -25)
    scale: 0.65
}) {
    box(size: (50, 8, 50), position: (0,0,0),
        background: documentColors[10],
        faces: { top: { background: documentColors[5] } })
    helix(position: (25, 8, 25),
          radius: (18, 18, 18),
          height: 55, turns: 3.0,
          line-color: documentColors[0],
          stroke: basic(width: 2))
    box(size: (10, 50, 10), position: (20, 8, 20),
        background: documentColors[7])
    sphere(radius: (16, 16, 16), position: (25, 66, 25),
           meridians: 24, parallels: 16,
           background: documentColors[4])
}
```

## Primitive Properties

| Property | Description |
|----------|-------------|
| `position` | placement `(x, y, z)` |
| `size` | extents `(w, h, d)` |
| `radius` | UV sphere radius `(x, y, z)` |
| `background` | base color |
| `faces` | `{ top:, bottom:, front:, back:, left:, right: }` per-face colors |
| `contour-color` | wireframe color |
| `meridians` / `parallels` | sphere tessellation |
| `turns` | helix turns |
| `line-color` | helix line color |
| `stroke` | stroke style (`basic(width: 2)`) |

## Example: Isometric Layout

```tson
content-slide(title: "3D Primitives", variant: 4) {
    body {
        grid(4, 2, columns-weight: [1, 1.8]) {
            styles {
                "*": { margin: 2 }
                source: { at: left }
            }
            miniPage {
                scene3d(draw-contour, transform: { scale: 0.75 }) {
                    box(position: (-22.5, -17.5, -12.5),
                        size: (45, 35, 25),
                        background: documentColors[3])
                }
            }
        }
    }
}
```
# The raster renderer

`scene3d(renderer: "raster")` draws the scene on the CPU with a z-buffer instead of the painter's order: faces that cut each other are drawn right, shading is per pixel, nothing needs a GPU and the same scene gives the same pixels everywhere. The default (`vector`) is unchanged, so existing decks and the PDF output of crisp edges keep working.

| Property | Meaning |
|---|---|
| `renderer` | `vector` (default) or `raster` |
| `quality` | `draft`, `normal` (default) or `high` (supersampling 1, 2, 3 per pixel axis) |
| `shading` | `flat` (default) or `smooth` (normals interpolated between faces that meet at less than 40°, so sharp edges stay sharp) |
| `ambient` | share of light that reaches every face, default 0.42 |
| `light-orientation` | direction toward the light in world coordinates (default: up, left and toward the viewer) |
| `light-point` | a second light at that position, with `light-point-intensity` (default 0.6) |
| `specular`, `shininess` | highlight strength (0.25) and sharpness (32) |
| `fov` | perspective camera, field of view in degrees; absent means orthographic |
| `edges` | outline faces whose element asks for a contour (default: the scene's `draw-contour`) |
| `spin`, `spin-axis` | degrees per second the scene turns, around `y` (default), `x` or `z`; static output shows the first pose, reduced motion does not turn |

Translucent solids (`opacity`) blend over what is behind them. A solid's `background` is its colour.

## More solids

`cylinder3d(radius:, radius-top:, height:, segments:)`, `cone(radius:, height:)`, `torus(radius:, tube:)`, `plane3d(size:, divisions:)`, `icosphere(radius:, subdivisions:)`, `capsule(radius:, height:)`, `ring3d(inner:, outer:)`, `extrude(outline: [(x, z), ...], depth:)`, `lathe(profile: [(radius, y), ...], segments:)`. `position` is the centre of the solid (the base for `extrude`); y is up. Names that already mean a 2D shape or a 2D region operation carry a `3d` suffix.

`mesh(file: "model.obj" | "model.stl", size: 40, scale:, position:)` imports Wavefront OBJ and STL (ascii or binary); `size` fits the largest side.

## Boolean operations

`union3d`, `subtract3d`, `intersect3d` combine their children into one solid (the first child minus the others for `subtract3d`). Children may be `box`, `sphere`, `cylinder3d`, `cone`, `torus`, `icosphere`, `capsule`, `extrude`, `lathe`, `mesh`, with their own position and `rotate`/`scale`. The result takes the colour of the container or, if it has none, of the face each piece came from. Keep each operand below a few thousand triangles.

## Helpers

`axes(size:, position:)` draws the three axes; `grid3d(size:, divisions:, position:)` a floor grid.

## Animation

Any property accepts the `clock` variable (seconds since the page was shown, 0 in static output): `rotate(to: (0, 1, 0), angle: clock * 30)`. `spin` is the short form for a turntable.

## 3D charts

Inside a `scene3d` (raster or vector): `axisbox(size:, position:, x-range:, y-range:, z-range:, divisions:)` draws the box with grids on the floor and the two back walls and ticks with their values on the three front edges; `surfaceplot(f: "sin(x) * cos(z)", x-range:, z-range:, samples:, color-map:)` draws a function of x and z coloured by height (`y-range` fixes the height scale); `scatter3d(data: [(x, y, z), ...], color-map:, dot:)` draws points. They share `position` (the centre), `size` and the ranges, so put an `axisbox` and a plot with the same values together. The raster renderer prints the tick values.
