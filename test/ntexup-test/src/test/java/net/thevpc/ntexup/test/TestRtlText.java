package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.log.NTxLogger;
import net.thevpc.ntexup.api.log.NTxMsg;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.renderer.text.NTxDirection;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.ntexup.api.util.NTxFontFallback;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.text.NMsg;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.Font;
import java.awt.GraphicsEnvironment;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Right-to-left text: the {@code dir} property, logical alignment, digits, and the font fallback that keeps
 * Arabic from drawing as empty boxes. Rendering tests skip when the machine has no Arabic-capable font.
 */
class TestRtlText {
    private static final String ARABIC = "مرحبا بالعالم";

    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    @Test
    void directionFollowsTheFirstStrongCharacter() {
        assertEquals(NTxDirection.LTR, NTxDirection.resolve(null, ARABIC));
        assertEquals(NTxDirection.LTR, NTxDirection.resolve("ltr", ARABIC));
        assertEquals(NTxDirection.RTL, NTxDirection.resolve("rtl", "abc"));
        assertEquals(NTxDirection.RTL, NTxDirection.resolve("auto", "12 " + ARABIC + " abc"));
        assertEquals(NTxDirection.LTR, NTxDirection.resolve("auto", "12 abc " + ARABIC));
        assertEquals(NTxDirection.LTR, NTxDirection.resolve("auto", "123"));
        assertTrue(NTxDirection.containsRtl("a " + ARABIC));
        assertTrue(!NTxDirection.containsRtl("only latin 123"));
    }

    @Test
    void fallbackFindsAFontThatDisplaysArabic() {
        // a physical font without Arabic glyphs; skip where none is installed
        Font latinOnly = null;
        for (String name : GraphicsEnvironment.getLocalGraphicsEnvironment().getAvailableFontFamilyNames()) {
            Font f = new Font(name, Font.PLAIN, 16);
            if (f.canDisplayUpTo(ARABIC) >= 0 && f.canDisplayUpTo("abc") < 0) {
                latinOnly = f;
                break;
            }
        }
        assumeTrue(latinOnly != null, "no Latin-only font installed");
        NTxFontFallback.Result r = NTxFontFallback.pick(latinOnly, ARABIC, null);
        assumeTrue(r.missingCodePoint < 0, "no Arabic-capable font installed");
        assertTrue(r.font.canDisplayUpTo(ARABIC) < 0);
        assertEquals(16f, r.font.getSize2D());
        // Latin text keeps the font it asked for
        assertEquals(latinOnly, NTxFontFallback.pick(latinOnly, "abc", null).font);
        // italic Arabic: the fallback drops the italic style rather than draw boxes
        Font italic = latinOnly.deriveFont(Font.ITALIC);
        assertTrue(NTxFontFallback.pick(italic, ARABIC, null).font.canDisplayUpTo(ARABIC) < 0);
    }

    @Test
    void anUnknownCharacterIsReportedNotSilentlyDrawnAsABox() {
        Font f = new Font("SansSerif", Font.PLAIN, 16);
        // U+0980 is not in the usual system fonts; skip where one has it
        assumeTrue(new Font("DejaVu Sans", Font.PLAIN, 16).canDisplay(0x0980) == false);
        NTxFontFallback.Result r = NTxFontFallback.pick(new Font("Serif", Font.PLAIN, 16), "ঀ", List.of("DejaVu Sans"));
        assertEquals(0x0980, r.missingCodePoint);
    }

    @Test
    void startAlignsRightUnderRtlAndEndAlignsLeft() throws Exception {
        assumeTrue(new Font("SansSerif", Font.PLAIN, 16).canDisplayUpTo(ARABIC) < 0, "no Arabic-capable font");
        int[] ltr = inkExtent("text(\"" + ARABIC + "\", font-size:8%P, size:(100, 30))");
        int[] rtl = inkExtent("text(\"" + ARABIC + "\", font-size:8%P, size:(100, 30), dir:rtl)");
        int[] rtlEnd = inkExtent("text(\"" + ARABIC + "\", font-size:8%P, size:(100, 30), dir:rtl, text-align:end)");
        int[] rtlLeft = inkExtent("text(\"" + ARABIC + "\", font-size:8%P, size:(100, 30), dir:rtl, text-align:left)");
        // default and start follow dir; the physical values do not
        assertTrue(ltr[0] < 80, "ltr text starts at the left edge: " + ltr[0]);
        assertTrue(rtl[1] > 560, "rtl text ends at the right edge: " + rtl[1]);
        assertTrue(rtlEnd[0] < 80, "end under rtl is the left edge: " + rtlEnd[0]);
        assertTrue(rtlLeft[0] < 80, "left stays left under rtl: " + rtlLeft[0]);
    }

