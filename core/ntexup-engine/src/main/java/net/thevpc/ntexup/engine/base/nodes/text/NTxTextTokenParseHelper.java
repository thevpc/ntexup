package net.thevpc.ntexup.engine.base.nodes.text;

import net.thevpc.ntexup.api.document.elem2d.NTxPoint;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.renderer.text.*;
import net.thevpc.ntexup.api.util.NTxColors;
import net.thevpc.nuts.collections.NCharQueue;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.spi.NCodeHighlighter;
import net.thevpc.nuts.text.*;
import net.thevpc.nuts.util.NStringUtils;

import java.awt.*;
import java.util.*;
import java.util.List;
import java.util.function.Consumer;

/**
 * Parses an ntexup rich text into a flat list of {@link NTxTextToken}.
 *
 * <p>Text markup ({@code **bold**}, {@code *italic*}, {@code ##:style:text##},
 * {@code ###text###}, {@code ```verbatim```}, {@code \escapes}, ...) is delegated to the
 * {@code MTF} parser of nuts through {@link NCodeHighlighter#of(String)}. Languages are
 * <b>not</b> delegated: ntexup resolves {@code [[lang: source]]} and the flavor specific
 * inline separators (such as {@code \(}...{@code \)}) <b>before</b> handing the remaining
 * text over to nuts, because a language may be rendered as an image (as done by the
 * {@code eq}/{@code latex-equation} flavor) which nuts knows nothing about.
 *
 * <p>A language region is replaced in the text given to nuts by an inert private use
 * placeholder, so that markup may span a language (as in {@code *italic [[eq: x]] italic*}).
 * Placeholders are restored while converting the nuts {@link NText} tree back to tokens.
 * A language that no ntexup flavor supports is kept as plain text, brackets included.
 *
 * <p>Two nuts facts make this pre-processing necessary, and neither is a nuts defect:
 * <ul>
 *   <li>the flavor separators that are not an {@code [[lang: ...]]} block (typically the LaTeX
 *       {@code \(}...{@code \)} pair) are not known to the {@code mtf} parser at all, so ntexup
 *       must recognize them itself;</li>
 *   <li>the nuts {@code normalize()} transform, which ntexup needs because it is what resolves
 *       theme/palette style references (for example {@code ##:p1 text##} becomes a concrete
 *       color), flattens the tree to render primitives and turns nested {@code NTextCode} nodes
 *       (the {@code [[lang: ...]]} flavors) into plain text, dropping the qualifier that selects
 *       the flavor.</li>
 * </ul>
 * Masking the regions before {@code mtf} and restoring them afterwards keeps the flavor nodes
 * out of {@code normalize()}'s flattening while still letting it resolve the surrounding styles.
 * The {@code mtf} parser itself already keeps an {@code [[lang: ...]]} region (as an
 * {@code NTextCode} node) correctly nested inside any markup, so no change is needed on the nuts
 * side.
 *
 * <p>When the {@code mtf} code highlighter is not available (nuts-runtime is resolved at
 * runtime by the nuts boot class loader and may be missing), the legacy hand written
 * tokenizer is used as a fallback.
 */
class NTxTextTokenParseHelper {

    private static final String MTF_FORMAT = "mtf";
    private static final int PLACEHOLDER_BASE = 0xE000;
    private static final int PLACEHOLDER_MAX = 0xF8FF;

    private List<NTxTextRendererFlavor> flavors;
    private NTxNodeBuilderContext builderContext;
    private NTxTextRendererFlavorParseContext parseContext;
    private Set<String> parsePrefixes;
    private int parsePrefixesMaxLength;
    private NTxRendererContext rendererContext;
    private boolean warnedMissingMtf;
    private final List<Placeholder> placeholders = new ArrayList<>();
    // Keep symbolic styles (primary, secondary, palette indexes) instead of letting
    // nuts resolve them against its ANSI terminal theme. ntexup maps them to the
    // document palette, so a `##heading##` follows the presentation theme instead
    // of becoming bright cyan (the nuts default for primary).
    private NTextTransformConfig nconfig = new NTextTransformConfig().applyTheme(false).normalize(true).basicTrueStyles(true);

