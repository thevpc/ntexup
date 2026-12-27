package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.log.NTxLogger;
import net.thevpc.ntexup.api.log.NTxMsg;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.text.NMsg;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * THEME-02: reusable theme values. A theme value is a variable of the declaring scope and
 * {@code token("name", fallback)} reads it from style rules and from node properties.
 */
class TestThemeValues {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    /** The shared lesson: its authored content never changes, only the theme values in front of it do. */
    private static final String LESSON_STYLES = "styles {"
            + " @question { color: token(\"ink\"), font-size: token(\"body-size\"), padding: token(\"gap\") }"
            + " @answer { color: token(\"accent\"), font-size: token(\"body-size\"), reveal-after: token(\"reveal\") }"
            + " }";
    private static final String LESSON = "grid(class: quiz) { text(\"Which port does HTTPS use?\", class: question) text(\"443\", class: answer) }";

    private static final String HANDOUT = "ink = \"#334155\"\naccent = \"#075985\"\nbody-size = 2.5%P\ngap = 2%P\nreveal = 0\n";
    private static final String PROJECTION = "ink = white\naccent = \"#77e4c3\"\nbody-size = 5%P\ngap = 4%P\nreveal = 1\n";

    private static class Logs implements NTxLogger {
        final List<String> messages = new ArrayList<>();

        @Override
        public void log(NTxMsg msg) {
            messages.add(String.valueOf(msg.message()));
        }

        @Override
        public void log(NMsg message) {
            messages.add(String.valueOf(message));
        }

        @Override
        public void log(NMsg message, NTxSource source) {
            messages.add(String.valueOf(message));
        }

        boolean mentions(String text) {
            return messages.stream().anyMatch(m -> m.contains(text));
        }
    }

    /** Computed values per text (keyed by its authored value) for the given properties. */
    private Map<String, String> compute(Logs logs, String source, String... props) {
        NTxEngine engine = new DefaultNTxEngine();
        engine.addLog(logs);
        String full = source.contains("page(") ? source : source + "\npage(background-color: white, size: (320px, 240px)) { " + LESSON + " }";
        var doc = engine.loadDocument(new ByteArrayInputStream(full.getBytes(StandardCharsets.UTF_8)));
        var page = doc.page(0).get();
        engine.renderImage(page, new NTxNodeRendererConfig(320, 240).withPrint(true));
        Map<String, String> out = new LinkedHashMap<>();
        List<NTxNode> stack = new ArrayList<>(List.of(doc.pages().get(0).compiledPage()));
        while (!stack.isEmpty()) {
            NTxNode n = stack.remove(stack.size() - 1);
            stack.addAll(n.children());
            if ("text".equals(n.type())) {
                String key = n.getPropertyValue("value").map(v -> v.asStringValue().orElse("")).orElse("?");
                for (String p : props) {
                    out.put(key + " " + p, engine.computeProperty(n, p).map(x -> x.getValue().isString() ? x.getValue().asStringValue().get() : String.valueOf(x.getValue())).orElse("<none>"));
                }
            }
        }
        return out;
    }

    private Map<String, String> compute(String source, String... props) {
        return compute(new Logs(), source, props);
    }

    @Test
    void oneLessonTakesColorTypographySpacingAndMotionFromTheTheme() {
        String[] props = {"color", "font-size", "padding", "reveal-after"};
        Map<String, String> handout = compute(HANDOUT + LESSON_STYLES, props);
        Map<String, String> projection = compute(PROJECTION + LESSON_STYLES, props);

        assertEquals("#334155", handout.get("Which port does HTTPS use? color"));
        assertEquals("white", projection.get("Which port does HTTPS use? color"));
        assertEquals("#075985", handout.get("443 color"));
        assertEquals("#77e4c3", projection.get("443 color"));
        assertEquals("2.5%P", handout.get("443 font-size"));
        assertEquals("5%P", projection.get("443 font-size"));
        assertEquals("2%P", handout.get("Which port does HTTPS use? padding"));
        assertEquals("4%P", projection.get("Which port does HTTPS use? padding"));
        assertEquals("0", handout.get("443 reveal-after"));
        assertEquals("1", projection.get("443 reveal-after"));
    }

    @Test
    void authoredContentIsIdenticalWhateverTheTheme() {
        Map<String, String> a = compute(HANDOUT + LESSON_STYLES, "value");
        Map<String, String> b = compute(PROJECTION + LESSON_STYLES, "value");
        assertEquals(a, b);
        assertEquals(2, a.size());
    }

