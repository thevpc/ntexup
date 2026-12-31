# Design: right-to-left text, Arabic and internationalisation

Status: **all four phases done** (2026-12-29). Phase 1: `dir`, `digits`, `font-fallback`, `start`/`end`, bidi row ordering, shaped width measurement, missing-glyph warning. Phase 2: inheritance of `dir`, `mirror`, grid/row/col, lists and tables mirrored, classic theme header/footer/columns. Phase 3: `locale`, TSON bundles, `t()`/`tl()`, `--locale`, antennas bundles. Phase 4: user-guide chapter 33 ("Languages and directions"), property and CLI reference rows, showcase chapter 13. Afterwards: all eight themes mirror (4.4). Still open: `rf` text and the gaps listed in 4.1 to 4.4.

## 1. Goals

1. A deck can be written in Arabic (or Hebrew, Persian, Urdu) and render correctly: shaped glyphs, correct bidirectional ordering, text starting at the right edge, bullets and columns mirrored.
2. `ltr` and `rtl` content can be mixed in one deck, one page, one paragraph.
3. A general way to localise the **labels and text that components generate** (chart legends, antenna headers, "Sources" captions, theme chrome), and the strings of a deck itself, so one deck can be rendered in several languages.
4. Existing decks render byte-for-byte as before when nothing new is used.

Non-goals: translating content automatically; right-to-left *math* (equations stay left-to-right); mirroring physical diagrams (Smith chart, circuits, 3D, plots).

## 2. What exists today (findings)

| Area | State |
|---|---|
| Direction | No bidi, RTL or `ComponentOrientation` handling anywhere in `core`, `lib`, `extensions`, `renderers`. |
| Glyph shaping | Java2D `drawString` already shapes and orders Arabic. A test with `مرحبا بالعالم Hello 123` rendered correctly in `SansSerif` and `DejaVu Sans` (JDK 25, Linux). |
| Fonts | The classic theme font (Roboto) has **no Arabic glyphs**; `canDisplayUpTo` returns 0 and the text draws as empty boxes. Nothing falls back to another font. |
| `lang` | `NTxPropName.LANG` means the *programming language* of a `source(...)` block. It cannot also mean the document language. |
| Component strings | Hard-coded in builders. The antennas module has a private convention: a `lang` property and `AntennaKit.tr(lang, en, fr)`, English by default. No other module localises anything. |
| Text layout | `NTxGraphicsImpl.drawString(String, x, y, NTxTextOptions)` draws with an `AttributedString` or a plain string. Line wrapping and alignment are in `NTxTextRendererBuilderImpl`; `text-align` accepts `left`/`center`/`right`/`justify` only. |
| Lists and grids | `NTxListHelper` and `NTxGridRendererHelper` place bullets and columns from the left, with no direction input. |

### 2.1 Spike results (2026-12-29)

Test decks with Arabic text, rendered with `nuts ntexup image` and `nuts ntexup pdf` (JDK 25, Linux, system fonts).

| Question | Result |
|---|---|
| Does the existing word wrapper order Arabic correctly? | **Yes.** `مرحبا بالعالم` and a four-word wrapped line came out in correct right-to-left word order in both PNG and PDF; mixed Arabic/Latin/`Γ`/`Ω` lines were ordered correctly too. The assumption "only the line origin and alignment change" held for these cases. |
| Alignment | Arabic lines start at the **left** (the default `text-align:left`). `text-align:right` on a sized box works, so `start`/`end` only need to map to it. |
| Does the PDF renderer embed Arabic fonts? | **Yes.** `pdffonts` shows `DejaVuSans`, `-Bold` and `-Oblique` as embedded, subset CID TrueType (Identity-H). The renderer scans system font directories (`registerSystemFonts`), so bundling a font is optional but a bundled font would need registering from the classpath. |
| PDF spacing | The PDF output has **uneven gaps between Arabic words** (some wide, some tight) where the PNG is even. Cause not found; probably per-chunk positioning from measured widths that differ from the PDF font metrics. Needs a fix in phase 1. |
| Missing glyphs | `font-family:"Roboto"` with Arabic text draws **empty boxes** with no warning. Bold Arabic works, but *italic* Arabic also draws boxes, because `DejaVu Sans Oblique` has no Arabic glyphs. Arabic has no italic, so the fallback has to ignore the italic style. `check` reported 0 warnings in both cases, so the glyph warning in section 3.2 is required, not optional. |

