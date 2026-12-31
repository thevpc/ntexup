package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.i18n.NTxMessages;
import net.thevpc.ntexup.api.log.NTxLogger;
import net.thevpc.ntexup.api.log.NTxMsg;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.text.NMsg;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.GraphicsEnvironment;
import java.awt.Font;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Message bundles: the locale chain, placeholders, deck bundles next to the main file, extension bundles on the
 * classpath, the {@code --locale} option beating the deck's locale, and the report of a missing key.
 */
class TestMessages {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    @AfterEach
    void clearLocale() {
        System.clearProperty(NTxMessages.SYSTEM_PROPERTY);
    }

    @Test
    void theLocaleChainFallsBackToTheLanguageThenEnglish() {
        assertEquals(List.of("ar-MA", "ar", "en"), NTxMessages.chain("ar-MA"));
        assertEquals(List.of("fr", "en"), NTxMessages.chain("fr"));
        assertEquals(List.of("en"), NTxMessages.chain("en"));
        assertEquals(List.of("en"), NTxMessages.chain(null));
        assertEquals(List.of("pt-BR", "pt", "en"), NTxMessages.chain("pt_BR"));
    }

    @Test
    void placeholdersAreFilledWithLocaleSeparatorsAndLatinDigits() throws Exception {
        Path dir = Files.createTempDirectory("msg-");
        try {
            write(dir, "messages.en.tson", "{\"k.n\": \"{0} items, gain {1}, {2}, {3}\"}");
            assertEquals("4 items, gain 2.15, x, {3}", render(dir, "k.n", "en", 4, 2.15, "x"));
            // a French decimal comma, still Latin digits (digit shapes belong to the digits property)
            assertEquals("4 items, gain 2,15, x, {3}", render(dir, "k.n", "fr", 4, 2.15, "x"));
        } finally {
            deleteAll(dir);
        }
    }

    @Test
    void aDeckBundleWinsAndEnglishIsTheLastResort() throws Exception {
        Path dir = Files.createTempDirectory("msg-");
        try {
            write(dir, "messages.en.tson", "{\"a\": \"english a\", \"b\": \"english b\"}");
            write(dir, "messages.ar.tson", "{\"a\": \"عربي أ\"}");
            assertEquals("عربي أ", render(dir, "a", "ar-MA"));
            assertEquals("english b", render(dir, "b", "ar-MA"));
            assertEquals("english a", render(dir, "a", "de"));
        } finally {
            deleteAll(dir);
        }
    }

    @Test
    void aMissingKeyIsReportedOnceAndShownAsItself() throws Exception {
        Path dir = Files.createTempDirectory("msg-");
        try {
            write(dir, "messages.en.tson", "{\"a\": \"x\"}");
            List<String> warnings = new ArrayList<>();
            assertEquals("no.such.key", render(dir, "no.such.key", "fr", warnings));
            assertTrue(warnings.stream().anyMatch(w -> w.contains("no.such.key") && w.contains("fr")), warnings.toString());
        } finally {
            deleteAll(dir);
        }
    }

    @Test
    void theLocaleOptionBeatsTheDeckVariable() throws Exception {
        assumeTrue(new Font("SansSerif", Font.PLAIN, 16).canDisplayUpTo("français deutsch") < 0);
        Path dir = Files.createTempDirectory("msg-");
        try {
            write(dir, "messages.en.tson", "{\"a\": \"english\"}");
            write(dir, "messages.fr.tson", "{\"a\": \"français\"}");
            write(dir, "messages.de.tson", "{\"a\": \"deutsch\"}");
            String t = "text(t(\"a\"), font-size:12%P)";
            BufferedImage literalFr = drawDeck(dir, "page { text(\"français\", font-size:12%P) }", new ArrayList<>());
            BufferedImage literalDe = drawDeck(dir, "page { text(\"deutsch\", font-size:12%P) }", new ArrayList<>());
            // the deck says fr
            assertTrue(same(literalFr, drawDeck(dir, "locale = \"fr\"\npage { " + t + " }", new ArrayList<>())));
            // --locale=de is stronger than the deck's variable
            System.setProperty(NTxMessages.SYSTEM_PROPERTY, "de");
            assertTrue(same(literalDe, drawDeck(dir, "locale = \"fr\"\npage { " + t + " }", new ArrayList<>())));
        } finally {
            deleteAll(dir);
        }
    }

