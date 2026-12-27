package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Defects found while polishing the showcase: scoreboard title colour, graph edges with rounded corners, arrowheads. */
class TestShowcasePolish {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private final DefaultNTxEngine engine = new DefaultNTxEngine();

    private BufferedImage render(String source, int w, int h) {
        var page = engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))).page(0).get();
        return engine.renderImage(page, new NTxNodeRendererConfig(w, h).withAnimate(false).withPrint(true));
    }

    private static int[] pixels(BufferedImage i) {
        return i.getRGB(0, 0, i.getWidth(), i.getHeight(), null, 0, i.getWidth());
    }

    @Test
    void aUniversalInkRuleDoesNotRepaintTheTitleOfADarkScoreboard() {
        // a light page theme says (*) { color: dark }; the dark board keeps its own light title
        String src = "styles { \"*\": { color: \"#101010\" } }\n"
                + "page(background-color: white) { scoreboard(title: \"Final round\", theme: \"dark\", position: (0, 0), origin: top-left, size: (100, 100), "
                + "scores: [{name: \"A\", score: 5}, {name: \"B\", score: 3}]) }";
        BufferedImage img = render(src, 600, 400);
        int light = 0;
        for (int y = 5; y < 70; y++) {
            for (int x = 10; x < 400; x++) {
                int c = img.getRGB(x, y) & 0xffffff;
                if (((c >> 16) & 0xff) > 0xd0 && ((c >> 8) & 0xff) > 0xd0 && (c & 0xff) > 0xd0) {
                    light++;
                }
            }
        }
        assertTrue(light > 150, "the title is drawn in the dark theme's light ink, got " + light + " light pixels");
    }

    private static final String GRAPH = "page(background-color: white) { graph(graph-layout: orthogonal, direction: down%s, size: (100, 100), position: (0, 0), origin: top-left) {"
            + " rectangle(name: \"a\") rectangle(name: \"b\") rectangle(name: \"c\") rectangle(name: \"d\")"
            + " connector(from: \"a\", to: \"b\") connector(from: \"a\", to: \"c\") connector(from: \"b\", to: \"d\") connector(from: \"c\", to: \"d\") } }";

    @Test
    void roundedEdgeRoutingRoundsTheCornersOfAnOrthogonalGraph() {
        int[] square = pixels(render(GRAPH.formatted(""), 600, 400));
        int[] rounded = pixels(render(GRAPH.formatted(", edge-routing: rounded"), 600, 400));
        assertFalse(Arrays.equals(square, rounded), "rounded corners draw differently from square ones");
    }

    private int headSpread(String arrow) {
        String src = "page(background-color: white) { line(from: (10, 50), to: (90, 50), end-arrow: " + arrow + ", color: black, stroke: 1) }";
        BufferedImage img = render(src, 600, 400);
        int tallest = 0;
        for (int x = 440; x < 550; x++) {
            int dark = 0;
            for (int y = 120; y < 280; y++) {
                if ((img.getRGB(x, y) & 0xff) < 100) {
                    dark++;
                }
            }
            tallest = Math.max(tallest, dark);
        }
        return tallest;
    }

    @Test
    void theDefaultArrowheadIsSmallerThanTheOldTenByTenOne() {
        int oldDefault = headSpread("triangle-full(10, 10)");
        int now = headSpread("triangle-full()");
        assertTrue(oldDefault >= 10, "the old head is wide: " + oldDefault);
        assertTrue(now * 10 <= oldDefault * 7, "the default head spreads over " + now + " px instead of " + oldDefault);
        assertTrue(now >= 3, "and is still visible");
        assertTrue(headSpread("triangle-full(14, 12)") > now, "an explicit size still wins");
    }
}