Not tested: justified text, lists, grids, Roboto fallback with a theme loaded, the HTML and screen renderers.

## 3. Design

### 3.1 Properties

| Property | Values | Inherits | Meaning |
|---|---|---|---|
| `dir` | `ltr`, `rtl`, `auto` | yes | Base direction of everything below the node. Default `ltr` (unchanged behaviour). `auto` picks the direction from the first strongly directional character of each paragraph. |
| `locale` | BCP 47 tag (`ar`, `ar-MA`, `fr`, `en-GB`) | yes | Language for message lookup and number formatting. Default `en`. Setting `locale` to a right-to-left language does **not** change `dir` unless `dir:auto` is in effect, so the two stay explicit. |
| `text-align` | adds `start`, `end` | yes | Logical alignment. `start` is left under `ltr` and right under `rtl`. The current default `left` becomes `start`; for `ltr` this is identical. |
| `digits` | `latin`, `arabic-indic`, `auto` | yes | Digit shapes. `auto` follows `locale` (`ar` gives Arabic-Indic, `ar-MA` and `fr` give Latin). Implemented with `java.awt.font.NumericShaper`. |
| `font-fallback` | list of family names | yes | Used per run when the primary font cannot display a character. Default `["Noto Sans Arabic", "DejaVu Sans", "SansSerif"]`. |

`lang` stays reserved for `source(...)`. The antennas `lang` property becomes a deprecated alias of `locale` (`fr` and `en` keep their meaning).

Logical position anchors (`at: start`, `at: end`) are **not** introduced in phase 1. `position`, `at:left` and `at:right` stay physical, so existing coordinates never move.

### 3.2 Text (phase 1)

- `NTxTextOptions` carries the resolved `dir`. When it is `rtl`, the text is passed to Java2D as an `AttributedString` with `TextAttribute.RUN_DIRECTION = RUN_DIRECTION_RTL` and the paragraph is laid out with `TextLayout`/`LineBreakMeasurer`, which also gives correct bidi reordering of mixed runs.
- Width measurement (`getFontMetrics().stringWidth`) is direction-independent, so the existing word wrapper keeps working; only the **line origin** and `start`/`end` alignment change.
- Font fallback: a small `NTxFontResolver` returns, for a string, a `Font` that can display it, trying the node font and then `font-fallback`. Mixed runs (Latin inside Arabic) are split into attributed runs, each with its own font. When no font can display a character, the `check` command reports a warning that names the character and the font list.
- Source blocks, equations (`eq`) and inline code are forced to `ltr` regardless of the inherited `dir`.

### 3.3 Mirroring (phase 2)

Under an effective `rtl`:

- **Lists:** bullet or number on the right, indent grows leftwards, `bullet-align` unchanged.
- **`row` / `grid` / `col`:** column 1 is the rightmost; `columns-weight` keeps its order (first weight applies to the first, i.e. rightmost, column). A property `mirror:false` on a container opts out, for diagrams laid out in a grid.
- **Theme chrome:** the page templates (`content-slide` title row, chapter label, footer author/date) read `dir` from the page and flip their anchors. Templates are `.ntx`, so this is a change in `ntexup-templates`, not Java.
- **Tables:** column order flips; cell text follows the cell's `dir`.
- **Not mirrored:** shapes, lines, connectors, graphs, 3D, plots, charts' axes, Smith charts, circuits, architecture diagrams. Their text labels are shaped and bidi-ordered but positioned as in LTR. A page can have `dir:rtl` and still contain an LTR diagram; the diagram nodes set `dir:ltr` themselves where needed (the builders of the extensions do it by default).