    public NTxTextTokenParseHelper(NTxRendererContext rendererContext, NCharQueue cq, NTxNodeBuilderContext builderContext) {
        this.rendererContext = rendererContext;
        this.flavors = rendererContext.engine().textRendererFlavors();
        this.builderContext = builderContext;
        this.parseContext = new MyNTxTextRendererFlavorParseContext(rendererContext, cq);
        init();
    }

    public NTxTextTokenParseHelper(NTxTextRendererFlavorParseContext parseContext, NTxNodeBuilderContext builderContext) {
        rendererContext = parseContext.rendererContext();
        this.flavors = parseContext.rendererContext().engine().textRendererFlavors();
        this.builderContext = builderContext;
        this.parseContext = parseContext;
        init();
    }

    private void init() {
        parsePrefixes = new HashSet<>();
        for (NTxTextRendererFlavor flavor : flavors) {
            for (String p : flavor.parsePrefixes()) {
                int ln = p.length();
                if (ln > 0) {
                    parsePrefixes.add(p);
                    if (ln > parsePrefixesMaxLength) {
                        parsePrefixesMaxLength = ln;
                    }
                }
            }
        }
    }

    public NTxTextRendererFlavor resolveFlavor(String s) {
        String self = builderContext == null ? null : builderContext.id();
        for (NTxTextRendererFlavor flavor : flavors) {
            // never delegate a fenced block to the flavor of the node being rendered,
            // otherwise ```text inside a text node re-parses itself forever
            if (self != null && self.equals(flavor.type())) {
                continue;
            }
            for (String p : flavor.parsePrefixes()) {
                int ln = p.length();
                if (ln > 0) {
                    if (p.equals(s)) {
                        return flavor;
                    }
                    if(("[["+s+":").equals(p)){
                        return flavor;
                    }
                }
            }
        }
        return null;
    }

    public List<NTxTextToken> parse() {
        NCodeHighlighter mtf = mtfHighlighter();
        if (mtf == null) {
            return parseLegacy();
        }
        StringBuilder sb = new StringBuilder();
        while (parseContext.hasNext()) {
            String r = parseContext.read(1024);
            if (r != null) {
                sb.append(r);
            }
        }
        List<NTxTextToken> tokens = new ArrayList<>();
        String raw = sb.toString();
        String masked = maskFlavorRegions(raw);
        String normalized = normalizeAliases(masked);
        NText nt = mtf.stringToText(normalized);
        collect(nt, new NTxTextOptions(), tokens);
        return tokens;
    }

    /**
     * Normalizes the markdown-like aliases supported by ntexup into MTF markup.
     *
     * <p>MTF only knows {@code *italic*}, {@code **bold**} and {@code ##:pN:colour##}.
     * ntexup documents the friendlier {@code __italic__} and {@code #Title#} /
     * {@code ##Title##} / {@code ###Title###} forms, so they are rewritten here:
     * {@code __x__} becomes {@code *x*}, and a hash-wrapped span becomes a primary
     * style carrying its level ({@code #x#} -> {@code ##:p1:x##}, ...). The ntexup
     * text collector then maps that level to the matching palette colour.
     *
     * <p>Code spans and escaped characters are intentionally left untouched.
     */
    private String normalizeAliases(String text) {
        StringBuilder out = new StringBuilder(text.length());
        int i = 0;
        int n = text.length();
        while (i < n) {
            int codeEnd = codeSpanEnd(text, i);
            if (codeEnd >= 0) {
                out.append(text, i, codeEnd);
                i = codeEnd;
                continue;
            }
            char c = text.charAt(i);
            if (c == '\\' && i + 1 < n) {
                out.append(c).append(text.charAt(i + 1));
                i += 2;
                continue;
            }
            if (c == '_' && text.startsWith("__", i) && isAliasBoundary(text, i)) {
                int end = closingDelimiter(text, i + 2, "__");
                if (end > i + 2) {
                    out.append('*').append(normalizeAliases(text.substring(i + 2, end))).append('*');
                    i = end + 2;
                    continue;
                }
            }
            if (c == '#' && isAliasBoundary(text, i)) {
                int run = 1;
                while (i + run < n && text.charAt(i + run) == '#') {
                    run++;
                }
                int level = Math.min(run, 15);
                if (run == level) {
                    char next = i + run < n ? text.charAt(i + run) : 0;
                    if (next != 0 && next != '#' && next != ':' && next != '{' && next != ')') {
                        int end = closingDelimiter(text, i + run, NStringUtils.repeat('#', run));
                        if (end > i + run) {
                            out.append("##:p").append(level).append(':')
                                    .append(normalizeAliases(text.substring(i + run, end)))
                                    .append("##");
                            i = end + run;
                            continue;
                        }
                    }
                }
            }
            out.append(c);
            i++;
        }
        return out.toString();
    }

