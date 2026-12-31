package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

/**
 * Every theme of the sibling {@code ntexup-templates} repository mirrors its slides when the deck sets
 * {@code documentDir = "rtl"}: the ink of a content slide's title band is reflected across the page (it moves from the left half
 * to the right half, except for ibtihel, whose title is nearly centred), and the cover differs. Skipped when the templates are not checked out beside this repository.
 */
class TestThemesRtl {
    private static final String[] THEMES = {"atelier", "classic", "eniso", "ibtihel", "lucid", "meridian", "orbit", "pleat"};

    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static Path templates() {
        for (Path p = Path.of("").toAbsolutePath(); p != null; p = p.getParent()) {
            Path candidate = p.resolve("ntexup-templates");
            if (Files.isDirectory(candidate.resolve("classic"))) {
                return candidate;
            }
        }
        return null;
    }

    @Test
    void everyThemeMirrorsItsContentSlideTitle() throws Exception {
        Path repo = templates();
        assumeTrue(repo != null, "ntexup-templates is not beside this repository");
        for (String theme : THEMES) {
            double ltr = inkCentre(repo, theme, "ltr", "content-slide(title:\"Content slide title\", section:\"S\"){ body{ text(\"x\") } }", 0.04, 0.22);
            double rtl = inkCentre(repo, theme, "rtl", "content-slide(title:\"Content slide title\", section:\"S\"){ body{ text(\"x\") } }", 0.04, 0.22);
            // mirrored: the centre of the title band's ink is reflected across the middle of the page
            assertTrue(Math.abs(ltr + rtl - 1) < 0.12, theme + ": ltr centre " + ltr + ", rtl centre " + rtl);
            if (!"ibtihel".equals(theme)) {
                // (ibtihel's title is nearly centred, so only the reflection above says anything for it)
                assertTrue(ltr < 0.45 && rtl > 0.55, theme + ": the title moves from the left half to the right half (" + ltr + " -> " + rtl + ")");
            }
        }
    }

    @Test
    void everyThemeMirrorsItsCover() throws Exception {
        Path repo = templates();
        assumeTrue(repo != null, "ntexup-templates is not beside this repository");
        for (String theme : THEMES) {
            // the cover's text block (title, subtitle, author) moves to the other side of the art
            double ltr = inkCentre(repo, theme, "ltr", "cover-slide()", 0.25, 0.75);
            double rtl = inkCentre(repo, theme, "rtl", "cover-slide()", 0.25, 0.75);
            assertTrue(Math.abs(ltr - rtl) > 0.05, theme + ": the cover differs between ltr and rtl (" + ltr + " / " + rtl + ")");
        }
    }

    /** Horizontal centre (0..1) of the pixels that differ from the band's background, in a horizontal band of the page. */
    private static double inkCentre(Path repo, String theme, String dir, String slide, double top, double bottom) throws Exception {
        Path f = Files.createTempFile("theme-", ".ntx");
        try {
            Files.writeString(f, "documentDir = \"" + dir + "\"\nthemeName = " + theme + "\ndocumentTitle = \"Deck\"\n"
                    + "documentChapter = \"C\"\ndocumentAuthor = \"A\"\ndocumentDate = \"2026\"\n"
                    + "theme-repositories(\"" + repo.toString().replace("\\", "/") + "\")\ntheme(themeName)\n" + slide + "\n");
            var engine = new DefaultNTxEngine();
            var doc = engine.loadDocument(NPath.of(f.toString()));
            BufferedImage img = engine.renderImage(doc.pages().get(0), new NTxNodeRendererConfig(640, 360).withAnimate(false).withPrint(true));
            int y0 = (int) (img.getHeight() * top);
            int y1 = (int) (img.getHeight() * bottom);
            Map<Integer, Integer> colours = new HashMap<>();
            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < img.getWidth(); x++) {
                    colours.merge(img.getRGB(x, y) & 0xffffff, 1, Integer::sum);
                }
            }
            int background = colours.entrySet().stream().max(Map.Entry.comparingByValue()).get().getKey();
            double sum = 0;
            long n = 0;
            for (int y = y0; y < y1; y++) {
                for (int x = 0; x < img.getWidth(); x++) {
                    if (distance(img.getRGB(x, y) & 0xffffff, background) > 120) {
                        sum += x;
                        n++;
                    }
                }
            }
            assertTrue(n > 0, theme + " " + dir + ": nothing drawn in the band");
            return sum / n / img.getWidth();
        } finally {
            Files.deleteIfExists(f);
        }
    }

    private static int distance(int a, int b) {
        return Math.abs((a >> 16 & 0xff) - (b >> 16 & 0xff)) + Math.abs((a >> 8 & 0xff) - (b >> 8 & 0xff)) + Math.abs((a & 0xff) - (b & 0xff));
    }
}
