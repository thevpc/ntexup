# TODO-3D — Software 3D renderer roadmap (three.js-class features, no GL/GPU)

This document plans the evolution of ntexup's 3D support from the current
painter's-algorithm polygon renderer (`shapes3d` / `ntexup-lib-geometry3d`) into a
**CPU software renderer** capable of producing, offline and deterministically,
most of what a three.js scene can produce as a still image or an animation frame.

Mark an item `[x]` when its acceptance check passes, and record the proving test,
example or command on the same line. Keep partial items open and state what is
still missing. This file is updated in the same change as the work. Follow the
rules in `ntexup/AGENTS.md` (dependency rule §7: extensions never depend on other
extensions; shared code lives in `lib/`; verify with an automated PDF render).

---

## 0. Goal, constraints, non-goals

### Goal

`scene3d(...)` (and any future 3D node) can render scenes with:

- perspective/orthographic cameras, near/far clipping, FOV, orbit/spherical and
  position/target/up placement;
- triangle meshes and a scene graph with nested transforms;
- a real **z-buffer** (per-pixel depth) instead of painter's ordering;
- backface culling, winding control, alpha blending;
- per-face / smooth-shaded materials with ambient, directional and point lights
  (fixed-function Blinn-Phong, not programmable shaders);
- textures with UVs (box, sphere, parametric surfaces, imported models);
- loaded external models (OBJ first, minimal glTF 2.0 second);
- animation/export as a sequence of static frames driven by the global `time`
  variable (see `documentation/todo/add-connectors/` Phase 0b);
- **no OpenGL, no GPU, no native libraries, no new mandatory runtime deps** —
  pure Java on `java.awt.image` / `Graphics2D`, headless-safe, working in
  PNG/PDF/HTML output.

### Hard constraints

1. **No GL/GPU.** Everything runs on the CPU. No JOGL/LWJGL/Monocle/JavaFX.
2. **Dependency rule.** `lib/ntexup-lib-geometry3d` depends only on
   `ntexup-api` (+ existing `ntexup-lib-geometry2d`, nuts). Model loaders and
   DSL builders stay in `extensions/ntexup-extension-shapes3d`.
3. **Determinism.** Same document + same `time` + same render config produces
   bit-identical pixels. No thread-order-dependent output (fixed tile merge order).
4. **Headless/CI.** Must render without a display; PDF and PNG are the proof.
5. **Backward compatibility.** Existing `scene3d` documents and existing
   `TestShapeStyles` 3D assertions keep working. The vector painter path stays.
6. **Version** stays `1.2.0.0`; any new module is added to the root
   `pom.xml` `<modules>` (none should be needed — work fits the two existing
   artifacts).

### Non-goals (explicitly out of scope)

- Interactive real-time rendering at 60 fps, mouse orbit controls, picking.
- Programmable shaders (GLSL), PBR/IBL, SSAO, screen-space effects.
- Large-scene LOD, instancing at MMO scale, GPU compute.
- Replacing the vector path: simple diagram scenes keep their crisp vector
  polygons in PDF.
- Browser/WebGL output.

### Stretch (only after core is green)

- Software shadow maps (depth pass from a light + PCF compare).
- 2×/4× supersampling as the default AA mode on raster scenes.
- Skin/rigged animation from glTF (only if animation is otherwise complete).

---

## 1. Current baseline (what exists, and why it is not enough)

