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

/**
 * LAYOUT-02: what happens when cells ask for different things on the same grid track. The rules are written in
 * user-guide/22-positioning-geometry.md ("Track conflicts"); every test states the rule it checks and the exact
 * rectangles it expects, on a 400 x 200 px grid.
 */
class TestGridTrackRules {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private List<NTxPlaced> grid(String props, String cells) {
        NTxEngine e = new DefaultNTxEngine();
        String d = "page(background-color: white, size: (400px, 200px)) { grid(" + props
                + ", position: (0, 0), size: (100, 100), origin: top-left) { " + cells + " } }";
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

    private static void assertRect(List<NTxPlaced> p, String name, double x, double w) {
        Rectangle2D b = r(p, name);
        assertEquals(x, b.getX(), 0.01, name + " x");
        assertEquals(w, b.getWidth(), 0.01, name + " width");
    }

    private static String box(String name, int w, String extra) {
        return "rectangle(name: \"" + name + "\", size: (" + w + "px, 20px)" + (extra.isEmpty() ? "" : ", " + extra) + ") ";
    }

    @Test
    void rule1_aFitRequestMakesTheTrackCompactWhateverItsWeight() {
        var p = grid("columns: 2, rows: 1", box("a", 60, "col-fit: min, col-weight: 9") + "rectangle(name: \"b\")");
        assertRect(p, "a", 0, 60);
        assertRect(p, "b", 60, 340);
    }

    @Test
    void rule2_aCompactTrackIsAsWideAsItsWidestCellEvenOneThatDidNotAsk() {
        var p = grid("columns: 2, rows: 2",
                box("a", 60, "col-fit: min") + "rectangle(name: \"x\") "
                        + box("b", 100, "") + "rectangle(name: \"y\")");
        // the track is 100 (b), a keeps its own 60 inside it
        assertRect(p, "a", 0, 60);
        assertRect(p, "b", 0, 100);
        assertRect(p, "x", 100, 300);
        assertRect(p, "y", 100, 300);
    }

    @Test
    void rule3_aFillerMeasuresAsItsWeightedShareSoItKeepsACompactTrackWide() {
        // a has no intrinsic size: its measure is the 200 px it would get from two equal weights
        var p = grid("columns: 2, rows: 1", "rectangle(name: \"a\", col-fit: min) rectangle(name: \"b\")");
        assertRect(p, "a", 0, 200);
        assertRect(p, "b", 200, 200);
        // an unrequesting filler in a compact track does the same: column 1 is 400 * 1/6 = 66.7, not 40
        var q = grid("columns: 3, rows: 2",
                box("a", 40, "col-fit: min") + "rectangle(name: \"b\", col-weight: 1) rectangle(name: \"c\", col-weight: 3) "
                        + "rectangle(name: \"d\") rectangle(name: \"e\", col-weight: 2) rectangle(name: \"f\")");
        assertEquals(400.0 / 6, r(q, "b").getX(), 0.01);
    }

    @Test
    void rule4_explicitSizeShapesTheCellInsideItsSlotAndNeverTheTrack() {
        var p = grid("columns: 2, rows: 1", box("a", 60, "") + "rectangle(name: \"b\")");
        assertRect(p, "a", 0, 60);
        assertRect(p, "b", 200, 200);
    }

    @Test
    void rule5_flexibleTracksShareTheRestByTheLargestWeightRequested() {
        var p = grid("columns: 3, rows: 2",
                box("a", 40, "col-fit: min") + "rectangle(name: \"b\", col-weight: 1) rectangle(name: \"c\", col-weight: 3) "
                        + box("d", 30, "") + "rectangle(name: \"e\", col-weight: 2) rectangle(name: \"f\")");
        // column 1 is compact (40); column 2 weighs max(1, 2) = 2, column 3 weighs max(3, 1) = 3 over the remaining 360
        assertRect(p, "b", 40, 144);
        assertRect(p, "c", 184, 216);
    }