    /**
     * Returns the start of the closing delimiter on the same line, or {@code -1}.
     */
    private static int closingDelimiter(String text, int from, String delimiter) {
        for (int i = from; i < text.length(); i++) {
            char c = text.charAt(i);
            if (c == '\n' || c == '\r') {
                return -1;
            }
            if (text.startsWith(delimiter, i)) {
                return i;
            }
        }
        return -1;
    }

    /**
     * True when the marker starts a word/span (start of line, whitespace or punctuation),
     * so that identifiers such as {@code C#} or {@code foo__bar__} are not rewritten.
     */
    private static boolean isAliasBoundary(String text, int offset) {
        if (offset == 0) {
            return true;
        }
        char prev = text.charAt(offset - 1);
        return !Character.isLetterOrDigit(prev) && prev != '_';
    }

    /**
     * Replaces every flavor region (such as {@code [[eq: ...]]} or {@code \(...\)}) by an inert
     * private use placeholder before the remaining text is handed over to nuts. This lets markup
     * span a language region (as in {@code *italic [[eq: x]] italic*}), because nuts never sees the
     * brackets. The extracted tokens are restored (with the inherited markup applied) by
     * {@link #appendPlain(String, NTxTextOptions, List)} while collecting the nuts text tree.
     * A region escaped with a backslash and a region inside a verbatim code span are kept literal.
     */
    private String maskFlavorRegions(String raw) {
        placeholders.clear();
        StringBuilder out = new StringBuilder(raw.length());
        int n = raw.length();
        int i = 0;
        while (i < n) {
            int codeEnd = codeSpanEnd(raw, i);
            if (codeEnd >= 0) {
                out.append(raw, i, codeEnd);
                i = codeEnd;
                continue;
            }
            Placeholder ph = null;
            if (!isEscaped(raw, i) && (PLACEHOLDER_BASE + placeholders.size()) <= PLACEHOLDER_MAX) {
                for (NTxTextRendererFlavor flavor : flavors) {
                    if (Objects.equals(flavor.type(), builderContext == null ? null : builderContext.id())) {
                        continue;
                    }
                    if (matchingPrefix(raw, i, flavor) == null) {
                        continue;
                    }
                    NTxTextRendererFlavorParseContext sub = parseContext.withText(raw.substring(i));
                    int before = sub.length();
                    List<NTxTextToken> parsed = flavor.parseTokens(sub);
                    int used = before - sub.length();
                    if (parsed != null && !parsed.isEmpty() && used > 0) {
                        ph = new Placeholder(raw.substring(i, i + used), parsed);
                        break;
                    }
                }
            }
            if (ph != null) {
                placeholders.add(ph);
                out.append((char) (PLACEHOLDER_BASE + placeholders.size() - 1));
                i += ph.source.length();
            } else {
                out.append(raw.charAt(i));
                i++;
            }
        }
        return out.toString();
    }

    private String matchingPrefix(String text, int offset, NTxTextRendererFlavor flavor) {
        for (String p : flavor.parsePrefixes()) {
            if (!p.isEmpty() && text.startsWith(p, offset)) {
                return p;
            }
        }
        return null;
    }

    /**
     * The end (exclusive) of a backtick delimited code span starting at {@code start}, or
     * {@code -1} when there is no code span there. Flavor regions inside code spans are literal.
     */
    private int codeSpanEnd(String raw, int start) {
        if (raw.charAt(start) != '`') {
            return -1;
        }
        int run = 1;
        while (start + run < raw.length() && raw.charAt(start + run) == '`') {
            run++;
        }
        int close = raw.indexOf(NStringUtils.repeat('`', run), start + run);
        return close < 0 ? raw.length() : close + run;
    }