### 3.4 Internationalisation (phase 3)

**Bundles.** Message files in TSON, one per language, looked up as `<bundle>.<language>[-<region>].tson`:

```tson
// messages.ar.tson
{
  "deck.welcome": "مرحبا بكم",
  "antennas.array-factor.title": "معامل المصفوفة السريع",
  "antennas.visible-region": "المنطقة المرئية: [{0}°, {1}°]"
}
```

Lookup chain for `locale = ar-MA`: `ar-MA` → `ar` → default bundle (English). A missing key returns the English text, and `check` reports it as a warning with the key and the locale.

**In decks:**

```tson
import-messages("messages")        // loads messages.<locale>.tson next to the deck
locale = "ar"
dir = auto

text(t("deck.welcome"))
text(t("antennas.visible-region", 10, 60))
```

`t(key, args...)` is a function in `ntexup-extension-stdlib`. Message arguments use `{0}`, `{1}` placeholders and are formatted with the locale (decimal separator, digits).

**In Java extensions:**

```java
// ntexup-api
public interface NTxI18n {
    String text(String key, Object... args);        // resolved for the current locale
    Locale locale();
}
// obtained from the render context
String title = ctx.i18n().text("antennas.array-factor.title");
```

Each extension ships its defaults as classpath resources, `META-INF/ntexup/i18n/<extension>.<lang>.tson`, loaded at import time. Resolution order, first hit wins: deck bundle, extension bundle for the locale, extension English bundle, the key itself. A deck can therefore override any component string without touching Java.

**Selecting the locale.** Order: `--locale` CLI option, `locale` in the deck, system default. `nuts ntexup pdf --locale=ar -i deck.ntx` renders the same source in Arabic; combined with the multi-target CLI this gives one PDF per language from one run.

**Migration.** The antennas builders call `AntennaKit.tr(lang, en, fr)` in about 15 places. They move to keys (`antennas.*`), with the English text in `antennas.en.tson` and the existing French text in `antennas.fr.tson`. `lang:"fr"` keeps working through the alias. `rf` has no localised strings today; its labels move to keys when the extension is next touched.

### 3.5 Where the changes land

| Module | Change |
|---|---|
| `ntexup-api` | `NTxPropName.DIR/LOCALE/DIGITS/FONT_FALLBACK`; `NTxI18n`; `NTxTextOptions.dir` |
| `ntexup-engine` | direction inheritance in the style cascade; `NTxFontResolver`; `drawString` with run direction; text renderer origin and `start`/`end`; bundle loader |
| `ntexup-extension-layout` | list and grid mirroring (`NTxListHelper`, `NTxGridRendererHelper`) |
| `ntexup-extension-stdlib` | `t()` function, `import-messages` |
| `ntexup-extension-text` | `source` and `eq` forced `ltr` |
| `ntexup-desktop` | `--locale` option; `check` reports missing keys and missing glyphs |
| `ntexup-templates` | RTL-aware page templates |
| `ntexup-extension-antennas` | migration to keys |
| `ntexup-doc-slides` | new chapter "Languages & directions" with an Arabic example |

## 4. Phases

1. **Direction and Arabic text.** `dir`, `font-fallback`, `digits`, `start`/`end`, font resolver, `check` glyph warning. Done when a one-page Arabic slide with a bullet list and mixed Latin text renders correctly to PNG and PDF.
2. **Mirroring.** Lists, grids, tables, page templates, `mirror:false`. Done when the Arabic version of a template page is the mirror image of the English one.
3. **i18n.** `locale`, bundles, `t()`, `NTxI18n`, `--locale`, antennas migration. Done when the antennas chapter renders in English, French and Arabic from the same source with no text left in Java.
4. **Documentation.** User-guide chapter, `26-property-reference.md` rows, and this document updated from "proposal" to "reference".