| Area | Where | State |
|---|---|---|
| 3D lib | `lib/ntexup-lib-geometry3d` | `NtxGraphics3DImpl`, `NTxCamera3DImpl`, `NTxMatrix3D`, `NTxPoint3D`, `NTxVector3D`, `NTx3DUtils`, `DefaultNTx3DMesh`, primitives, `Element3DUIFactory` |
| DSL extension | `extensions/ntexup-extension-shapes3d` | `NTxScene3dBuilder`, `NtxElement3DNodeParser`, builders for box/uvsphere/pyramid/prism/surface/helix/line/polyline/polygon/arc/triangle/group/concat |
| Node types | `NTxNodeType.SCENE3D` | `scene3d(camera, light-orientation, transform, rotate, translate, scale, rotate-vector, rotate-line, real-size, real-position)` |
| Depth | `DepthSorter` in `NtxGraphics3DImpl` | centroid sort + pairwise plane-test topological sort; documented limits: fails on cyclic/interpenetrating geometry, `MAX_PAIRWISE = 6000` falls back to pure centroid sort |
| Shading | `NtxGraphics3DImpl` | flat `Color` fills only; `frontFacingEnabled`, `frontFacingColouringEnabled`, `meshEnabled` are hard-coded `false`; triangle path uses `d = 1`; `light3D` exists but is effectively unused |
| Projection | `NtxGraphics3DImpl.project` | view matrix only — **no perspective divide/z**, no near/far clipping; viewport fit is a 2D bbox fit |
| Textures / UV | — | none |
| Models | — | none |
| Animation / time | global | no global `time` variable yet; `NTxNodeRendererConfig.isAnimate()` is viewer-level only |
| Tests | `test/ntexup-test/.../TestShapeStyles.java` (3D style cases), `TestVariablesAnywhere` (`vars-in-scene3d.ntx`) | no pixel-level 3D tests, no goldens |
| Examples | `test/ntexup-examples/src/ntexup/examples/3d/3d00..3d05` | scene3d usage smoke tests |

**Key gap:** the current renderer outputs vector polygons through `Graphics2D`
with painter's sorting. Adding a z-buffer, lighting, textures and smooth shading
in that model is not viable; they need a rasterizing renderer that draws into an
offscreen image, which the document pipeline then embeds.

### Chosen architecture

Add a second, rasterizing render path alongside the existing vector one, inside
`lib/ntexup-lib-geometry3d`:

```
scene3d(render-mode: auto|vector|raster)
  ├─ vector path  (existing)  → NTxGraphics2D polygons  (fast, crisp PDF, limited)
  └─ raster path  (new)       → CPU rasterizer → BufferedImage → Graphics2D.drawImage
```

- **Default `render-mode: auto`**: raster when the scene uses any
  raster-only feature (perspective camera, lights, textures, imported mesh,
  opacity), otherwise vector (keeps existing output unchanged).
- Raster target is sized from the laid-out scene bounds (or explicit
  `raster-width/height`) times `raster-scale` (default = output pixel density /
  page scale, min 1). Drawing into the outer `Graphics2D` at the scene bounds'
  position/size preserves transforms and clipping.
- 2D overlays that stylistically belong in vector (line labels, arrows on
  `line(...)`, contour-only wireframes) are handled separately: either
  projected as vector overlays after the raster (preferred for labels/arrows) or
  drawn in-raster for meshes. Decide per feature and record it.

Precedent for the module boundary: `shapes3d` already depends on
`ntexup-engine` + `ntexup-lib-geometry3d`; all math/raster code belongs in
`lib/`.

---

## 2. Work breakdown

### Phase 0 — Audit & baseline (investigate, no behaviour change)

- [ ] **3D-00a** Inventory every class in `ntexup-lib-geometry3d` and
      `shapes3d`: public API, DSL props per node type, existing style cascade
      tests in `TestShapeStyles`, current render of all `test/ntexup-examples/.../3d/*`
      decks. Write findings into this file under a `## Baseline report` section.
- [ ] **3D-00b** Render all 3D examples to PDF and PNG before any change; store
      reference images under `test/ntexup-test/src/test/resources/3d-baseline/`
      (page + hash). Add a helper test `Test3DBaseline` that renders the
      examples and asserts load + page count + PDF non-empty.
- [ ] **3D-00c** Check existing placeholders and known bugs to fix or document:
      `meshEnabled`/`frontFacingEnabled` flags, `NtxGraphics3DImpl.draw3DElement3DTriangle`
      `d = 1`, `light3D` no-op, `scene3d` `real-position`/`real-size` mapping
      (`RealToRelativeMapper`), hard-coded default camera `isometric()`.
