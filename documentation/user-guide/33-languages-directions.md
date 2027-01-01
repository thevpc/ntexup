# Languages and directions

ntexup draws right-to-left text (Arabic, Hebrew, Persian, Urdu), mirrors the layout under it, shows Arabic-Indic digits, and renders one deck in several languages from one source. Three groups of properties do this:

| You want | Use |
|---|---|
| Arabic or Hebrew text, laid out from the right | `dir` (and `mirror`, `text-align`) |
| Glyphs a font does not have, digit shapes | `font-fallback`, `digits` |
| The same deck in English, French and Arabic | `locale`, `messages.<language>.tson`, `t()`, `--locale` |

```tson
page(dir: rtl) {
    ul(font-size: 3%P) {
        • "تُغذّى العناصر بالطور نفسه"
        • "3 عناصر، الكسب 2.15 dBi"
    }
}
```

The list has its bullets on the right, each line starts at the right edge, and `2.15 dBi` keeps its own left-to-right order inside the Arabic sentence.

> You need a font on the machine that has the glyphs. Noto Sans Arabic or DejaVu Sans cover Arabic. ntexup does not ship fonts; see [Fonts](#fonts-and-missing-glyphs).

## Direction: `dir`

`dir` is `ltr` (the default), `rtl`, or `auto`. It is **inherited**: set it on a page, a group or one node and everything below follows, until a descendant sets its own.

```tson
page(dir: rtl) {
    text("ينتقل النص من اليمين إلى اليسار")
    group(dir: ltr) {
        text("this block is left to right again")
    }
}
```

`auto` looks at the first strongly directional character of the text: Arabic or Hebrew letters give `rtl`, Latin letters give `ltr`, digits and punctuation do not count.

```tson
text("مخطط سميث يُظهر Γ", dir: auto)       // rtl
text("The Smith chart مخطط سميث", dir: auto) // ltr
```

Without `dir`, nothing changes: decks written before it existed render exactly as they did.

### What a direction does

**Text.** Lines start at the right edge, and a line that mixes scripts is ordered by the Unicode bidirectional algorithm: Latin words, numbers and symbols inside Arabic keep their own left-to-right order. Line breaking is unchanged.

**Layout.** Under `dir: rtl` these containers lay out from the right:

| Container | What mirrors |
|---|---|
| `grid`, `row`, `col` | the first column is the rightmost; `columns-weight`, spans and gaps keep their meaning in reading order; `draw-grid` lines too |
| `ul`, `ol` | bullets and numbers on the right, nested items indent leftwards |
| `table` | columns, cell padding and grid lines; the first column is on the right |

```tson
page(dir: rtl) {
    grid(2, 1, columns-weight: [1, 2]) {
        text("first: right, weight 1")
        text("second: left, weight 2")
    }
}
```

**What does not mirror.** Shapes, lines, connectors, graphs, plots, charts, 3D scenes, Smith charts, circuits and architecture diagrams are drawn as written: their geometry is physical. Only the text inside them follows `dir`. To keep a whole container as written, for instance a grid of figures, switch mirroring off:

```tson
page(dir: rtl) {
    group(mirror: false) {
        grid(2, 1) { image("a.png") image("b.png") }   // a on the left, b on the right
    }
}
```

`mirror` is inherited like `dir`. It has no effect under `ltr`.

### Alignment: `start` and `end`

`text-align` accepts `start` and `end`, which follow the direction: `start` is the left edge under `ltr` and the right edge under `rtl`; `end` is the opposite. `left`, `right`, `center` and `justify` are physical and never change.

```tson
text("ابدأ من هنا", dir: rtl, text-align: start)   // right edge
text("انتهِ هنا",   dir: rtl, text-align: end)     // left edge
text("always left", dir: rtl, text-align: left)
```

When `text-align` is not set, text follows the direction (`start`), with one exception: a text that has an explicit `position` keeps the old default (left), because a positioned text's box spans its container and flipping the default would throw it to the far edge. Set `text-align` on it if you want something else.

### Known limits

- A content-sized table, or a group of fixed size, sits at the left edge of its container even under `rtl`. Give it a `position` and `origin`, or a width, or set `mirror-position:true`.
- Equations (`eq`) and source blocks always read left-to-right, whatever the `dir`.
- `justify` stretches word spacing; Arabic kashida is not applied.

## Fonts and missing glyphs

A font draws only the characters it has. Java draws any other character as an empty box without a word, so ntexup does two things:

**It falls back.** When the font of a word lacks a character, ntexup tries the families of `font-fallback`, in order, and uses the first that has them. The default list is `Noto Sans Arabic`, `DejaVu Sans`, `SansSerif`. Italic is dropped when the fallback font has no italic, because Arabic has none. The fallback is chosen per word, so a word that mixes scripts takes the fallback font for all its letters.

```tson
text("Roboto draws this, a fallback draws مرحبا",
     font-family: "Roboto", font-fallback: ["Noto Sans Arabic", "DejaVu Sans"])
```

**It tells you.** If no font can draw a character, `nuts ntexup check` prints one warning per character, with the character, its code point and the font:

```
warning text: no font can display U+0980 (ঀ) with font 'Roboto'; it is drawn as an empty box.
        Install a font that has it or set font-family or font-fallback
```

`font-fallback` is inherited. In PDF output the fonts used are embedded (subset); this needs the font to be installed on the machine that builds the PDF. A character that only some other font has can appear in an image but as `?` in a PDF: check the PDF, not only the image, for scripts other than Arabic and Latin.

## Digits: `digits`

`digits` selects the digit shapes: `latin` (the default), `arabic-indic` (٠١٢٣٤٥٦٧٨٩), or `auto`, which uses Arabic-Indic digits under `dir: rtl` and Latin otherwise. It is inherited and changes only how 0 to 9 are drawn.

```tson
text("2026", digits: "arabic-indic")      // ٢٠٢٦
text("عام 2026", dir: rtl, digits: auto)  // عام ٢٠٢٦
```

## Several languages from one source

### Messages

Put the texts in files, one per language, next to the deck's `main.ntx`. A file is one TSON object of `"key": "text"`:

```tson
// messages.en.tson
{
  "deck.title": "Antenna arrays",
  "deck.point": "{0} elements, gain {1} dBi"
}
```

```tson
// messages.ar.tson
{
  "deck.title": "مصفوفات الهوائيات",
  "deck.point": "{0} عناصر، الكسب {1} dBi"
}
```

`{0}`, `{1}` are replaced by the arguments. Integers are written as they are; other numbers use the language's decimal separator (`2,15` in French) with at most two decimals and always Latin digits, so `digits` stays in charge of the shapes.

Use `t` in the deck:

```tson
content-slide(title: t("deck.title")) {
    body { text(t("deck.point", 3, 2.15)) }
}
```

`tl("ar", "deck.title")` names the language in the call, so a single page can show the same message in several languages. Both functions are evaluated when the deck is compiled.

### Choosing the language: `locale`

The language of a run, from the strongest:

1. a `locale` property on the node (inherited): `antenna-array(locale: "ar")`;
2. the `--locale` option, or the environment variable `NTEXUP_LOCALE`;
3. the deck variable `locale` (`locale = "fr"` in `main.ntx`);
4. `en`.

```bash
nuts ntexup pdf --locale=ar -i deck/ -o target/deck-ar.pdf
nuts ntexup pdf --locale=fr -i deck/ -o target/deck-fr.pdf
```

`t()` and `tl()` follow the option and the deck variable, not a node's own `locale`, because they run before drawing. A `locale` property changes the text a component draws for itself (below).

### Finding a message

For the language `ar-MA` ntexup tries `ar-MA`, then `ar`, then `en`, in the deck's `messages.<language>.tson` first and then in the bundle of the key's extension. A deck can therefore translate only what it needs and rely on English for the rest. A key nobody defines is shown as itself and reported once by `check`:

```
warning i18n: no message 'deck.titel' for locale ar (searched [ar, en])
```

The base name `messages` can be changed with the deck variable `messages` (`messages = "texts"` reads `texts.<language>.tson`).

### Text that components draw

Legends, headers, axis labels, table rows and the steps of animated matching scenarios that components generate come from the extension's own bundles, in English, French and Arabic. This covers the antenna components (`array-factor`, `radiation-pattern`, `antenna-array`, `wave-field`, `folded-dipole`, `loop-antenna`, `yagi-uda`) and the RF components (`link-budget`, `friis`, `radar-range`, `rf-budget`, `directional-coupler`, `wilkinson`, `filter-response`, `filter-layout`, `microstrip`, `stripline`, `coax`, `standing-wave`, `s-parameter-plot`, `tdr`, `bounce-diagram`, `fresnel-zone`, `ray-tracing-2d`, `smith-circuit` and the `smith-*` matching scenarios):

```tson
antenna-array(n: 6, locale: "fr", show-title)   // Réseau linéaire
antenna-array(n: 6, locale: "ar", show-title)   // مصفوفة خطية
```

```tson
link-budget(ptx: 20, gtx: 6, grx: 2, freq: 2.4e9, distance: 1000, locale: "ar")
smith-single-stub(zL: "25+j25", locale: "fr")
```

Symbols, units and formulas (`Z0`, `Γ`, `εeff`, `dBm`, `VSWR`) are the same in every language; only the words are translated. The explanatory messages that the matching solver itself produces ("forbidden region: g1=…") are English. `lang: "fr"` is the older name of `locale` and still works. A title you give yourself wins over the default: `antenna-array(title: "My array", locale: "ar")`.

An extension's keys start with its name (`antennas.wave-field.title`). To change one for your deck, define the same key in your `messages.<language>.tson`; the deck's file wins.

### One source, two directions

The direction is not derived from the language. For a deck that comes out in English and in Arabic, give each language a short main file and share the rest:

```tson
// main.ntx
locale = "en"
documentDir = "ltr"
include("common.ntx")
```

```tson
// main-ar.ntx
locale = "ar"
documentDir = "rtl"
include("common.ntx")
```

```tson
// common.ntx
themeName = classic
theme(themeName)
include("pages.ntx")        // uses t("...") everywhere
```

`documentDir` is read by the theme. With `"rtl"` every page of the theme gets `dir: rtl` and `mirror-position`, so the slides flip as a whole: header, footer, accent bars and art, the two- and three-column bodies, and the cover, section, thank-you and closing slides. All eight themes of `ntexup-templates` do this (`atelier`, `classic`, `eniso`, `ibtihel`, `lucid`, `meridian`, `orbit`, `pleat`).

### Mirroring absolute positions: `mirror-position` and `flip-x`

Themes place their parts with `position` and `origin`, so reflecting columns is not enough. Two properties finish the job; you need them only when you write a theme or a slide design of your own.

`mirror-position: true` makes a node and its descendants place their boxes from the right under `dir: rtl`: the box worked out from `position`, `origin` and `size` is reflected across the parent's box, so `position: (6, 6), origin: left` ends up at 94% with its right edge there. It is inherited and off by default, which is why a diagram you position by hand under `dir: rtl` stays as written. Text with an explicit `position` is aligned to the start of its mirrored box.

```tson
page(dir: rtl, mirror-position: true) {
    rectangle(position: (0, 0), size: (20, 100), origin: top-left)   // drawn on the right edge
    text("title", position: (6, 10), origin: left)                  // ends at the right
}
```

`flip-x: true` draws a node, and everything inside it, mirrored left to right about the middle of its own box. Reflecting the box of a full-page polygon, curve or picture changes nothing, because the box is the whole page, so decorative art needs the flip. It is not inherited; do not put text in a flipped node, the letters would be mirrored.

```tson
polygon(points: [(60, 0), (100, 0), (100, 100), (40, 100)], background-color: red, flip-x: true)
image("art/cover.svg", at: center, size: (100, 100), flip-x: true)
```

A theme sets both from one variable (`themeMirror`, true when `documentDir` is `"rtl"`). `mirror: false` on a group still keeps everything below it as written.

## Properties

| Property | Values | Inherited | Description |
|---|---|---|---|
| `dir` | `ltr`, `rtl`, `auto` | yes | base direction of text; mirrors `grid`, `row`, `col`, `ul`, `ol`, `table` |
| `mirror` | `true`, `false` | yes | `false` keeps a container laid out left to right under `rtl` |
| `mirror-position` | `true`, `false` | yes | reflects positioned boxes across their parent under `rtl` (themes) |
| `flip-x` | `true`, `false` | no | draws the node and its children mirrored about its own box |
| `text-align` | `start`, `end`, `left`, `right`, `center`, `justify` | yes | `start` and `end` follow `dir` |
| `digits` | `latin`, `arabic-indic`, `auto` | yes | digit shapes |
| `font-fallback` | list of families | yes | tried for characters the font lacks |
| `locale` | `ar`, `ar-MA`, `fr`, `en`, ... | yes | language of component text and of node-level lookups |

| Command line | Description |
|---|---|
| `--locale <language>` | language of the run; stronger than the deck's `locale` variable |

See also the [property reference](26-property-reference.md), the [CLI reference](25-cli-reference.md), and the feature gallery in the showcase deck (chapter 13).

## Code blocks and content-sized boxes

- A `source` block is always left-to-right, even inside a `dir:rtl` page, because code is. Write `dir:rtl` on the block itself to override this.
- A box without a `position` (an unsized table, for instance) stays where it is written, at the top left, under `dir:rtl`. Add `mirror-position:true` on the page or group to anchor it at the right edge.