    private boolean isEscaped(String raw, int at) {
        int backslashes = 0;
        for (int i = at - 1; i >= 0 && raw.charAt(i) == '\\'; i--) {
            backslashes++;
        }
        return (backslashes % 2) == 1;
    }

    private int placeholderIndex(char c) {
        int i = c - PLACEHOLDER_BASE;
        return (i >= 0 && i < placeholders.size()) ? i : -1;
    }

    /**
     * Emits the tokens of {@code value}, restoring any flavor placeholder with the inherited
     * markup options (emphasis, color, ...) applied on top of the flavor's own options.
     */
    private void appendPlain(String value, NTxTextOptions options, List<NTxTextToken> tokens) {
        if (value == null || value.isEmpty()) {
            return;
        }
        int start = 0;
        for (int i = 0; i < value.length(); i++) {
            int index = placeholderIndex(value.charAt(i));
            if (index < 0) {
                continue;
            }
            if (i > start) {
                addText(value.substring(start, i), options, tokens);
            }
            for (NTxTextToken t : placeholders.get(index).tokens) {
                t.options().copyNonNullFrom(options);
                tokens.add(t);
            }
            start = i + 1;
        }
        if (start < value.length()) {
            addText(value.substring(start), options, tokens);
        }
    }

    private void addText(String value, NTxTextOptions options, List<NTxTextToken> tokens) {
        if (value == null || value.isEmpty()) {
            return;
        }
        NTxTextTokenText e = new NTxTextTokenText(value);
        e.options().copyNonNullFrom(options);
        tokens.add(e);
    }

    private static final class Placeholder {
        final String source;
        final List<NTxTextToken> tokens;

        Placeholder(String source, List<NTxTextToken> tokens) {
            this.source = source;
            this.tokens = tokens;
        }
    }

    /**
     * The nuts {@code mtf} highlighter, or {@code null} if nuts-runtime is unavailable.
     */
    private NCodeHighlighter mtfHighlighter() {
        try {
            return NCodeHighlighter.of(MTF_FORMAT);
        } catch (Throwable e) {
            if (!warnedMissingMtf) {
                warnedMissingMtf = true;
                if (rendererContext != null) {
                    rendererContext.log(NMsg.ofC("mtf code highlighter is not available, using the legacy ntexup text parser"), rendererContext.source());
                }
            }
            return null;
        }
    }