- [ ] **3D-00d** Confirm `NTxGraphics.graphics2D()` is usable on every renderer
      path (PNG, PDF, HTML) and that `graphics.drawImage(Image, x, y, ...)` is
      available/consistent for embedding raster output.

**Gate 0:** baseline report + green `Test3DBaseline` + decision memo on the
`auto` heuristic and raster size policy.

---

### Phase 1 — Geometry, camera and clip-space pipeline (pure math, in `lib`)

New package `net.thevpc.ntexup.lib.geometry3d.render` (names indicative):

- [ ] **3D-01a** Immutable `Vec3d` / `Mat4d` (or evolve `NTxPoint3D` /
      `NTxMatrix3D` without breaking API behind adapters): look-at view matrix,
      perspective & orthographic projection, TRS model matrix composition,
      normal matrix. Unit tests against known values.
- [ ] **3D-01b** `Mesh` data model: `double[] positions` (or `float[]`),
      `int[] indices` (triangles), optional `float[] normals`, `float[] uvs`,
      optional per-vertex colors; triangle list view. Conversion from existing
      `NtxElement3D` primitives to `Mesh` (`GeometryCache`).
- [ ] **3D-01c** `SceneGraph` objects: `Scene`, `SceneNode` (name, transform,
      mesh ref, material ref, children), `Camera` (type, position, target, up,
      fov, near, far, ortho height), `Light` (ambient/directional/point,
      color, intensity, position/direction). Depth-first world-matrix bake.
- [ ] **3D-01d** Clipping: near/far plane clip in clip space; Sutherland–Hodgman
      polygon clipping against near/far (and optionally left/right/top/bottom)
      producing new triangles with interpolated attributes (position, normal,
      uv). Unit tests with vertices behind the camera and crossing the near plane.
- [ ] **3D-01e** Wire the existing `scene3d` camera DSL to the new `Camera`:
      `camera: { type: perspective, fov: 45, near:..., far:..., position:..., target:..., up:... }`
      plus existing string/isometric and spherical forms. Keep output identical
      in vector mode.

**Gate 1:** math/clipping unit tests green; vector mode unchanged (baseline
hashes match).

---

### Phase 2 — CPU rasterizer core (z-buffer, culling, AA)

- [ ] **3D-02a** `Surface` (framebuffer): `int[] argb`, `double[] depth`
      (or `float[]`), width/height, clear(color, depth), `toBufferedImage()`.
      Coordinate convention documented (top-left origin, y down) and tested.
- [ ] **3D-02b** `VertexProcessor`: model→world→view→clip, perspective divide
      (guard `w <= 0` handled by clipping), viewport transform (NDC → pixels),
      depth encoding. Emits screen-space triangles with attributes.
- [ ] **3D-02c** `TriangleRasterizer`: edge-function rasterization with
      top-left fill rule, bounding box, barycentric/edge weights, perspective-
      correct interpolation (`1/w` weights), z-test with configurable `LESS`
      and depth write, flat fill for untextured/unlit path. Unit tests: probe
      pixels for a split quad, overlapping triangles (z-order), off-screen,
      degenerate, shared-edge no double-write/no gap.
- [ ] **3D-02d** Backface culling: winding from screen-space signed area,
      `cull: back|front|none`, default `back` for opaque closed meshes; `two-sided`
      material flag disables culling.
- [ ] **3D-02e** Anti-aliasing: implement SSAA via internal supersample factor
      (`raster-antialias: 1|2|4`, default 2 for raster scenes) and box-filter
      downsample on resolve. (MSAA-lite optional later.) Alpha blending:
      src-over with `depth-write` off for transparent material pass; transparent
      items sorted back-to-front (simple centroid order) — document limits.
- [ ] **3D-02f** Clip-space line rasterization (Bresenham/DDA with depth test)
      for `line`/`polyline` and wireframe/contour overlays in raster mode, with
      near-plane clipping. Labels and arrows stay vector overlays.
- [ ] **3D-02g** Determinism + optional parallelism: tile-based loop
      (`ForkJoinPool`, configurable threads, default = min(1, env) or single
      thread for deterministic CI); tile results merged in fixed order. Test
      single-thread vs multi-thread produce identical pixels.