**Showcase.** Each phase adds its pages to the doc-slides deck, in a new chapter `0970-languages` ("Chapter 13 · Languages & directions", listed in the agenda, the README map and `TestShowcaseDeck`):

| Phase | Pages |
|---|---|
| 1 | `0100-direction-and-scripts`: an Arabic paragraph, a mixed Arabic/Latin line, `dir:auto`, `digits`, and the font fallback |
| 2 | `0110-mirrored-layout`: the same list, grid and table under `ltr` and `rtl` side by side; `mirror:false` for a diagram |
| 3 | `0120-locale-and-bundles`: one slide rendered in English, French and Arabic from one source and three bundles; `0130-components-in-arabic`: an antennas page with `locale:"ar"` |

The Arabic pages need an Arabic-capable font on the machine that builds the deck; if none is found they must degrade to a `check` warning, not a crash.

Each phase is shippable on its own and leaves existing decks unchanged.

### 4.1 Phase 1 as built

Differences from the design above, and what is still missing:

- **Fallback is per token (word), not per run.** `NTxTextOptions.sampleText` is the token's text; when the font cannot display it, `NTxFontFallback.pick` replaces the font for the whole word. A word that mixes scripts therefore takes the fallback font for its Latin letters too.
- **Where it lives:** `NTxDirection` and `NTxFontFallback` in `ntexup-api`; direction, `start`/`end` and digits resolved in `NTxValueByName` (`getDirection`, `getTextAlign(ctx, sample)`, `useArabicIndicDigits`); token reordering (`visualOrder`, `java.text.Bidi`), digits and the missing-glyph warning in `NTxTextRendererBuilderImpl`; shaped width in `NTxGraphicsImpl.getStringBounds`.
- **PDF spacing** is fixed: the PDF graphics measured isolated glyph widths for Arabic, so words were spaced too far apart. Text with right-to-left characters is now measured with `TextLayout`.
- **Known gap:** scripts outside the system fonts' coverage (an Ethiopic test word) draw correctly in PNG but as `???` in PDF.
- **Not done:** mirroring of lists, grids, tables and page templates (phase 2), `locale` and bundles (phase 3), `font-fallback` for equations and source blocks.
- **Behaviour change to know about:** `text-align:start` and `end` used to mean `left` and `right`; with `dir` unset they still do.

### 4.2 Phase 2 as built

- **Inheritance.** `dir`, `digits`, `font-fallback` and `mirror` now cascade to descendants: `DefaultNTxRendererContext.resolveNode` passes the parent's computed value of each as a default style of the child (a child's own declaration wins). A container that resets its default styles must keep them with `NTxValueByName.keepingDirection`; `group` was the one that did.
- **Grid, row, col.** `NTxGridRendererHelper.computePositions` lays out left to right, then reflects every cell across the grid's own box, so weights, spans and gaps keep their meaning in reading order. The `draw-grid` lines are reflected too.
- **Lists.** In `NTxListHelper.layout` the bullet column sits at the right edge and the indent grows leftwards; item text that shrinks to its own width is pushed against the bullet.
- **Tables.** `NTxTableBuilder` reflects cells, paddings and grid lines. Cells are measured with `text-align:left`, because text aligned to the end of the wide measuring box would otherwise measure as wide as the box (the table came out as wide as the page).
- **Default alignment of positioned text.** A text with an explicit `position` keeps the old default (left): its box spans the container, so a default of `start` = right would throw it to the far edge. Unpositioned text follows `dir`.
- **Theme.** `classic` mirrors `content-slide` (accent spine, section label, title, footer, two- and three-column bodies) when `main.ntx` sets `documentDir = "rtl"` before the theme. The other seven themes and `section-slide`, `thankyou-slide`, the cover and the closing slide are not done.
- **Known gaps.** Content that shrinks to its own width (a table, a group of fixed size) stays at the left edge of its container; set `position` and `origin`, or give it a width. Equations and source blocks are not forced to ltr yet. Nested list sub-items take a different default style than their parent (not related to direction).