    /**
     * Converts the nuts {@link NText} tree into tokens, restoring language placeholders.
     */
    private void collect(NText node, NTxTextOptions options, List<NTxTextToken> tokens) {
        if (node == null) {
            return;
        }
        if (node instanceof NTextList) {
            for (NText child : ((NTextList) node).children()) {
                collect(child, options, tokens);
            }
            return;
        }
        if (node instanceof NTextStyled) {
            NNormalizedText normalized = node.normalize(nconfig);
            if(normalized instanceof NTextStyled) {
                NTextStyled styled = (NTextStyled) normalized;
                NTxTextOptions o = options.copy();
                applyStyles(styled.styles(), o);
                collect(styled.child(), o, tokens);
            }else{
                collect(normalized, options, tokens);
            }
            return;
        }
        if (node instanceof NTextTitle) {
            options=options.copy();
            options.foregroundColor = NTxColors.resolveDefaultColorByIndex(((NTextTitle) node).level(), null, rendererContext);
            options.fontSizeMultiplier = new NTxPoint(1.2,1.2,true);
            collect(((NTextTitle) node).child(), options, tokens);
            return;
        }
        if (node instanceof NTextAnchor) {
            collect(node.normalize(nconfig), options, tokens);
            return;
        }
        if (node instanceof NTextBuilder) {
            collect(((NTextBuilder) node).build(), options, tokens);
            return;
        }
        if (node instanceof NTextCmd) {
            collect(node.normalize(nconfig), options, tokens);
            return;
        }
        if (node instanceof NTextCode) {
            // keep the fenced form so that no content is lost
            NTextCode nt = (NTextCode) node;
            String value = nt.value();
            if (nt.start().equals("`")) {
                NTxTextTokenText t = new NTxTextTokenText(value);
                t.options().foregroundColor = NTxColors.resolveDefaultColorByIndex(3, null, rendererContext);
                String codeFont = codeFontFamily();
                if (codeFont != null) {
                    t.options().setFontFamily(codeFont);
                }
                tokens.add(t);
                return;
            }
            if (nt.start().length() >= 3 && isRepeated(nt.start())) {
                String q = nt.qualifier();
                NTxTextRendererFlavor f = resolveFlavor(q);
                if (f != null) {
                    List<NTxTextToken> flavored = f.parseTokens(parseContext.withText(
                            f.parsePrefixes().get(0)
                            +value
                            +f.parseSuffix(f.parsePrefixes().get(0))

                    ));
                    if (flavored != null) {
                        for (NTxTextToken t : flavored) {
                            t.options().copyNonNullFrom(options);
                            tokens.add(t);
                        }
                    }
                    return;
                }
                // a fenced block is code: give it the code font and syntax colours,
                // even when the fence has no explicit language
                String lang = NStringUtils.stripToNull(q);
                if (lang == null) {
                    lang = defaultCodeLanguage();
                }
                NText highlighted = lang == null ? nt.highlight() : NText.ofCode(lang, value).highlight();
                NTxTextOptions codeOptions = options.copy();
                String codeFont = codeFontFamily();
                if (codeFont != null) {
                    codeOptions.setFontFamily(codeFont);
                }
                if (containsCodeNode(highlighted)) {
                    // an unknown/plain language falls back to the very same NTextCode:
                    // re-entering the fenced branch would recurse forever
                    appendPlain(value, codeOptions, tokens);
                } else {
                    collect(highlighted, codeOptions, tokens);
                }
                return;
            }
        }
        if (node instanceof NTextPlain) {
            appendPlain(((NTextPlain) node).value(), options, tokens);
            return;
        }
        appendPlain(node.filteredText(), options, tokens);
    }

    private boolean isRepeated(String s) {
        if (s.isEmpty()) {
            return false;
        }
        for (int i = 1; i < s.length(); i++) {
            if (s.charAt(i) != s.charAt(0)) {
                return false;
            }
        }
        return true;
    }

    /**
     * True when the tree still contains a code node (typically because the
     * requested language has no highlighter and nuts returned the original
     * {@link NTextCode} unchanged).
     */
    private static boolean containsCodeNode(NText n) {
        if (n == null) {
            return false;
        }
        if (n instanceof NTextCode) {
            return true;
        }
        if (n instanceof NTextList) {
            for (NText c : ((NTextList) n).children()) {
                if (containsCodeNode(c)) {
                    return true;
                }
            }
            return false;
        }
        if (n instanceof NTextStyled) {
            return containsCodeNode(((NTextStyled) n).child());
        }
        return false;
    }

    /**
     * Language used for fenced code blocks that do not declare one
     * ({@code ```} instead of {@code ```scala}). Themes/decks may set the
     * {@code defaultCodeLanguage} variable; when absent, nuts keeps the block plain.
     */
    private String defaultCodeLanguage() {
        if (rendererContext == null) {
            return null;
        }
        return NStringUtils.stripToNull(
                NTxValue.of(rendererContext.getVarValue("defaultCodeLanguage").orNull())
                        .asString().orNull());
    }

    /**
     * Font family used for code, taken from {@code source-code-font-family}
     * (theme) and defaulting to a monospaced family.
     */
    private String codeFontFamily() {
        if (rendererContext != null) {
            String v = NStringUtils.stripToNull(
                    NTxValue.of(rendererContext.computePropertyValue("source-code-font-family").orNull())
                            .asString().orNull());
            if (v != null) {
                return v;
            }
        }
        return "monospaced";
    }

    /**
     * Resolves a {@code source-<token>-color} theme property for a code token type.
     * Returns {@code null} when the theme does not define one, so that the token
     * keeps the inherited code colour instead of falling back to the document palette.
     */
    private Color resolveCodeColor(NTextStyle style) {
        if (rendererContext == null) {
            return null;
        }
        String name = "source-" + style.type().id() + "-color";
        NElement v = rendererContext.computePropertyValue(name).orNull();
        Color[] colors = NTxValue.of(v).asColorArrayOrColor().orNull();
        if (colors == null || colors.length == 0) {
            return null;
        }
        return NTxColors.resolveDefaultColorByIndex(style.variant(), colors, rendererContext);
    }