**Gate 2:** `TestRasterizer` green; a `scene3d` cube through the raster path
matches the vector path's visible coloring within SSAA tolerance (pixel-diff
test); baseline vector hashes unchanged.

---

### Phase 3 — Materials, normals and lighting

- [ ] **3D-03a** `Material`: base color, per-face color still supported,
      specular color, shininess, emissive, opacity, two-sided, flat vs smooth
      shading flag, optional texture ref (`Phase 4`). Map existing DSL color
      props (`background`, `color`, `faces: {...}`, `contour-color`, etc.) into
      `Material` via the style cascade — no direct property reads outside the
      resolver (`STYLE` audit rule from the presentation-engine roadmap).
- [ ] **3D-03b** Normals: face normal computed per triangle; smooth vertex
      normals for `sphere`/parametric/imported meshes (average face normals, or
      from analytic gradients for primitives). Configurable `shading: flat|smooth`.
- [ ] **3D-03c** Lighting model (fixed-function Blinn-Phong): ambient +
      per light directional/point (distance attenuation), N·L diffuse, specular
      term; `unlit` default for backward compatibility with existing scenes
      (`shading: none`), `flat`/`smooth` opt-in. `scene3d(lights: [ { type: directional,
      direction: (...), color: ..., intensity: ... }, { type: point, position: ...,
      ... }, { type: ambient, color: ..., intensity: ... } ])`; support
      `light-orientation` as a shorthand directional light.
- [ ] **3D-03d** Add per-pixel lighting variant for smooth meshes (interpolate
      normal + world pos, normalise, shade) vs per-vertex Gouraud; choose per
      material/`shading` setting. Keep code shared with Phase 2 triangle loop.
- [ ] **3D-03e** `contour`/wireframe in raster mode: draw mesh edges after fill
      with depth bias (or as vector overlay) — decide and document. Ensure
      `draw-contour` still produces visible outlines on both paths.
- [ ] **3D-03f** Style cascade tests: extend `TestShapeStyles` with raster
      scenes covering class/role/inline override for `background`, `shading`,
      `opacity`, `contour-color`.

**Gate 3:** `Test3DLighting` pixel-probe tests (known normals → expected
brightness ordering), a lit sphere renders with a visible highlight, PDF smoke
test, style cascade tests green.

---

### Phase 4 — Textures and UV mapping

- [ ] **3D-04a** UV generation on existing primitives: box (per-face 0..1,
      face orientation consistent), uv-sphere (longitude/latitude), surface
      (parametric u,v), prism; injectable into `Mesh`.
- [ ] **3D-04b** Texture sampling: decode PNG/JPG via existing image loading
      (`NPath`/ImageIO), mip-less nearest and bilinear filtering, wrap modes
      (`repeat` default, `clamp`), sRGB handling documented. Sampler works on
      `int[]` texture buffers (converted once, cached by path+mtime).
- [ ] **3D-04c** Material/DSL: `background: { image: "...", repeat: (u,v),
      offset: (u,v), tint: ..., alpha-mode: blend|cutout }` or equivalent
      property names verified against style conventions; `texture` on `faces:`
      entries; fallback color when missing.
- [ ] **3D-04d** Alpha in textures: cutout (discard) and alpha blend sorted
      pass; premultiply alpha correctly; tests with a checker PNG with alpha.
- [ ] **3D-04e** Procedural materials (small, high value): checker, linear/radial
      gradient, solid — usable as `background` without a file, rendered as
      textures. Optional; drop if time-constrained (record decision).
- [ ] **3D-04f** Documentation + example deck: textured box/sphere in
      `test/ntexup-examples/.../3d/` and a user-guide snippet.

**Gate 4:** `Test3DTextures` pixel-probes (bilinear sample values, repeat
boundary, cutout), textured cube PDF renders and is visually checked.

---

### Phase 5 — Geometry library and model import