### 4.3 Phase 3 as built

Differences from the design in section 3.4:

- **Where:** `NTxMessages` in `ntexup-api` (`net.thevpc.ntexup.api.i18n`), not a service interface: `NTxMessages.text(ctx, key, args...)` for components, `locale(ctx)` for the language. There is no `NTxI18n` object.
- **Deck bundles are found by convention**, not by an `import-messages` directive: `messages.<language>.tson` in the folder of the deck's main file (the deck variable `messages` changes the base name). A folder deck (`-i deck/`) uses that folder.
- **Extension bundles:** `META-INF/ntexup/i18n/<namespace>.<language>.tson`, where the namespace is the key text before the first dot. The engine registers the class loader of every extension it loads (`NTxNodeBuilderList`), so a key such as `antennas.wave-field.title` finds its bundle from a deck, too.
- **Order of lookup:** the deck bundle, then the extension bundle, each over `ar-MA, ar, en`. A deck can therefore override any component text.
- **Locale precedence:** a node's `locale` property (inherited), the `--locale` option (`-Dntexup.locale`), the deck variable `locale`, then `en`.
- **`t()` and `tl()`** are evaluated when the deck is compiled, so they follow the deck variable or the option, not a node's own `locale`. `tl("ar", "key")` names the locale in the call. A component that draws its own text follows the node's `locale` at draw time.
- **Placeholders** `{0}`, `{1}`: integers as they are, other numbers with the locale's decimal separator and at most 2 decimals, always Latin digits (use `digits` for shapes).
- **Missing keys** answer the key and log one warning per locale and key, which `check` prints.
- **Migrated:** every antenna component that draws text: `array-factor`, `radiation-pattern`, `antenna-array`, `wave-field`, `folded-dipole`, `loop-antenna` and `yagi-uda` (`dipole-current` has none). English, French and Arabic; `AntennaKit.tr` is gone. `lang:"fr"` still works as an alias of `locale`. `TestMessages` checks that the three bundles define the same keys. Plurals are separate keys (`yagi-uda.reflectors.one` / `.other`); Arabic's dual and few forms are not distinguished.
- **`rf` (4.5)** is migrated too. Some numbers in the Yagi-Uda label (the input impedance) are printed unformatted; this predates the migration.
- **Known limits:** the array-factor header is a fixed-size box, so long Arabic lines overflow it; the title of a small `antenna-array` is clipped by its cell.

### 4.4 Themes

- **`mirror-position`** (inherited, default false): in `NTxValueByName.defaultSelfBounds2D` and `selfBounds2D` the box made from `position`, `origin` and `size` is reflected across the parent's box when `isPositionMirrored(ctx)` (rtl, `mirror` not false, flag set). This replaces editing every `position` of every theme: a theme only sets it on its pages. Positioned text then defaults to `start` alignment, because its box was mirrored.
- **`flip-x`** (not inherited): `NTxNodeRendererBase.render` mirrors the graphics about the middle of the node's own box (the way `rotate` is done), for art that carries absolute points or is a picture, whose box is the whole page: `polygon`, `cubic-curve`, `image`.
- **`withDefaultStyles` keeps the inherited properties.** Every shape builder replaces its context's defaults with an empty set; that dropped `dir` and the rest, so shapes never saw `mirror-position`. `DefaultNTxRendererContext.withDefaultStyles` now merges them back (`keepInherited`).
- **Themes:** each of the eight theme files declares `documentDir` and `themeMirror`, opens every page with `page(dir: documentDir, mirror-position: themeMirror, ...)`, and adds `flip-x: themeMirror` to its art (`polygon(points...)` in `ibtihel`, `pleat` and `orbit`, `cubic-curve` in `orbit`, the `art/*.svg` images of `pleat`). `classic`'s earlier hand-made `themeFlip` edits were replaced by this.
- **Tested:** `TestThemesRtl` renders a content slide and a cover in every theme in both directions and checks that the title band's ink is reflected across the page; `TestRtlLayout` covers `mirror-position` and `flip-x` on their own.
- **Not done:** `mirror-position` also reflects positioned content you put inside a themed slide; wrap what must stay as written in `group(mirror: false)`. Text inside a `flip-x` node would be mirrored; art is kept free of text.

