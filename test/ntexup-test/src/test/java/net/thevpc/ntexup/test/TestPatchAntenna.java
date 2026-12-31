package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.log.NTxLogger;
import net.thevpc.ntexup.api.log.NTxMsg;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.text.NMsg;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** {@code patch-antenna}: the view selector, the feed types, units on lengths, and the 3D drawing. */
class TestPatchAntenna {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static BufferedImage draw(String node, List<String> warnings) throws Exception {
        Path f = Files.createTempFile("patch-", ".ntx");
        try {
            Files.writeString(f, "import(\"stdlib\" \"layout\" \"text\")\nimport(\"antennas\")\npage { " + node + " }\n");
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
            return engine.renderImage(doc.pages().get(0), new NTxNodeRendererConfig(640, 480).withAnimate(false).withPrint(true));
        } finally {
            Files.deleteIfExists(f);
        }
    }

    private static boolean same(BufferedImage a, BufferedImage b) {
        for (int x = 0; x < a.getWidth(); x++) {
            for (int y = 0; y < a.getHeight(); y++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    return false;
                }
            }
        }
        return true;
    }

    /** Pixels that are neither the white page nor the translucent background: how much was drawn. */
    private static int ink(BufferedImage img) {
        int n = 0;
        for (int x = 0; x < img.getWidth(); x++) {
            for (int y = 0; y < img.getHeight(); y++) {
                if ((img.getRGB(x, y) & 0xffffff) != 0xffffff) {
                    n++;
                }
            }
        }
        return n;
    }

    @Test
    void theViewSelectorDrawsTheSameDesignFromAboveOrAsASolid() throws Exception {
        List<String> warnings = new ArrayList<>();
        BufferedImage d2 = draw("patch-antenna(freq:2.4e9, theme:\"light\")", warnings);
        BufferedImage explicit2d = draw("patch-antenna(freq:2.4e9, theme:\"light\", view:\"2d\")", warnings);
        BufferedImage d3 = draw("patch-antenna(freq:2.4e9, theme:\"light\", view:\"3d\")", warnings);
        assertTrue(same(d2, explicit2d), "2d is the default view");
        assertFalse(same(d2, d3), "3d is a different drawing");
        assertTrue(ink(d3) > 2000 && ink(d2) > 2000);
        // the solid depends on the camera
        assertFalse(same(d3, draw("patch-antenna(freq:2.4e9, theme:\"light\", view:\"3d\", yaw:-50, pitch:60)", warnings)));
        assertEquals(List.of(), warnings);
    }

    @Test
    void eachFeedTypeAndEachOptionChangesTheDrawing() throws Exception {
        List<String> warnings = new ArrayList<>();
        for (String view : new String[]{"2d", "3d"}) {
            String base = "patch-antenna(freq:2.4e9, theme:\"light\", view:\"" + view + "\"";
            BufferedImage inset = draw(base + ")", warnings);
            for (String variant : new String[]{
                    ", feed:\"edge\"", ", feed:\"transformer\"", ", feed:\"probe\"",
                    ", inset:14mm", ", inset-w:9mm", ", feed-w:5mm", ", trim:4mm", ", slot-w:1.5mm, slot-l:12mm",
                    ", gnd-w:50mm, gnd-l:50mm", ", er:2.2", ", h:3mm"}) {
                assertFalse(same(inset, draw(base + variant + ")", warnings)), view + " " + variant + " changes the drawing");
            }
        }
        assertEquals(List.of(), warnings);
    }

    @Test
    void lengthsTakeUnits() throws Exception {
        List<String> warnings = new ArrayList<>();
        String a = "patch-antenna(w:38mm, l:29mm, h:1.6mm, er:4.4, theme:\"light\")";
        String b = "patch-antenna(w:0.038, l:0.029, h:1.6e-3, er:4.4, theme:\"light\")";
        assertTrue(same(draw(a, warnings), draw(b, warnings)), "38mm is 0.038 m");
        assertEquals(List.of(), warnings);
    }

    @Test
    void theTitleFollowsTheFeedAndTheLocale() throws Exception {
        List<String> warnings = new ArrayList<>();
        BufferedImage en = draw("patch-antenna(freq:2.4e9, theme:\"light\", locale:\"en\")", warnings);
        BufferedImage fr = draw("patch-antenna(freq:2.4e9, theme:\"light\", locale:\"fr\")", warnings);
        BufferedImage custom = draw("patch-antenna(freq:2.4e9, theme:\"light\", title:\"My antenna\")", warnings);
        assertFalse(same(en, fr));
        assertFalse(same(en, custom));
        assertEquals(List.of(), warnings);
    }
}