    @Test
    void sourceBlocksStayLeftToRightUnderRtl() throws Exception {
        String src = "source(ntexup, \"abc\", size:(100, 30), font-size:8%P, at:top-left)";
        BufferedImage ltr = render(src, new ArrayList<>());
        BufferedImage rtl = render("group(dir:rtl) { " + src + " }", new ArrayList<>());
        assertTrue(sameImage(ltr, rtl), "a source block is drawn the same under dir:rtl");
    }

    @Test
    void arabicIndicDigitsReplaceLatinDigits() throws Exception {
        assumeTrue(new Font("SansSerif", Font.PLAIN, 16).canDisplayUpTo("٠١٢٣٤٥٦٧٨٩") < 0, "no Arabic-capable font");
        // same text, latin and arabic-indic digits: different pixels
        BufferedImage latin = render("text(\"2026\", font-size:8%P, size:(100, 30))", new ArrayList<>());
        BufferedImage indic = render("text(\"2026\", font-size:8%P, size:(100, 30), digits:\"arabic-indic\")", new ArrayList<>());
        assertTrue(!sameImage(latin, indic));
    }

    @Test
    void aMissingGlyphIsAWarning() throws Exception {
        assumeTrue(!new Font("Serif", Font.PLAIN, 16).canDisplay(0x0980)
                && !new Font("SansSerif", Font.PLAIN, 16).canDisplay(0x0980)
                && !new Font("DejaVu Sans", Font.PLAIN, 16).canDisplay(0x0980)
                && !new Font("Noto Sans Arabic", Font.PLAIN, 16).canDisplay(0x0980), "a font has the test character");
        List<String> warnings = new ArrayList<>();
        render("text(\"x ঀ\", font-size:8%P, size:(100, 30), font-family:\"Serif\")", warnings);
        assertTrue(warnings.stream().anyMatch(w -> w.contains("U+0980")), warnings.toString());
    }

    // ---- helpers

    /** Leftmost and rightmost columns holding dark pixels, on a 640 x 360 page. */
    private static int[] inkExtent(String node) throws Exception {
        BufferedImage img = render(node, new ArrayList<>());
        int min = Integer.MAX_VALUE;
        int max = -1;
        for (int x = 0; x < img.getWidth(); x++) {
            for (int y = 0; y < img.getHeight(); y++) {
                int rgb = img.getRGB(x, y);
                int lum = ((rgb >> 16 & 0xff) + (rgb >> 8 & 0xff) + (rgb & 0xff)) / 3;
                if (lum < 100) {
                    min = Math.min(min, x);
                    max = Math.max(max, x);
                    break;
                }
            }
        }
        assertTrue(max >= 0, "nothing was drawn");
        return new int[]{min, max};
    }

    private static boolean sameImage(BufferedImage a, BufferedImage b) {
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

    private static BufferedImage render(String node, List<String> warnings) throws Exception {
        Path f = Files.createTempFile("rtl-", ".ntx");
        try {
            Files.writeString(f, "import(\"stdlib\" \"layout\" \"text\")\npage { " + node + " }\n");
            var engine = new DefaultNTxEngine();
            engine.addLog(new NTxLogger() {
                private void note(NMsg m) {
                    if (m.isError() || m.isWarning()) {
                        warnings.add(String.valueOf(m));
                    }
                }

                @Override public void log(NTxMsg msg) { note(msg.message()); }
                @Override public void log(NMsg message) { note(message); }
                @Override public void log(NMsg message, NTxSource source) { note(message); }
            });
            var doc = engine.loadDocument(NPath.of(f.toString()));
            return engine.renderImage(doc.pages().get(0), new NTxNodeRendererConfig(640, 360).withAnimate(false).withPrint(true));
        } finally {
            Files.deleteIfExists(f);
        }
    }
}