    @Test
    void antennaTextFollowsTheLocale() throws Exception {
        assumeTrue(new Font("SansSerif", Font.PLAIN, 16).canDisplayUpTo("مصفوفة") < 0, "no Arabic-capable font");
        String node = "antenna-array(n:4, theme:light, show-title)";
        List<String> warnings = new ArrayList<>();
        BufferedImage en = drawAntenna(node, "en", warnings);
        BufferedImage fr = drawAntenna(node, "fr", warnings);
        BufferedImage ar = drawAntenna(node, "ar", warnings);
        assertFalse(same(en, fr), "French title differs from English");
        assertFalse(same(en, ar), "Arabic title differs from English");
        assertFalse(same(fr, ar));
        // the older lang property is an alias of the locale
        assertTrue(same(fr, drawAntenna("antenna-array(n:4, theme:light, show-title, lang:\"fr\")", "en", warnings)));
        // a node's own locale wins over the run's
        assertTrue(same(ar, drawAntenna("antenna-array(n:4, theme:light, show-title, locale:\"ar\")", "en", warnings)));
        assertEquals(List.of(), warnings);
    }

    @Test
    void wireAntennaLabelsFollowTheLocale() throws Exception {
        assumeTrue(new Font("SansSerif", Font.PLAIN, 16).canDisplayUpTo("مصفوفة") < 0, "no Arabic-capable font");
        List<String> warnings = new ArrayList<>();
        for (String node : new String[]{
                "folded-dipole(wires:3, show:\"labels,modes\")",
                "yagi-uda(directors:3, show:\"labels\")",
                "yagi-uda(directors:1, show:\"labels\")",
                "loop-antenna(show:\"labels\")",
                "loop-antenna(circumference:1.0, view:\"top\", show:\"labels\")"}) {
            BufferedImage en = drawAntenna(node, "en", warnings);
            assertFalse(same(en, drawAntenna(node, "fr", warnings)), node + ": French differs");
            assertFalse(same(en, drawAntenna(node, "ar", warnings)), node + ": Arabic differs");
        }
        assertEquals(List.of(), warnings);
    }

    @Test
    void rfComponentTextFollowsTheLocale() throws Exception {
        assumeTrue(new Font("SansSerif", Font.PLAIN, 16).canDisplayUpTo("ميزانية") < 0, "no Arabic-capable font");
        List<String> warnings = new ArrayList<>();
        for (String node : new String[]{
                "link-budget(ptx:20, gtx:6, grx:2, freq:2.4e9, distance:1000, margin-required:10, theme:\"light\")",
                "directional-coupler(coupling:10, directivity:20, isolation:30, theme:\"light\")",
                "standing-wave(z-l:\"100+j50\", z0:50, d:0.5, mode:\"both\")",
                "smith-single-stub(zL:\"25+j25\")",
                "smith-l-match(zL:\"100+j30\", freq:2.4e9)"}) {
            BufferedImage en = drawRf(node, "en", warnings);
            assertFalse(same(en, drawRf(node, "fr", warnings)), node + ": French differs");
            assertFalse(same(en, drawRf(node, "ar", warnings)), node + ": Arabic differs");
            // a node's own locale wins over the run's
            assertTrue(same(drawRf(node, "ar", warnings), drawRf(node.replaceFirst("\\)$", ", locale:\"ar\")"), "en", warnings)), node + ": locale property");
        }
        assertEquals(List.of(), warnings);
    }

    private static BufferedImage drawRf(String node, String locale, List<String> warnings) throws Exception {
        Path f = Files.createTempFile("rf-", ".ntx");
        try {
            Files.writeString(f, "import(\"stdlib\" \"layout\" \"text\")\nimport(\"rf\")\nlocale = \"" + locale + "\"\npage { " + node + " }\n");
            var engine = new DefaultNTxEngine();
            engine.addLog(logger(warnings));
            var doc = engine.loadDocument(NPath.of(f.toString()));
            return engine.renderImage(doc.pages().get(0), new NTxNodeRendererConfig(640, 360).withAnimate(false).withPrint(true));
        } finally {
            Files.deleteIfExists(f);
        }
    }