    @Test
    void rule5_zeroNegativeAndMissingWeightsCountAsOne() {
        var p = grid("columns: 3, rows: 1",
                "rectangle(name: \"a\", col-weight: 0) rectangle(name: \"b\", col-weight: -4) rectangle(name: \"c\")");
        assertRect(p, "a", 0, 400.0 / 3);
        assertRect(p, "c", 800.0 / 3, 400.0 / 3);
    }

    @Test
    void rule6_aSpanOverCompactTracksAddsOnlyItsDeficitSplitEquallyAfterTheSingleTrackCells() {
        // a fit request on a span fits every track it covers
        var p = grid("columns: 3, rows: 2",
                box("s", 150, "colspan: 2, col-fit: min") + "rectangle(name: \"s3\") "
                        + box("a", 40, "col-fit: min") + box("b", 30, "col-fit: min") + "rectangle(name: \"c\")");
        // single cells need 40 and 30; the span needs 150, so the missing 80 is split 40 / 40
        assertRect(p, "a", 0, 40);
        assertRect(p, "b", 80, 30);
        assertRect(p, "c", 150, 250);
    }

    @Test
    void rule6_aSpanThatTouchesAFlexibleTrackReservesNothing() {
        var p = grid("columns: 3, rows: 2",
                box("s", 150, "colspan: 2") + "rectangle(name: \"s3\") "
                        + box("a", 40, "col-fit: min") + "rectangle(name: \"b\") rectangle(name: \"c\")");
        // column 1 is compact (40), column 2 flexible: the span adds nothing and the rest is shared 180 / 180
        assertRect(p, "a", 0, 40);
        assertRect(p, "b", 40, 180);
        assertRect(p, "c", 220, 180);
    }

    @Test
    void theSameRulesApplyToRows() {
        var p = grid("columns: 1, rows: 3", box("a", 60, "row-fit: min, row-weight: 9") + "rectangle(name: \"b\", row-weight: 1) rectangle(name: \"c\", row-weight: 3)");
        assertEquals(0, r(p, "a").getY(), 0.01);
        assertEquals(20, r(p, "a").getHeight(), 0.01);
        assertEquals(20, r(p, "b").getY(), 0.01);
        assertEquals(45, r(p, "b").getHeight(), 0.01);
        assertEquals(65, r(p, "c").getY(), 0.01);
        assertEquals(135, r(p, "c").getHeight(), 0.01);
    }

    @Test
    void rule7_whenCompactTracksOverflowTheyKeepTheirSizeAndFlexibleTracksGetNothing() {
        var p = grid("columns: 3, rows: 1",
                box("a", 250, "col-fit: min") + box("b", 250, "col-fit: min") + "rectangle(name: \"c\")");
        assertRect(p, "a", 0, 250);
        assertRect(p, "b", 250, 250);
        assertRect(p, "c", 500, 0);
    }

    @Test
    void rule7_aGridWithNoRoomLeavesCompactTracksAtTheirSizeAndFlexibleOnesEmpty() {
        NTxEngine e = new DefaultNTxEngine();
        String d = "page(background-color: white, size: (400px, 200px)) { grid(columns: 2, rows: 1, position: (0, 0), size: (0, 0), origin: top-left) { "
                + box("a", 60, "col-fit: min") + "rectangle(name: \"b\") } }";
        var doc = e.loadDocument(new ByteArrayInputStream(d.getBytes(StandardCharsets.UTF_8)));
        List<NTxPlaced> placed = new ArrayList<>();
        var cfg = new NTxNodeRendererConfig(400, 200).withAnimate(false).withPrint(true);
        cfg.setCapability(NTxRenderSessionListener.CAPABILITY, (NTxRenderSessionListener) s -> placed.addAll(s.geometry().placed()));
        e.renderImage(doc.page(0).get(), cfg);
        assertRect(placed, "a", 0, 60);
        double bw = r(placed, "b").getWidth();
        assertTrue(bw == 0 && Double.isFinite(r(placed, "b").getX()), "flexible track is empty and finite, got " + r(placed, "b"));
    }
}
