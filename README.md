<div align="center">

<img src="documentation/website/screenshots/00-banner.png" alt="ntexup — a declarative, text-based document and presentation generator" width="820">

**Write documents and slides like code.**

Real math, diagrams, plots, and 3D — in plain text, rendered to PDF, HTML, or the screen.

[![License: LGPL v3](https://img.shields.io/badge/License-LGPL_v3-blue.svg?style=flat-square)](LICENSE)
[![Java 25](https://img.shields.io/badge/Java-25-orange.svg?style=flat-square)](https://adoptium.net/)
[![Maven](https://img.shields.io/badge/Maven-3.9%2B-C71A36.svg?style=flat-square)](https://maven.apache.org/)
[![PRs welcome](https://img.shields.io/badge/PRs-welcome-brightgreen.svg?style=flat-square)](#contributing)

[Documentation](documentation/website/ntexup-doc.pdf) ·
[Quick start](#quick-start) ·
[Example deck](https://github.com/thevpc/ntexup-doc-slides) ·
[Templates](https://github.com/thevpc/ntexup-templates)

</div>

---

## Why ntexup?

Slides should be as easy to write, review, and reuse as code.

**PowerPoint** is manual and binary. **LaTeX** is powerful but heavy for everyday decks.
**Markdown** tooling is pleasant to write but falls short on equations, figures, and layout.

ntexup sits in the middle: a text-first format with the visual range of a presentation
tool and the workflow of a software project.

| | |
|---|---|
| **Declarative** | Describe content and layout; ntexup handles positioning, pagination, and rendering. |
| **Math-native** | LaTeX equations are first-class, inline or display. |
| **Diagram-ready** | PlantUML, plot2d, 2D shapes, 3D scenes, and images in the same document. |
| **Reusable** | Components, themes, and templates keep large decks consistent. |
| **Git-friendly** | Plain `.ntx` files mean readable diffs, branches, and code review. |
| **Extensible** | Add node types, functions, and renderers with the Java extension API. |

---

## See it in action

A single `.ntx` file on the left, the rendered page on the right — source code, a plot,
LaTeX math, shapes, and a UML diagram on one slide.

![Source and rendered output](documentation/website/screenshots/05-more-elaborate-example.png)

<table>
  <tr>
    <td width="50%" align="center">
      <img src="documentation/website/screenshots/23-grid-layouts.png" alt="Grid layouts and spanning"><br>
      <sub><b>Responsive layouts</b> — grids, weights, colspan, rowspan</sub>
    </td>
    <td width="50%" align="center">
      <img src="documentation/website/screenshots/29-complex-3d-scenes.png" alt="Complex 3D scenes"><br>
      <sub><b>3D scenes</b> — boxes, spheres, pyramids, helices</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="documentation/website/screenshots/31-plot-lines.png" alt="Plot lines and areas"><br>
      <sub><b>Plots</b> — curves, areas, and mathematical functions</sub>
    </td>
    <td width="50%" align="center">
      <img src="documentation/website/screenshots/33-network-diagrams.png" alt="Network diagrams"><br>
      <sub><b>Network diagrams</b> — infrastructure maps from PlantUML</sub>
    </td>
  </tr>
  <tr>
    <td width="50%" align="center">
      <img src="documentation/website/screenshots/32-gantt-diagrams.png" alt="Gantt diagrams"><br>
      <sub><b>Gantt charts</b> — timelines, dependencies, milestones</sub>
    </td>
    <td width="50%" align="center">
      <img src="documentation/website/screenshots/16-color-functions.png" alt="Color functions and gradients"><br>
      <sub><b>Styling</b> — CSS-like themes, gradients, color functions</sub>
    </td>
  </tr>
</table>

The full feature tour is available as a ready-to-run deck:
[ntexup-doc-slides](https://github.com/thevpc/ntexup-doc-slides).

---

## Quick start

### 1. Install Nuts

Nuts is the package manager that distributes and runs ntexup.

```bash
curl -s https://thevpc.net/nuts/install-latest.sh | bash
# restart your terminal so the `nuts` command is available
```

### 2. Install ntexup

```bash
nuts -y install ntexup
```

### 3. Create and preview a deck

```bash
mkdir my-deck && cd my-deck
nuts ntexup new -t=classic:medium --show
```

The viewer refreshes automatically whenever you save a `.ntx` file.
To browse the built-in documentation deck instead:

```bash
nuts ntexup documentation
```

### 4. Render

```bash
nuts ntexup pdf   . -o my-deck.pdf      # vector PDF
nuts ntexup image . -o target/img       # one PNG per page
nuts ntexup html  .                     # browser-ready HTML
nuts ntexup check .                     # validate every page, write nothing
```

PDF and image rendering work headless. The interactive viewer needs a display.

---

## A taste of the syntax

```tson
documentColorAccent = 3
theme("classic:medium#1.0")

content-slide(title: "Why ntexup?", variant: 2) {
    body {
        grid(1, 4) {
            text("Write it. Render it. Version it.", font-size: 4%P, font-bold)
            ¶ Math, diagrams, and plots live next to your text.
            eq("x = \\frac{-b \\pm \\sqrt{b^2 - 4ac}}{2a}", at: center)
            rectangle(size: (120, 60), background: cornflowerblue, at: center)
        }
    }
}
```

Documents are written in **TSON**, a human-readable superset of JSON. On top of it,
ntexup adds variables, expressions, loops, conditionals, functions, and reusable
components — so a deck can be generated as well as written.

```tson
@define chapter(number, title) {
    page {
        text(title, font-size: 6%P, font-bold, at: top)
        text("Chapter ${number}", font-size: 2%P, at: bottom)
    }
}

for (i: [1 -> 3]) {
    chapter(i, "Section " + i)
}
```

---

## What you can build

| Authoring | Content | Output |
|---|---|---|
| TSON syntax · variables, loops, conditions · reusable components · themes and templates · CSS-like styles · multi-file projects and GitHub includes | LaTeX math · Markdown and rich text · syntax-highlighted code · 2D and 3D shapes · plot2d · PlantUML UML, Gantt, network, and wireframe diagrams · tables and scoreboards · PNG, JPEG, SVG, GIF, WebP, and AVIF images | Vector PDF · HTML · PNG images · live auto-refreshing viewer · headless CLI · Java extension API |

---

## Documentation

| Resource | What is inside |
|---|---|
| [User guide](documentation/user-guide/00-index.md) | Installation, document structure, styling, diagrams, output, troubleshooting |
| [Developer guide](documentation/developer-guide/00-index.md) | Engine pipeline, extension development, programmatic API, testing |
| [CLI reference](documentation/user-guide/25-cli-reference.md) | Every command and option |
| [PDF manual](documentation/website/ntexup-doc.pdf) | Printable version of the documentation |

---

## Under the hood

| Piece | Role |
|---|---|
| **Java 25** | Runtime, rendering, and extension language |
| **Nuts** | Package management, dependency resolution, and application bootstrap |
| **TSON** | The data notation that `.ntx` documents are built on |
| **Java2D + Swing** | Shared drawing model behind the PDF, HTML, image, and screen renderers |

Building from source requires **JDK 25** and **Maven 3.9+**:

```bash
git clone https://github.com/thevpc/ntexup.git
cd ntexup
mvn verify
```

The reactor uses the repository settings committed in `.mvn/`; no workstation-specific
Maven mirror is required.

---

## Related projects

| Project | Description |
|---|---|
| [ntexup-doc-slides](https://github.com/thevpc/ntexup-doc-slides) | A complete deck that demonstrates every feature, component, and layout |
| [ntexup-templates](https://github.com/thevpc/ntexup-templates) | Themes and project templates to start from |
| [Nuts](https://github.com/thevpc/nuts) | The package manager behind ntexup |
| [TSON](https://github.com/thevpc/tson) | The syntax that powers `.ntx` documents |

---

## Contributing

Contributions are welcome — bug reports, feature proposals, documentation fixes, and
pull requests.

- Open an [issue](https://github.com/thevpc/ntexup/issues) for bugs or ideas.
- Run `mvn verify` before submitting code changes.
- Validate decks with `nuts ntexup check .`.
- Read the [developer guide](documentation/developer-guide/00-index.md) before adding
  node types, functions, or renderers.

If you use an IDE, install `.ntx` syntax highlighting with:

```bash
nuts ntexup install-editor-syntax=vim vscode kate intellij gedit notepad-plus-plus
```

Keep only the editors you actually use.

---

## Author & license

Developed and maintained by [thevpc](https://github.com/thevpc).

Released under the [GNU Lesser General Public License v3](LICENSE).
