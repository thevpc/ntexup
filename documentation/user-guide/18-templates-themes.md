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
    "./themes"
    default
)

theme("classic#1.0")
// ... your content
```

`theme(...)` accepts `name#version`:

| Part | Meaning |
|------|---------|
| `name` | theme name |
| `version` | theme version; optional when the repository has one version |

Layouts are not part of a rendered theme id. They belong to the starter project
data used by `new` and are declared in the repository metadata. A legacy
`name:layout#version` value is accepted but the layout part is ignored.

The named form is equivalent:

```tson
theme(name: "classic", version: "1.0")
```

Repository names are derived from their location (`./themes` → `themes`,
`github://thevpc/ntexup-templates` → `ntexup-templates`). An optional selector
may be prefixed when several repositories contain the same theme:

```tson
theme("@themes/classic#1.0")
```

### Theme repositories

`theme-repositories(...)` is an ordered list: the first repository that contains
the theme wins. Entries are plain locations; the repository name is derived from
the location. The bare `default` entry is the reserved alias for the official
GitHub templates repository.

```tson
theme-repositories(
    "./my-themes"                    // name: my-themes
    "~/ntexup-themes"                // name: ntexup-themes
    default                          // github://thevpc/ntexup-templates
)
```

If no `theme-repositories(...)` declaration is present, `default` is used.
A local folder literally named `default` must be written `./default` so it is
not confused with the alias. Explicit `name: "location"` pairs are still accepted
for backward compatibility, but the key is ignored; use the derived name in
`@name/...` selectors.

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

theme("eniso#1.0")
```

| Variable | Effect |
|----------|--------|
| `documentTitle` / `documentSubtitle` / `documentAuthor` / `documentDate` / `documentVersion` | cover metadata |
| `documentColorAccent` | accent color index in palette (0..11) |
| `documentColors` | the 12-color palette array |
| `documentBg` / `documentSurface` / `documentLine` / `documentText*` | theme colors |
| `themeShowPalette` | show a demo palette slide |

## Theme values in styles

A theme value is an ordinary variable of the scope that declares it, so everything above applies: `:=`
declares an overridable default, `=` overrides it, and a variable set inside a group is visible only there.
`token("name")` reads one. Style declarations are stored unevaluated, so a bare variable name in a style is
not looked up (`color: accent` is the word `accent`). Call `token(...)` to read a value:

```tson
accent := "#075985"        // color
body-size := 2.5%P         // typography
gap := 2%P                 // spacing
reveal := 0                // motion (seconds)

styles {
    @question { font-size: token("body-size"), padding: token("gap") }
    @answer   { color: token("accent"), font-size: token("body-size"), reveal-after: token("reveal") }
}
```

One lesson can then be rendered with another theme by changing only the values in front of it (the
handout, projection and group-exercise decks differ in nothing else). `token(...)` also works in node
properties: `text("x", color: token("accent"))`.

| Case | Behaviour |
|------|-----------|
| Local override | A rule is resolved against the variables visible where its `styles` block is declared. Put `accent = "#aa0000"` and a `styles` block in a group (or use `token(...)` in a property) and only that scope changes. Rules declared in an outer scope keep the value they saw. |
| Missing value | `token("x", fallback)` returns the fallback quietly. Without one it logs a warning (`theme value 'x' is not defined`) and the declaration is dropped, so the next candidate in the cascade (or the engine default) applies. The rest of the rule still applies. |
| Derived values | Variables are evaluated when assigned, so `link = token("brand")` captures `brand` at that point. Override `brand` before that line for `link` to follow. |
| Cycles | Not possible: because values are evaluated at assignment, `a = token("b")` followed by `b = token("a")`, or `accent = token("accent")`, can only read what already exists. They resolve as missing values, with the warning or the fallback above, and never loop. |
| Unchanged decks | A rule without `token(` is not touched, so bare words such as `center` and `red` keep their meaning. |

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

The theme version file is the source of truth from which the index is
generated, and it uses the same table shape:

```tson
// classic/v1.0/ntexup-theme.tson
{name, version, binaries, layouts, recommended}
{classic, "1.0", "1.2.0.0", [small, medium, large], medium}
```

When the index has `layouts`, the loader does not need to open the theme file at
all. If an index omits `layouts`, it falls back to this theme table and then to
scanning the `templates/` folders. Run `nuts ntexup build-repo .` after changing
a theme so the index and derived binary indexes are regenerated. The metadata
normally lives in `<theme>/<version>/ntexup-theme.tson`; a theme-level
`<theme>/ntexup-theme.tson` is accepted as a fallback shared by all versions.
`build-repo` migrates old `theme(...)`/`template(...)` metadata and removes
`ndoc-*` indexes; `ndoc-*` files are no longer read at runtime.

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
    "github://youruser/yourrepo"
    default
)
theme("mytheme#1.0")
```

Or keep it local:

```tson
theme-repositories(
    "./themes"
)
theme("mytheme#1.0")
```

## Theme Inheritance

Set a theme as base and add your own overrides:

```tson
documentColorAccent = 1
theme("classic#1.0")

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
nuts ntexup bundle .            # fix in place, keeping versioned remote themes
nuts ntexup normalize .         # fix in place, vendoring themes too
nuts ntexup normalize . -o dist # write a normalized copy to dist/
nuts ntexup ntxn .              # write target/<name>.ntxn (archive)
nuts ntexup ntxb .              # write target/<name>.ntxb (bundle archive)
```

`bundle` / `normalize`:

- copies external themes into `themes/<name>/v<version>/theme` (local/absolute
  themes always; versioned remote themes only with `normalize`),
- copies external `include(...)` files/folders into `imports/`,
- copies external images/files into `assets/`,
- adds or refreshes `theme-repositories("./themes", ...)`,
- resolves computed includes such as `include(eitherPath(...))` to their final
  relative path (the expression is evaluated at normalization time),
- rewrites safe path literals to their new relative locations,
- rewrites `theme(...)` to its long `@themes/name#version` id,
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