- [ ] **3D-05a** New procedural meshes / primitives (builder + parser in
      `shapes3d`, geometry in `lib`): `cylinder`, `cone`, `torus`, `capsule`,
      `plane`/`grid`, `extrude` (2D region + depth), `lathe`/`revolve`,
      `tube` along a polyline, parametric surface (`f(u,v)` expression or
      control points). Each respects transform/material/uv conventions.
- [ ] **3D-05b** Custom mesh node: `mesh(vertices: [...], faces: [[i,j,k],...],
      normals, uvs, ...)` for programmatic/test use. Input coercion tests.
- [ ] **3D-05c** Mesh utilities: triangulation of polygons (port/adapt existing
      `NTx3DMesh.triangulatePolygon`), normal computation, merge/append, bounds,
      optional weld/smooth-group. Unit tests.
- [ ] **3D-05d** OBJ loader: `model(src: "path/to.obj")` parsing `v`, `vt`, `vn`,
      `f` (quads/ngons), `o/g/usemtl`; optional `.mtl` colors (no textures in
      first cut or basic map_Kd). Cache by path; errors reported as document
      warnings, not crashes.
- [ ] **3D-05e** Minimal glTF 2.0 loader (`.gltf` JSON + `.glb` binary): static
      triangle meshes, node hierarchy/TRS, `pbrMetallicRoughness.baseColorFactor`
      and `baseColorTexture`, positions/normals/uvs/indices accessors, buffer
      views. No skinning/morphs/draco. Parser must not add a new dependency
      (reuse what nuts/tson provides for JSON; verify in investigation).
- [ ] **3D-05f** Security/perf notes: cap file size/triangle count? path
      resolution relative to the `.ntx` source like `image(...)`; document
      behavior for missing files.

**Gate 5:** load a small OBJ and a small glTF (with texture) in a PDF render,
plus unit tests on parsers with inline fixture files.

---

### Phase 6 — `scene3d` integration, rendering modes, export

- [ ] **3D-06a** Extend `NTxScene3dBuilder.parseParam()` with (names to confirm
      against existing naming conventions):
      `render-mode: auto|vector|raster`, `raster-scale`, `raster-width`,
      `raster-height`, `raster-antialias`, `raster-threads`, `background`,
      `shading: none|flat|smooth`, `lights`, `cull`, `camera: {type: perspective|ortho, ...}`,
      `clip`/`border-radius` respect (intersect draw with bounds).
- [ ] **3D-06b** Resolve raster resolution from laid-out bounds and output
      density: compute pixels = bounds × render scale (PDF/PNG page pixel
      density available from renderer config; fall back to `raster-scale`
      default 2 or 1). Document formula and memory bound.
- [ ] **3D-06c** Compose raster + vector overlay: draw raster image at bounds,
      then project and draw labels/arrows/`line` annotations (if chosen as
      vector overlays) through existing 2D element renderers using the same
      camera projection. Verify transforms (rotate/scale/translate on
      `scene3d`) apply to both.
- [ ] **3D-06d** PDF/PNG/HTML parity test: same scene rendered by PNG and PDF
      renderers shows correct scene; PDF size reasonable; HTML path works.
      (Embedding via `graphics.drawImage`; check PDF backend embedding path.)
- [ ] **3D-06e** Error handling & diagnostics: invalid scene specs, unsupported
      model, missing texture → clear message referencing source location, not an
      exception that kills the page. Respect `--check-layout`/warnings where
      applicable.
- [ ] **3D-06f** Backward compatibility pass: `render-mode: auto` must keep
      existing scenes on the vector path unless they use new features; baseline
      hashes match.

**Gate 6:** all existing 3D examples unchanged; new showcase deck renders to
PDF/PNG with raster path; `TestShapeStyles` green.

---

### Phase 7 — Time, animation and offline frames

Dependency: global `time` variable (Phase 0b of
`documentation/todo/add-connectors/`); implement there or lift that prerequisite
into its own task if still open. Do not build a second clock.

- [ ] **3D-07a** `scene3d` props and child transforms accept expressions of
      `time` (e.g. `transform: { rotate(to: (0,0,1), angle: 30*time) }`,
      `camera: { azimuth: -45 + 40*time }`). Confirm layout-vs-render evaluation
      timing: scene must re-render per frame without recomputing page layout if
      possible (record what gets cached per frame).