### 4.5 The `rf` extension

- **143 keys** in `rf.{en,fr,ar}.tson`, read with `ChartProps.msg(rc, key, args...)` (a thin wrapper of `NTxMessages.text`). Every builder accepts `locale` (`ChartProps.withLocale(PARAMS)`).
- **Covered:** titles, axis labels, table rows and port names, annotations, and the whole text of the five animated scenarios (`single-stub`, `double-stub`, `quarter-wave`, `l-match`, `vswr-demo`): step titles and descriptions, subtitles, footers.
- **Left as they are:** symbols and units (`Z0`, `Γ`, `εeff`, `dBm`, `VSWR`, `FSPL`, `S21`), the stub and filter *type words* that the user passes as property values (`lowpass`, `butterworth`), and the error messages built by `MatchingSolvers` (for example "forbidden region: g1=…"), which are shown as the detail of a step.
- **`shortLabel()` stays English.** `MatchingSolvers.Element.shortLabel()` is also compared with the `topology` property to filter solutions, so the scenarios build their displayed labels with a localized helper instead.
- **Tests:** `RfMessagesTest` (in the module) checks that every key the code uses is defined, that no key is unused, and that the three languages define the same keys; `TestMessages` renders five rf components in each language and compares them with the node-level `locale`.

## 5. Testing

- **Unit:** direction inheritance; `auto` detection; fallback chain; bundle lookup order; missing-key behaviour; placeholder formatting per locale.
- **Render tests** (dump or image renderer, as the other extensions do): an Arabic paragraph, a mixed Arabic/Latin line, an `rtl` list, an `rtl` grid; assertions on reported bounds (text right edge at the box right edge, column 1 right of column 2) rather than pixel comparisons.
- **Golden images** for two or three Arabic pages, reviewed by eye the first time.
- **Regression:** the existing `TestShowcaseDeck` must keep passing unchanged, which proves item 4 of the goals.
- **Environment:** tests that need Arabic glyphs must skip (not fail) when no Arabic-capable font is installed.

## 6. Risks and open questions

- **Fonts in PDF.** Embedding an Arabic font in PDF output depends on the PDF renderer's font handling; this has not been checked. A system Arabic font may not exist on another machine, so reproducible output may need a bundled font (Noto Sans Arabic is under the SIL Open Font License). Decision needed: bundle or rely on system fonts.
- **PDF word spacing** for Arabic is uneven (see 2.1); fix and verify before phase 1 is done.
- **Justification and kashida.** `text-align:justify` for Arabic normally stretches with kashida; Java2D does not. Phase 1 justifies by word spacing only.
- **Line breaking** of Arabic with `LineBreakMeasurer` versus the engine's own word wrapper: the first is more correct, the second is what the layout checker (`PageLayoutCheck`) and text-fit logic already understand. The design assumes the existing wrapper stays and only the origin changes; this needs a spike before phase 1 is committed.
- **Animation and click groups** that reveal list items in order follow document order, which is logical order, so they should be unaffected; not verified.
- **Bundle format.** *Decided (2026-12-29): TSON*, for decks and for extension defaults, so there is one syntax everywhere. `.properties` was rejected despite being more familiar to translators.
- **Name `locale`.** Chosen to avoid the existing `lang` meaning; open to a different name.
- **Hebrew and other scripts** need only fonts and the same `dir` mechanism, but no test content is planned beyond Arabic.