    @Test
    void defaultsDeclaredWithColonEqualYieldToAnEarlierValue() {
        String theme = "accent := \"#111111\"\nink := black\nbody-size := 3%P\ngap := 1%P\nreveal := 0\n";
        assertEquals("#111111", compute(theme + LESSON_STYLES, "color").get("443 color"));
        assertEquals("#222222", compute("accent = \"#222222\"\n" + theme + LESSON_STYLES, "color").get("443 color"));
    }

    @Test
    void localOverrideAffectsOnlyTheScopeThatDeclaresIt() {
        String source = HANDOUT
                + "page(background-color: white, size: (320px, 240px)) {\n"
                + "  styles { @answer { color: token(\"accent\") } }\n"
                + "  text(\"outer\", class: answer)\n"
                + "  group {\n"
                + "    accent = \"#aa0000\"\n"
                + "    styles { @answer { color: token(\"accent\") } }\n"
                + "    text(\"inner\", class: answer)\n"
                + "  }\n"
                + "  text(\"after\", class: answer)\n"
                + "}";
        Map<String, String> r = compute(source, "color");
        assertEquals("#075985", r.get("outer color"));
        assertEquals("#aa0000", r.get("inner color"));
        assertEquals("#075985", r.get("after color"));
    }

    @Test
    void nodePropertiesReadTheSameValuesAsStyles() {
        String source = HANDOUT
                + "page(background-color: white, size: (320px, 240px)) {\n"
                + "  text(\"direct\", color: token(\"accent\"), font-size: token(\"body-size\"))\n"
                + "  group { accent = \"#aa0000\"\n    text(\"local\", color: token(\"accent\")) }\n"
                + "}";
        Map<String, String> r = compute(source, "color", "font-size");
        assertEquals("#075985", r.get("direct color"));
        assertEquals("2.5%P", r.get("direct font-size"));
        assertEquals("#aa0000", r.get("local color"));
    }

    @Test
    void missingValueWithFallbackUsesTheFallbackQuietly() {
        Logs logs = new Logs();
        String source = "styles { @answer { color: token(\"nope\", \"#123456\") } }";
        assertEquals("#123456", compute(logs, source, "color").get("443 color"));
        assertTrue(!logs.mentions("not defined"), logs.messages.toString());
    }

    @Test
    void missingValueWithoutFallbackWarnsAndTheDeclarationFallsBackToTheDefault() {
        Logs logs = new Logs();
        Map<String, String> plain = compute("styles { @answer { font-size: 7%P } }", "color");
        Map<String, String> r = compute(logs, "styles { @answer { color: token(\"nope\"), font-size: 7%P } }", "color", "font-size");
        assertTrue(logs.mentions("theme value 'nope' is not defined"), logs.messages.toString());
        // the other declaration of the same rule still applies and the color is the unstyled one
        assertEquals("7%P", r.get("443 font-size"));
        assertEquals(plain.get("443 color"), r.get("443 color"));
    }

    @Test
    void selfAndMutualReferencesTerminateAsMissingValues() {
        Logs logs = new Logs();
        String source = "accent = token(\"accent\")\n"
                + "a = token(\"b\")\nb = token(\"a\")\n"
                + "styles { @answer { color: token(\"accent\", \"#abcdef\"), background-color: token(\"a\", \"#fedcba\") } }";
        Map<String, String> r = compute(logs, source, "color", "background-color");
        assertEquals("#abcdef", r.get("443 color"));
        assertEquals("#fedcba", r.get("443 background-color"));
        assertTrue(logs.mentions("theme value 'accent' is not defined") || logs.mentions("theme value 'b' is not defined"),
                logs.messages.toString());
    }

    @Test
    void valuesDerivedFromOtherValuesFollowTheOverrideMadeBeforeTheDerivation() {
        String source = "brand := \"#0a0a0a\"\nlink = token(\"brand\")\n"
                + "styles { @answer { color: token(\"link\") } }";
        assertEquals("#0a0a0a", compute(source, "color").get("443 color"));
        assertEquals("#00ff00", compute("brand = \"#00ff00\"\n" + source, "color").get("443 color"));
    }

    @Test
    void decksWithoutTokensAreNotTouched() {
        Logs logs = new Logs();
        Map<String, String> r = compute(logs, "styles { @answer { color: red, font-size: 3%P } }", "color", "font-size");
        assertEquals("red", r.get("443 color"));
        assertEquals("3%P", r.get("443 font-size"));
        assertTrue(!logs.mentions("theme value"), logs.messages.toString());
    }
}