- [ ] **3D-07b** Camera animation helpers: orbit (azimuth/elevation/distance
      keyframes or expressions), dolly, target path; object keyframes
      (`keyframes: [{time, ...}]` with linear/ease interpolation). Keep it a
      small general mechanism, not per-primitive hacks.
- [ ] **3D-07c** Frame export workflow: rendering the same document at
      `time = t` is already possible via existing render config/time plumbing
      (verify the API). Document the command to export N frames and assemble a
      GIF/video via the existing `animated-gif` extension/app — **no dependency
      from `shapes3d` to `animated-gif`**; export orchestration lives in apps
      or test programs.
- [ ] **3D-07d** Test `Test3DTime`: render frame at t=0 and t=1, assert pixels
      differ in expected region and frame t=0 repeated is bit-identical
      (determinism/statelessness). Golden frame hashes.

**Gate 7:** animation example deck renders deterministically frame-by-frame;
two-frame diff test green; docs describe export.

---

### Phase 8 — Performance, quality and hardening

- [ ] **3D-08a** Benchmark harness (in `test/ntexup-test` or a small `main`):
      scenes at 1k / 10k / 50k triangles, 800×600, SSAA 1/2, 1/4 threads;
      record ms/frame in this file. Targets (tune after measurement, indicative):
      10k tris @ 800×600 SSAA1 < 150 ms; 50k tris < 1 s.
- [ ] **3D-08b** Hot-loop hygiene: no per-pixel allocation, primitive arrays,
      cached textures, precomputed vertex transforms, early bbox reject,
      skip shading for backfaces, avoid recomputing normals per frame (cache).
- [ ] **3D-08c** Z-fighting/precision strategy: choose `double` depth or
      reversed-Z/float; document typical scale (meters, scene `real-size`) and
      near/far defaults; test coplanar-ish faces at various distances.
- [ ] **3D-08d** Robustness: huge coordinates, zero-area triangles, NaN guards,
      empty scene, degenerate camera (position == target), extreme aspect
      ratios, very large/small raster sizes (cap + warn).
- [ ] **3D-08e** Memory guard: raster buffer size limit with warning and
      graceful fallback (e.g. clamp `raster-scale`, or fall back to vector with
      one diagnostic) so a bad document cannot OOM CI.

**Gate 8:** benchmark numbers recorded; robustness tests green; no new
`OutOfMemoryError` paths in tests.

---

### Phase 9 — Documentation, examples and verification loop

- [ ] **3D-09a** Update `documentation/user-guide/14-scene-3d.md`: rendering
      modes, cameras, lights, materials/textures, primitives, models,
      animation/time, properties table, performance/limitations section.
- [ ] **3D-09b** Update `documentation/user-guide/27-node-type-reference.md`
      (`scene3d` new props) and property reference as needed; update
      `documentation/developer-guide/01-repository-architecture.md` module row
      if the geometry3d scope description changes.
- [ ] **3D-09c** Showcase slides in `documentation/website/showcase/` (new
      page(s) near `0040-3d-data.ntx`) covering lighting, texture, model,
      animation frames, with the same `content-slide`/`tile` style.
- [ ] **3D-09d** Examples in `test/ntexup-examples/src/ntexup/examples/3d/`
      (e.g. `3d06-materials`, `3d07-textures`, `3d08-model`), each a small deck
      rendered in the verification loop.
- [ ] **3D-09e** Verification: `nuts ntexup check` on the doc slides, render
      affected decks to PDF/PNG, visually inspect pages (screenshots/contact
      sheets), run `mvn verify` from the reactor root.
- [ ] **3D-09f** Final report: this file's checklist fully updated with
      proving test/command for each item, open limitations listed.

**Gate 9:** full reactor build green; PDF render of each new example checked;
docs merged.

---

## 3. Proposed file map

**New / modified in `lib/ntexup-lib-geometry3d`** (indicative names):