    /**
     * Maps the nuts text styles ntexup can render. Styles that have no ntexup counterpart
     * are ignored, their text is still kept.
     */
    private void applyStyles(NTextStyles styles, NTxTextOptions options) {
        for (NTextStyle style : styles) {
            switch (style.type()) {
                case BOLD:
                    options.bold = true;
                    break;
                case ITALIC:
                    options.italic = true;
                    break;
                case UNDERLINED:
                    options.underlined = true;
                    break;
                case STRIKED:
                    options.strikeThrough = true;
                    break;
                case FORE_COLOR:
                    options.foregroundColor = NTxColors.resolveDefaultColorByIndex(style.variant(), null, rendererContext);
                    break;
                case FORE_TRUE_COLOR:
                    options.foregroundColor = new Color(style.variant());
                    break;
                case PRIMARY:
                    // palette level: p1 -> documentColors[0], p2 -> documentColors[1], ...
                    // (levels beyond the palette size wrap around)
                    options.foregroundColor = NTxColors.resolveDefaultColorByIndex(
                            Math.max(1, style.variant()), null, rendererContext);
                    break;
                case KEYWORD:
                case ENTITY:
                case ACTION:
                case ANNOTATION:
                case VAR:
                case OPERATOR:
                case SEPARATOR:
                case COMMENTS:
                case STRING:
                case INPUT:
                case PATH:
                case VERSION:
                case NUMBER:
                case DATE:
                case BOOLEAN:
                case OPTION:
                case TITLE:
                case PLACEHOLDER:
                case INFO:
                case CONFIG:
                case SUCCESS:
                case WARN:
                case ERROR:
                case DANGER:
                case FAIL: {
                    Color codeColor = resolveCodeColor(style);
                    if (codeColor != null) {
                        options.foregroundColor = codeColor;
                    }
                    break;
                }
                case BACK_COLOR:
                    options.backgroundColor = NTxColors.resolveDefaultColorByIndex(style.variant(), null, rendererContext);
                    break;
                case BACK_TRUE_COLOR:
                    options.backgroundColor = new Color(style.variant());
                    break;
                default:
                    break;
            }
        }
    }

    List<NTxTextToken> readSpecial() {
        String bcId = builderContext == null ? null : builderContext.id();
        for (NTxTextRendererFlavor flavor : flavors) {
            if (!Objects.equals(flavor.type(), bcId)) {
                List<NTxTextToken> image = flavor.parseTokens(parseContext);
                if (image != null) {
                    return image;
                }
            }
        }
        return null;
    }

    // ------------------------------------------------------------------
    // legacy tokenizer, used when the mtf code highlighter is not available
    // ------------------------------------------------------------------

    private List<NTxTextToken> parseLegacy() {
        List<NTxTextToken> all = new ArrayList<>();
        while (parseContext.hasNext()) {
            List<NTxTextToken> a = readAny();
            all.addAll(a);
        }
        return all;
    }

    private List<NTxTextToken> readAny() {
        if (parseContext.hasNext()) {
            List<NTxTextToken> s = readSpecial();
            if (s != null) {
                return s;
            }

            //this is not special now
            // so skip flavor prefixes
            if (parsePrefixesMaxLength > 0) {
                String p2 = parseContext.peek(parsePrefixesMaxLength);
                if (p2 != null) {
                    for (String p : parsePrefixes) {
                        if (p2.startsWith(p)) {
                            parseContext.read(p.length());
                            return readPlain(p);
                        }
                    }
                }
            }
            if (parseContext.peek(2).equals("[[")) {
                return readPlain(parseContext.read(2));
            }
            switch (parseContext.peek()) {
                case '*': {
                    if (parseContext.peek(3).equals("***")) {
                        return readBoldItalic();
                    } else if (parseContext.peek(2).equals("**")) {
                        return readBold();
                    } else {
                        return readPlain("");
                    }
                }
                case '#': {
                    for (int i = 10; i >= 2; i--) {
                        String r = NStringUtils.repeat('#', i);
                        if (parseContext.peek(i).equals(r)) {
                            return readColor(i);
                        }
                    }
                    if (parseContext.peek(1).equals("#")) {
                        return readPlain(parseContext.read(1));
                    }
                    break;
                }
                case '`': {
                    return readBackTick();
                }
                case '_': {
                    if (parseContext.peek(2).equals("__")) {
                        return readItalic();
                    } else {
                        return readPlain("");
                    }
                }
                default: {
                    return readPlain("");
                }
            }
        }
        return Collections.emptyList();
    }

