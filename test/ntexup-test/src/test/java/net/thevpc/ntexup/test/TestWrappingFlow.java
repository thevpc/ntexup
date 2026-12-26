package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.renderer.NTxPlaced;
import net.thevpc.ntexup.api.renderer.NTxRenderSessionListener;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.geom.Rectangle2D;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** LAYOUT-06: the wrapping {@code flow} (the toolbar of the layout comparison). Page 400 x 200 px. */
class TestWrappingFlow {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static final int[] WIDTHS = {60, 90, 50, 110, 70, 80, 100};

    private static String chips(String extra) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < WIDTHS.length; i++) {
            sb.append("rectangle(name: \"c").append(i + 1).append("\", size: (").append(WIDTHS[i]).append("px, 20px)").append(extra).append(") ");
        }
        return sb.toString();
    }

    private List<NTxPlaced> page(String flowProps, String children) {
        NTxEngine e = new DefaultNTxEngine();
        String d = "page(background-color: white, size: (400px, 200px)) { flow(name: \"f\"" + flowProps
                + ", position: (0, 0), origin: top-left) { " + children + " } }";
        var doc = e.loadDocument(new ByteArrayInputStream(d.getBytes(StandardCharsets.UTF_8)));
        List<NTxPlaced> placed = new ArrayList<>();
        var cfg = new NTxNodeRendererConfig(400, 200).withAnimate(false).withPrint(true);
        cfg.setCapability(NTxRenderSessionListener.CAPABILITY, (NTxRenderSessionListener) s -> placed.addAll(s.geometry().placed()));
        e.renderImage(doc.page(0).get(), cfg);
        return placed;
    }

    private static Rectangle2D r(List<NTxPlaced> placed, String name) {
        return placed.stream().filter(p -> name.equals(p.name)).findFirst().orElseThrow(() -> new AssertionError("no " + name)).outline().getBounds2D();
    }

    private static void at(List<NTxPlaced> p, String name, double x, double y) {
        assertEquals(x, r(p, name).getX(), 0.01, name + " x");
        assertEquals(y, r(p, name).getY(), 0.01, name + " y");
    }

    @Test
    void chipsKeepTheirOwnSizeAndWrapWhenTheNextOneWouldCrossTheEdge() {
        var p = page(", wrap: true, gap: 10px", chips(""));
        // line 1: 60 + 90 + 50 + 110 + 3 gaps = 340 (a fifth chip would need 420)
        at(p, "c1", 0, 0);
        at(p, "c2", 70, 0);
        at(p, "c3", 170, 0);
        at(p, "c4", 230, 0);
        // line 2 starts one line height plus one row gap lower
        at(p, "c5", 0, 30);
        at(p, "c6", 80, 30);
        at(p, "c7", 170, 30);
        for (int i = 0; i < WIDTHS.length; i++) {
            assertEquals(WIDTHS[i], r(p, "c" + (i + 1)).getWidth(), 0.01);
            assertEquals(20, r(p, "c" + (i + 1)).getHeight(), 0.01);
        }
    }

    @Test
    void rowGapAndColGapSetTheTwoSpacingsIndependently() {
        var p = page(", wrap: true, col-gap: 0, row-gap: 20px", chips(""));
        // without a column gap 60 + 90 + 50 + 110 + 70 = 380 fit on one line
        at(p, "c2", 60, 0);
        at(p, "c5", 310, 0);
        at(p, "c6", 0, 40);
    }

    @Test
    void flowAlignPlacesEachLine() {
        var center = page(", wrap: true, gap: 10px, flow-align: center", chips(""));
        at(center, "c1", 30, 0);       // (400 - 340) / 2
        at(center, "c5", 65, 30);      // (400 - 270) / 2
        var end = page(", wrap: true, gap: 10px, flow-align: end", chips(""));
        at(end, "c1", 60, 0);
        at(end, "c7", 300, 30);
    }

    @Test
    void aChildWiderThanTheLineGetsALineOfItsOwn() {
        var p = page(", wrap: true", "rectangle(name: \"a\", size: (100px, 20px)) rectangle(name: \"b\", size: (500px, 20px)) rectangle(name: \"c\", size: (100px, 20px))");
        at(p, "a", 0, 0);
        at(p, "b", 0, 20);
        assertEquals(500, r(p, "b").getWidth(), 0.01, "a child keeps its own explicit size and overflows its line");
        at(p, "c", 0, 40);
    }

    @Test
    void marginsCountTowardsTheChipsBox() {
        var p = page(", wrap: true", "rectangle(name: \"a\", size: (100px, 20px), margin: 5px) rectangle(name: \"b\", size: (100px, 20px), margin: 5px)");
        // each box is 110 x 30; the second starts after the first
        assertEquals(115, r(p, "b").getX(), 0.01);
    }

    @Test
    void aContainerSeesTheHeightOfTheWrappedLines() {
        NTxEngine e = new DefaultNTxEngine();
        String d = "page(background-color: white, size: (400px, 200px)) { col(position: (0, 0), size: (100, 100), origin: top-left) { "
                + "flow(name: \"f\", wrap: true, gap: 10px, row-fit: min) { " + chips("") + "} rectangle(name: \"below\") } }";
        var doc = e.loadDocument(new ByteArrayInputStream(d.getBytes(StandardCharsets.UTF_8)));
        List<NTxPlaced> placed = new ArrayList<>();
        var cfg = new NTxNodeRendererConfig(400, 200).withAnimate(false).withPrint(true);
        cfg.setCapability(NTxRenderSessionListener.CAPABILITY, (NTxRenderSessionListener) s -> placed.addAll(s.geometry().placed()));
        e.renderImage(doc.page(0).get(), cfg);
        // two lines of 20 and a gap of 10: the next row starts at 50 and takes the rest
        assertEquals(50, r(placed, "below").getY(), 0.01);
        assertEquals(150, r(placed, "below").getHeight(), 0.01);
    }

    @Test
    void wrapOffOrFalseKeepsTheExistingSingleLine() {
        var legacy = page("", chips(""));
        var off = page(", wrap: false", chips(""));
        for (int i = 1; i <= WIDTHS.length; i++) {
            assertEquals(r(legacy, "c" + i), r(off, "c" + i), "c" + i);
        }
        // the existing behaviour, pinned so that it only changes on purpose: one line, a fixed advance
        assertEquals(0, r(legacy, "c1").getY(), 0.01);
        assertEquals(0, r(legacy, "c7").getY(), 0.01);
        assertTrue(r(legacy, "c2").getX() < 60, "children are not wrapped or spaced by their width");
    }

    @Test
    void theWordWrapAlsoTurnsItOn() {
        var p = page(", wrap: wrap, gap: 10px", chips(""));
        at(p, "c5", 0, 30);
    }
}