```
.../geometry3d/render/
  Vec3d.java, Mat4d.java                 (Phase 1; adapters from NTxMatrix3D/NTxPoint3D)
  Camera.java, OrthoCamera.java, PerspectiveCamera.java
  Light.java                              (ambient / directional / point)
  Mesh.java, MeshBuilder.java, MeshUtils.java
  Scene.java, SceneNode.java, Material.java
  GeometryCache.java                      (element3D -> Mesh, normals, UVs)
  Clip.java                               (near/far clipping, attribute interpolation)
  VertexProcessor.java
  TriangleRasterizer.java
  Surface.java                            (ARGB + depth buffer, resolve/downsample)
  LineRasterizer.java
  Texture.java, TextureSampler.java       (Phase 4)
  Rasterizer3D.java                       (orchestrates pass: opaque, transparent, lines)
  SoftwareRenderer3D.java                 (Scene -> Surface)
.../geometry3d/impl/
  NtxGraphics3DImpl.java                  (keep vector path; delegate raster mode to SoftwareRenderer3D)
```

**Modified in `extensions/ntexup-extension-shapes3d`**:

```
.../builders/NTxScene3dBuilder.java       (new props, mode dispatch, lights/camera parsing)
.../builders/Element3D*.java              (material/UV hooks; new primitive builders)
.../model/ObjModelParser.java, GltfModelParser.java, ModelResolver.java   (Phase 5)
.../impl/NtxShapes3dUtils.java            (resolution helpers for new value shapes)
```

**Tests / docs / examples**:

```
test/ntexup-test/src/test/java/net/thevpc/ntexup/test/TestRasterizer.java
test/ntexup-test/src/test/java/net/thevpc/ntexup/test/Test3DLighting.java
test/ntexup-test/src/test/java/net/thevpc/ntexup/test/Test3DTextures.java
test/ntexup-test/src/test/java/net/thevpc/ntexup/test/Test3DModels.java
test/ntexup-test/src/test/java/net/thevpc/ntexup/test/Test3DTime.java
test/ntexup-test/src/test/java/net/thevpc/ntexup/test/Test3DBaseline.java
test/ntexup-test/src/test/resources/3d-baseline/...
test/ntexup-examples/src/ntexup/examples/3d/3d06-.../
documentation/user-guide/14-scene-3d.md
documentation/website/showcase/00xx-3d-...ntx
```

---

## 4. Property/DSL surface to introduce (draft, confirm names before coding)

```tson
scene3d(
  render-mode: raster,            // auto | vector | raster
  raster-scale: 2,                // or explicit raster-width / raster-height
  raster-antialias: 2,            // supersample factor 1|2|4
  shading: smooth,                // none (default/legacy) | flat | smooth
  cull: back,                     // back | front | none
  background: white,
  camera: {
    type: perspective,            // perspective (default in raster) | ortho
    fov: 45, near: 1, far: 5000,
    position: (60, 50, 60), target: (0, 0, 0), up: z
  },
  lights: [
    { type: ambient,     color: white, intensity: 0.3 },
    { type: directional, direction: (-1, -2, -1), color: white, intensity: 0.8 },
    { type: point,       position: (20, 30, 10), color: yellow, intensity: 1.0 }
  ],
  transform: { rotate(to: (0, 1, 0), angle: 30) translate(-30, -41, -30) scale: 0.75 },
  real-position: (-22.5, -17.5, -12.5), real-size: (45, 35, 25)
) {
  box(position: (...), size: (...),
      background: { image: "textures/wood.png", repeat: (2, 1) },  // Phase 4
      shading: smooth, opacity: 0.9, two-sided: true)
  model(src: "assets/robot.gltf")
  cylinder(radius: 12, height: 40, position: (0, 0, 20))
}
```

Rules: every colour/visibility/stroke-like property goes through the existing
style cascade so `styles:{}`, classes and roles keep working (see STYLE-05 in
`documentation/todo/presentation-engine/README.md`). Raster-only features do not
change the vector path's output when unused.

---

## 5. Test strategy & verification commands