    private List<NTxTextToken> readBold() {
        return readBounded("**", new String[]{"***"}, tt -> {
            NTxTextOptions o = tt.options();
            if (o.bold == null) {
                o.bold = true;
            }
        });
    }

    private List<NTxTextToken> readItalic() {
        return readBounded("__", tt -> {
            NTxTextOptions o = tt.options();
            if (o.italic == null) {
                o.italic = true;
            }
        });
    }


    private List<NTxTextToken> readBoldItalic() {
        return readBounded("***", tt -> {
            NTxTextOptions o = tt.options();
            if (o.bold == null) {
                o.bold = true;
            }
            if (o.italic == null) {
                o.italic = true;
            }
        });
    }

    private List<NTxTextToken> readColor(int col) {
        String bounds = NStringUtils.repeat('#', col);
        return readBounded(bounds, new String[]{bounds + "#"}, tt -> {
            NTxTextOptions o = tt.options();
            if (o.foregroundColor == null) {
                o.foregroundColor = NTxColors.resolveDefaultColorByIndex(col, null, rendererContext);
            }
        });
    }

    private List<NTxTextToken> readBackTick() {
        return readBounded("`", tt -> {
            NTxTextOptions o = tt.options();
            if (o.foregroundColor == null) {
                o.foregroundColor = NTxColors.resolveDefaultColorByIndex(3, null, rendererContext);
            }
        });
    }

    private List<NTxTextToken> readBounded(String bounds, Consumer<NTxTextToken> a) {
        return readBounded(bounds, new String[0], a);
    }

    private List<NTxTextToken> readBounded(String bounds, String[] subs, Consumer<NTxTextToken> a) {
        if (!parseContext.read(bounds.length()).equals(bounds)) {
            throw new IllegalArgumentException("expected " + bounds.length());
        }
        List<NTxTextToken> sbs = new ArrayList<>();
        while (parseContext.hasNext()) {
            boolean subbed = false;
            for (String sb : subs) {
                if (parseContext.peek(sb.length()).equals(sb)) {
                    List<NTxTextToken> u = readAny();
                    for (NTxTextToken tt : u) {
                        a.accept(tt);
                        sbs.add(tt);
                    }
                    subbed = true;
                    break;
                }
            }
            if (!subbed) {
                if (parseContext.peek(bounds.length()).equals(bounds)) {
                    parseContext.skip(bounds.length());
                    break;
                } else {
                    List<NTxTextToken> u = readAny();
                    for (NTxTextToken tt : u) {
                        a.accept(tt);
                        sbs.add(tt);
                    }
                }
            }
        }
        return sbs;
    }


    private List<NTxTextToken> readPlain(String prefix) {
        StringBuilder sb = new StringBuilder(prefix);
        boolean stop = false;
        while (!stop && parseContext.hasNext()) {
            String p3 = parseContext.peek(2);
            if (p3.equals("\\[[") || p3.equals("\\\\(") || p3.equals("\\##") || p3.equals("\\**") || p3.equals("\\__")) {
                sb.append(p3.substring(1));
                parseContext.read(3);
            } else {
                String p2 = parseContext.peek(2);
                if (p2.equals("[[") || p2.equals("\\(") || p2.equals("##") || p2.equals("**") || p2.equals("__")) {
                    stop = true;
                } else if (p2.startsWith("`")) {
                    stop = true;
                } else {
                    sb.append(parseContext.read());
                }
            }
        }
        if (sb.length() > 0) {
            return Arrays.asList(new NTxTextTokenText(sb.toString()));
        }
        return Collections.emptyList();
    }

}
