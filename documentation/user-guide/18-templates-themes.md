# Templates and Themes

Templates and themes provide ready-to-use structures and styles. They come from the [ntexup-templates](https://github.com/thevpc/ntexup-templates) repository.

## Available Templates

| Template | Description |
|-------|-------------|
| `classic` | Default. Light, sophisticated and modern (warm paper, ink cover panel, accent-tab cards) |
| `meridian` | Dark, sleek and modern (night background, luminous accents, globe cover) |
| `lucid` | Clean and minimalist (white page, hairlines, editorial typography; the former classic look) |
| `eniso` | Academic: ENISo institutional header, serif headings, navy and crimson |
| `ibtihel` | Alternative template style |

`classic`, `meridian` and `eniso` share one component API (`cover-slide`, `section-slide`, `agenda-slide`,
`content-slide`, `conclusion-slide`, `thankyou-slide`, `card`, `kicker`, `stat`, `quote`, `panel`, `callout`,
`hint-*`, `definition`, `theorem`, `example`, `remark`, `image-fig`) and one page grid, so switching
between them needs no page edits.

Each template has three layout variants (a "layout" is the starter file structure):

| Layout | Description |
|------|-------------|
| `small` | Single-file project, quick tests |
| `medium` | Multi-file project, standard split |
| `large` | Complex project with many sections |

## Using a Theme

Declare the repositories a theme may come from, then declare the theme:

```tson
theme-repositories(
    local: "./themes"
    default: "github://thevpc/ntexup-templates"
)

theme("classic:medium#1.0")
// ... your content
```

`theme(...)` accepts the NId-like shape `name:layout#version`:

| Part | Meaning |
|------|---------|
| `name` | theme name (the NId `groupId`) |
| `layout` | starter layout (the NId `artifactId`); used by `new`, ignored when rendering |
| `version` | theme version (the NId `version`); optional when the repository has one version |

Because rendering does not need a layout, `classic#1.0` is accepted as a theme
shorthand meaning “name `classic`, no layout, version `1.0`”. This is
theme-specific: a raw Nuts `NId` reads `classic#1.0` as an artifactId with a
missing groupId. For strict NId semantics with an absent layout, write
`classic:#1.0` (empty artifactId); for a full id, write
`classic:medium#1.0`.

The named form is equivalent:

```tson
theme(name: "classic", layout: "medium", version: "1.0")
```

An optional repository selector may be prefixed when several repositories contain
the same theme:

```tson
theme("@local/classic:medium#1.0")
```

### Theme repositories

`theme-repositories(...)` is an ordered list: the first repository that contains
the theme wins. Entries are either a named location or the reserved `default`
alias (the official GitHub templates repository).

```tson
theme-repositories(
    "./my-themes"                    // generated alias repo-1
    work: "~/ntexup-themes"
    default                          // github://thevpc/ntexup-templates
)
```

If no `theme-repositories(...)` declaration is present, `default` is used.
A local folder literally named `default` must be written `./default` so it is
not confused with the alias.

### Extension repositories

`extension-repositories(...)` configures where `import(...)` resolves extension
jars from. It has the same ordered-list shape:

```tson
extension-repositories(
    local: "./extensions"
    default
)

import("stdlib")
```

`default` keeps the Nuts/Maven repositories already configured for the
workspace. A local or remote repository may be added explicitly:

```tson
extension-repositories(
    maven: "https://repo.example.com/releases"
    default
)
```

The declarations must appear before the `theme(...)` / `import(...)` they apply
to. Local repository paths are resolved relative to the project root. Later
declarations replace earlier ones.

> Existing decks that use `include(".../theme")` keep working. `normalize` treats
> such an include as a regular include (it copies the folder into `imports/`); use
> `theme(...)` to get theme-aware resolution and long ids.

## Theme Variables

The theme starts every variable with an **assign-if-not-defined** default (`:=`):

```tson
// inside the theme file (eniso/v1.0/theme/eniso.ntx)
documentTitle := "My Document"
documentColorAccent := 0
themeShowPalette := false
documentColors := arrayLeftRotate(["#26355D", ...], either((documentColorAccent - 1), 0))
```

Because `:=` only applies when the variable is **undefined**, you override any theme default in `main.ntx` by setting it *before* the `theme(...)` declaration:

```tson
documentColorAccent = 2      // expected accent index (0..11)
documentTitle = "My Book"
themeShowPalette = true

theme("eniso:medium#1.0")
```

| Variable | Effect |
|----------|--------|
| `documentTitle` / `documentSubtitle` / `documentAuthor` / `documentDate` / `documentVersion` | cover metadata |
| `documentColorAccent` | accent color index in palette (0..11) |
| `documentColors` | the 12-color palette array |
| `documentBg` / `documentSurface` / `documentLine` / `documentText*` | theme colors |
| `themeShowPalette` | show a demo palette slide |

## Creating a New Project from a Template

```bash
# single file
nuts ntexup new --template=classic:small

# multi-file (recommended)
nuts ntexup new --template=classic:medium

# complex/large
nuts ntexup new --template=classic:large
```

With other templates:

```bash
nuts ntexup new --template=ibtihel:medium
nuts ntexup new --template=eniso:small
```

## Template Repository Format

`ntexup-repository.tson` caches everything needed to select a theme version in
one read: name, version, binary compatibility, layouts and the recommended layout.
It is a table fragment: the first row is the header, the following rows are data.

```tson
// ntexup-repository.tson
{name, version, binaries, layouts, recommended}
{classic, "1.0", "1.2.0.0", [small, medium, large], medium}
{ibtihel, "1.0", "1.1.0.0", [small, medium, large], medium}
```

`build-repo` also derives one compatibility-filtered index per binary version
referenced by the theme files:

```text
ntexup-repository-1.2.0.0.tson   # classic, meridian, ...
ntexup-repository-1.1.0.0.tson   # ibtihel, ...
```

The named `theme(name:..., layouts:..., ...)` form is still accepted, so an
older or hand-written index keeps working. The theme version file remains the
source of truth from which the compact index is generated:

```tson
// classic/v1.0/ntexup-theme.tson
theme(
    name: "classic"
    version: "1.0"
    binaries: "1.2.0.0"
    layouts: [small, medium, large]
    recommended: "medium"
)
```

When the index has `layouts`, the loader does not need to open the theme file at
all. If an older or manual index omits `layouts`, it falls back to the theme
file and then to scanning the `templates/` folders. Run
`nuts ntexup build-repo .` after changing a theme so the index and derived
binary indexes are regenerated. The metadata normally lives in
`<theme>/<version>/ntexup-theme.tson`; a theme-level
`<theme>/ntexup-theme.tson` is accepted as a fallback shared by all versions.
The legacy flat `template(name:..., layout:..., version:...)` entries are still
read, so old repositories keep working.

## The Template Structure

A template typically provides:

```
classic/v1.0/
├── theme/
│   ├── images/            # theme icons (warning, error, success)
│   ├── avatars/           # default avatars
│   └── classic.ntx        # theme definitions
└── templates/
    ├── medium/
    │   ├── main.ntx
    │   └── pages/
    │       ├── 0001-plan.ntx
    │       ├── 0010-slide.ntx
    │       └── 9901-conclusion.ntx
```

## Theme Components

Themes define reusable components that you can call in pages:

```tson
return page {
    hcenter {
        vcenter {
            title(text: "Cover")
        }
    }
}
```

Common theme components (from `classic`):

| Component | Purpose |
|-----------|---------|
| `title(...)` | cover/heading with accent bar |
| `caption(...)` | small italic caption |
| `pageFooter(...)` | footer with page number |
| `code(...)` | code block wrapper |
| `table(...)` | styled table |
| `quote(...)` | block quote |
| `content-slide(...)` | content page with default or explicit layouts |

```tson
content-slide(title: "My Slide") {
    text("Direct content")
}
content-slide(title: "Two columns") {
    body2a { text("Left") }
    body2b { text("Right") }
}
```

Direct content uses the component's opt-in `@default-body(body, body2a, ...)` metadata and goes to the first listed body. Explicit listed layouts remain available.

> Exact names vary by theme — inspect the theme `.ntx` files for the full component list.

## Palette Slide

The `themeShowPalette=true` variable adds a slide that visualizes the 12 accent colors:

![Palette example](images/palette.png)

(Image placeholder — the palette slide is rendered at build time.)

## Creating Your Own Theme

A theme is just a folder of `.ntx` files:

```
mytheme/v1.0/
└── theme/
    └── mytheme.ntx
```

`mytheme.ntx`:

```tson
// Theme base styles
styles {
    page:    { background: #fdf6e3, font-family: "SansSerif" }
    @title   { font-size: 4%P, font-bold, color: #b58900 }
    @body    { font-size: 1.5%P, color: #073642 }
}

// Theme components
@define myTitle(textValue) {
    @title text(textValue, at: top-left)
}

@define myPageFooter(index) {
    text("Page " + index, at: bottom-right, font-size: 1%P)
}
```

Host it on GitHub and reference it through a repository:

```tson
theme-repositories(
    mine: "github://youruser/yourrepo"
    default
)
theme("mytheme:medium#1.0")
```

Or keep it local:

```tson
theme-repositories(
    local: "./themes"
)
theme("mytheme:medium#1.0")
```

## Theme Inheritance

Set a theme as base and add your own overrides:

```tson
documentColorAccent = 1
theme("classic:medium#1.0")

// Your overrides AFTER the theme declaration:
styles {
    title: { font-size: 3%P }
}
```

Later definitions win.

## Portable Presentations

A portable deck keeps every resource inside its own folder: no `github://`
include, no absolute path, no theme fetched at render time.

```bash
nuts ntexup portable .          # check; exit 1 when the deck is not portable
nuts ntexup normalize .         # fix in place
nuts ntexup normalize . -o dist # write a normalized copy to dist/
nuts ntexup normalize . -o dist.zip
```

`normalize`:

- copies external themes into `themes/<name>/v<version>/theme`,
- copies external `include(...)` files/folders into `imports/`,
- copies external images/files into `assets/`,
- adds or refreshes `theme-repositories(local: "./themes", ...)`,
- rewrites safe path literals to their new relative locations,
- rewrites `theme(...)` to its long `@local/name:layout#version` id,
- rewrites `import("stdlib")` to the long NId
  `import("net.thevpc.ntexup:ntexup-extension-stdlib#1.2.0.0")`.

Glob includes outside the project and references built from computed expressions
are reported as warnings instead of being copied blindly. The command is
idempotent: a second run copies nothing and rewrites nothing.

## Troubleshooting

- **"repository template not found"** — benign warnings on first run.
- **Theme not found** — check the `theme-repositories(...)` order; add a local
  repository or use the `default` GitHub alias.
- **Theme not portable** — run `nuts ntexup normalize .`, then
  `nuts ntexup portable .`.
- **Wrong template name** — check `nuts ntexup list-templates`.

## Related

- [Document Structure](05-document-structure.md) — folder layout with templates
- [Components](19-components-reuse.md) — `@define` details
- [Installation](02-installation.md) — cloning templates