1. **Unit tests (pure Java, no rendering):** math, clipping, rasterizer edge
   cases, sampler, parsers. Fast, run in `mvn verify`.
2. **Pixel-probe tests:** render a tiny offscreen scene via the API (no
   document), assert exact/near-exact RGBA at chosen pixels (z-order, culling,
   lighting gradient direction, texture bilinear value, alpha).
3. **Document-level tests:** load `.ntx` snippets like `TestShapeStyles` does,
   render page to image bytes, compare hashes or region probes. Baseline
   `Test3DBaseline` protects the vector path from regressions.
4. **PDF verification loop (mandatory per AGENTS §8):** after each phase,
   render affected example decks to PDF/PNG; fail on load/render errors; walk
   all pages (lazy compilation).
5. **Commands:**
   ```bash
   mvn verify                         # from ntexup/ (reactor root)
   nuts ntexup check ntexup-doc-slides/
   nuts ntexup pdf -o target/ <deck>
   nuts ntexup image -o target/images/ <deck>
   ```
   For standalone API checks follow `documentation/developer-guide/04-programmatic-api-testing.md`.

---

## 6. Risks and open decisions

| Risk / decision | Notes | Owner phase |
|---|---|---|
| PDF embedding of raster images | verify `NTxGraphics.drawImage` path in PDF renderer (DPI/size/quality) before committing to raster sizing; fallback: PNG bytes via existing image element | 0/6 |
| Raster resolution vs vector crispness | PDF pages are vector; raster scenes are bitmaps — choose default scale from page pixel density or a fixed DPI (e.g. 150–300 dpi at laid-out size) | 6 |
| Text/arrows on 3D `line` | keep vector overlay with camera projection; verify alignment with raster depth (occlusion not handled for overlays — document limitation) | 6 |
| Global `time` availability | depends on `add-connectors` Phase 0b; if not landed, implement as a prerequisite task (single engine-level variable, not 3D-local) | 7 |
| glTF/OBJ parsing without new deps | check what JSON parser nuts/tson offers; glTF accessors/bufferViews are the bulk of the work — keep first version static-only | 5 |
| Depth precision / z-fighting | pick double depth or reversed-Z after Phase 2 tests; document near/far defaults for `real-size` scale | 2/8 |
| Performance unknowns | CPU raster in Java at 1–2 MP with SSAA is the main cost; benchmark early (small harness during Phase 2, not only Phase 8) | 2/8 |
| Normals for existing primitives | smooth normals need per-primitive formulas; if delayed, `shading: flat` still works from triangle normals | 3 |
| Style property names | confirm `background: {...}` object vs new `texture:` property against existing conventions and `NTxPropName`; avoid collisions with 2D props | 4/6 |
| Transparent overlap ordering | sorted per-object/centroid is approximate; document that per-pixel order-independent transparency is out of scope | 2 |

---

## 7. Milestone checklist (summary)

- [ ] **M0** Baseline report, baseline test, decisions (Phase 0)
- [ ] **M1** Math/camera/clipping/mesh model + unit tests (Phase 1)
- [ ] **M2** Z-buffer rasterizer + culling + AA + determinism tests (Phase 2)
- [ ] **M3** Materials, normals, fixed-function lighting + style cascade tests (Phase 3)
- [ ] **M4** UVs + texture sampling + alpha (Phase 4)
- [ ] **M5** New primitives + OBJ + minimal glTF (Phase 5)
- [ ] **M6** `scene3d` raster integration + PDF/PNG/HTML parity (Phase 6)
- [ ] **M7** Time-driven animation + frame determinism tests (Phase 7)
- [ ] **M8** Benchmarks, robustness, memory guards (Phase 8)
- [ ] **M9** Docs, showcase, examples, full verification (Phase 9)

### Definition of done

A user can write a `scene3d` deck (or generate it programmatically) with a
perspective camera, lit and textured meshes (including a loaded OBJ/glTF),
animated over `time`, render it headless to PNG frames and a PDF, with
bit-deterministic output, no GL/GPU, existing scenes unchanged — and every item
above is checked with its proving test/command recorded here.