    @Test
    void everyLanguageDefinesTheSameAntennaKeys() throws Exception {
        java.util.Set<String> en = keysOf("en");
        assertTrue(en.size() >= 29, "english bundle: " + en.size());
        for (String lang : new String[]{"fr", "ar"}) {
            java.util.Set<String> k = keysOf(lang);
            java.util.Set<String> missing = new java.util.TreeSet<>(en);
            missing.removeAll(k);
            java.util.Set<String> extra = new java.util.TreeSet<>(k);
            extra.removeAll(en);
            assertEquals(java.util.Set.of(), missing, lang + " lacks keys");
            assertEquals(java.util.Set.of(), extra, lang + " has keys english does not");
        }
    }

    private static java.util.Set<String> keysOf(String lang) throws Exception {
        String resource = NTxMessages.RESOURCE_DIR + "antennas." + lang + ".tson";
        try (var in = TestMessages.class.getClassLoader().getResourceAsStream(resource)) {
            assertTrue(in != null, "missing resource " + resource);
            String text = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            java.util.Set<String> keys = new java.util.TreeSet<>();
            var m = java.util.regex.Pattern.compile("\"(antennas\\.[^\"]+)\"\\s*:").matcher(text);
            while (m.find()) {
                keys.add(m.group(1));
            }
            return keys;
        }
    }

    // ---- helpers

    private static void write(Path dir, String name, String content) throws Exception {
        Files.writeString(dir.resolve(name), content, StandardCharsets.UTF_8);
    }

    private static void deleteAll(Path dir) throws Exception {
        try (var s = Files.walk(dir)) {
            s.sorted(java.util.Comparator.reverseOrder()).forEach(p -> p.toFile().delete());
        }
    }

    private static String render(Path dir, String key, String locale, Object... args) throws Exception {
        return render(dir, key, locale, new ArrayList<>(), args);
    }

    /** The text {@code NTxMessages.text} gives for a key, asked from a real deck context. */
    private static String render(Path dir, String key, String locale, List<String> warnings, Object... args) throws Exception {
        Path deck = dir.resolve("deck.ntx");
        Files.writeString(deck, "import(\"stdlib\" \"layout\" \"text\")\npage { text(\"x\") }\n");
        var engine = new DefaultNTxEngine();
        engine.addLog(logger(warnings));
        var doc = engine.loadDocument(NPath.of(deck.toString()));
        var ctx = engine.newContext(null, doc.document(), doc, null, null);
        return NTxMessages.text(ctx, locale, key, args);
    }

    private static BufferedImage drawDeck(Path dir, String body, List<String> warnings) throws Exception {
        Path deck = dir.resolve("deck.ntx");
        Files.writeString(deck, "import(\"stdlib\" \"layout\" \"text\")\n" + body + "\n", StandardCharsets.UTF_8);
        var engine = new DefaultNTxEngine();
        engine.addLog(logger(warnings));
        var doc = engine.loadDocument(NPath.of(deck.toString()));
        return engine.renderImage(doc.pages().get(0), new NTxNodeRendererConfig(640, 360).withAnimate(false).withPrint(true));
    }

    private static BufferedImage drawAntenna(String node, String locale, List<String> warnings) throws Exception {
        Path f = Files.createTempFile("ant-", ".ntx");
        try {
            Files.writeString(f, "import(\"stdlib\" \"layout\" \"text\" \"antennas\")\nlocale = \"" + locale + "\"\npage { " + node + " }\n");
            var engine = new DefaultNTxEngine();
            engine.addLog(logger(warnings));
            var doc = engine.loadDocument(NPath.of(f.toString()));
            return engine.renderImage(doc.pages().get(0), new NTxNodeRendererConfig(640, 360).withAnimate(false).withPrint(true));
        } finally {
            Files.deleteIfExists(f);
        }
    }

    private static NTxLogger logger(List<String> warnings) {
        return new NTxLogger() {
            private void note(NMsg m) {
                if (m.isError() || m.isWarning()) {
                    warnings.add(String.valueOf(m));
                }
            }

            @Override public void log(NTxMsg msg) { note(msg.message()); }
            @Override public void log(NMsg message) { note(message); }
            @Override public void log(NMsg message, NTxSource source) { note(message); }
        };
    }

    private static boolean same(BufferedImage a, BufferedImage b) {
        if (a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) {
            return false;
        }
        for (int x = 0; x < a.getWidth(); x++) {
            for (int y = 0; y < a.getHeight(); y++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    return false;
                }
            }
        }
        return true;
    }
}
