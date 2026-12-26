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
 * LAYOUT-04: {@code gap}, {@code col-gap} and {@code row-gap}, in-slot {@code at}, compact cells in stretched
 * tracks, nested grids, wrapped text in narrow tracks, spans, and the guarantee that a grid without any of the
 * new options keeps its positions. Page 400 x 200 px; grids fill it unless stated.
 */
class TestGridGaps {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private List<NTxPlaced> page(String body) {
        NTxEngine e = new DefaultNTxEngine();
        String d = "page(background-color: white, size: (400px, 200px)) { " + body + " }";
        var doc = e.loadDocument(new ByteArrayInputStream(d.getBytes(StandardCharsets.UTF_8)));
        List<NTxPlaced> placed = new ArrayList<>();
        var cfg = new NTxNodeRendererConfig(400, 200).withAnimate(false).withPrint(true);
        cfg.setCapability(NTxRenderSessionListener.CAPABILITY, (NTxRenderSessionListener) s -> placed.addAll(s.geometry().placed()));
        e.renderImage(doc.page(0).get(), cfg);
        return placed;
    }

    private List<NTxPlaced> grid(String props, String cells) {
        return page("grid(" + props + ", position: (0, 0), size: (100, 100), origin: top-left) { " + cells + " }");
    }

    private static Rectangle2D r(List<NTxPlaced> placed, String name) {
        return placed.stream().filter(p -> name.equals(p.name)).findFirst().orElseThrow(() -> new AssertionError("no " + name)).outline().getBounds2D();
    }

    private static void assertBox(List<NTxPlaced> p, String name, double x, double y, double w, double h) {
        Rectangle2D b = r(p, name);
        assertEquals(x, b.getX(), 0.01, name + " x");
        assertEquals(y, b.getY(), 0.01, name + " y");
        assertEquals(w, b.getWidth(), 0.01, name + " width");
        assertEquals(h, b.getHeight(), 0.01, name + " height");
    }

    private static final String FOUR = "rectangle(name: \"a\") rectangle(name: \"b\") rectangle(name: \"c\") rectangle(name: \"d\")";

    @Test
    void gapSeparatesWeightedTracksAndTheGridKeepsItsOuterSize() {
        var p = grid("columns: 2, rows: 2, gap: 20px", FOUR);
        assertBox(p, "a", 0, 0, 190, 90);
        assertBox(p, "b", 210, 0, 190, 90);
        assertBox(p, "c", 0, 110, 190, 90);
        assertBox(p, "d", 210, 110, 190, 90);
    }

    @Test
    void colGapAndRowGapOverrideGapPerAxisAndPlainNumbersArePercentagesOfTheGrid() {
        var p = grid("columns: 2, rows: 2, gap: 20px, col-gap: 10, row-gap: 0", FOUR);
        // col-gap 10 = 10% of 400 = 40 px; row-gap 0 beats gap
        assertBox(p, "a", 0, 0, 180, 100);
        assertBox(p, "b", 220, 0, 180, 100);
        assertBox(p, "c", 0, 100, 180, 100);
    }

    @Test
    void gapsFollowWeights() {
        var p = grid("columns: 2, rows: 1, gap: 40px, columns-weight: [1, 3]", "rectangle(name: \"a\") rectangle(name: \"b\")");
        // 400 - 40 = 360 shared 1 : 3
        assertBox(p, "a", 0, 0, 90, 200);
        assertBox(p, "b", 130, 0, 270, 200);
    }

    @Test
    void aSpanCoversTheGapsInsideIt() {
        var p = grid("columns: 3, rows: 2, gap: 20px",
                "rectangle(name: \"a\", colspan: 2) rectangle(name: \"b\") rectangle(name: \"c\") rectangle(name: \"d\") rectangle(name: \"e\")");
        // tracks are (400 - 40) / 3 = 120 wide; a covers two tracks and the gap between them
        assertBox(p, "a", 0, 0, 260, 90);
        assertBox(p, "b", 280, 0, 120, 90);
        assertBox(p, "e", 280, 110, 120, 90);
    }

    @Test
    void gapsApplyToCompactTracksAndTheFlexibleOnesShareWhatIsLeft() {
        var p = grid("columns: 3, rows: 1, gap: 20px",
                "rectangle(name: \"a\", size: (60px, 20px), col-fit: min) rectangle(name: \"b\") rectangle(name: \"c\")");
        // 400 - 2 gaps = 360; compact 60; the other two share 300
        assertBox(p, "b", 80, 0, 150, 200);
        assertBox(p, "c", 250, 0, 150, 200);
    }

    @Test
    void gapsApplyToGridFitAndTheGridGrowsByThem() {
        var p = grid("columns: 2, rows: 2, grid-fit: both, gap: 10px",
                "rectangle(name: \"a\", size: (60px, 20px)) rectangle(name: \"b\", size: (100px, 20px)) "
                        + "rectangle(name: \"c\", size: (40px, 30px)) rectangle(name: \"d\", size: (80px, 30px))");
        assertEquals(70, r(p, "b").getX(), 0.01);
        assertEquals(30, r(p, "c").getY(), 0.01, "second row starts after the first (20) and one gap (10)");
        assertEquals(70, r(p, "d").getX(), 0.01);
    }

    @Test
    void rowAndColumnContainersTakeTheSameGap() {
        var p = page("row(gap: 20px, position: (0, 0), size: (100, 100), origin: top-left) { rectangle(name: \"a\") rectangle(name: \"b\") rectangle(name: \"c\") }");
        double w = (400 - 40) / 3.0;
        assertEquals(w, r(p, "a").getWidth(), 0.01);
        assertEquals(w + 20, r(p, "b").getX(), 0.01);
        var q = page("col(gap: 20px, position: (0, 0), size: (100, 100), origin: top-left) { rectangle(name: \"a\") rectangle(name: \"b\") }");
        assertEquals(90, r(q, "a").getHeight(), 0.01);
        assertEquals(110, r(q, "b").getY(), 0.01);
    }

    @Test
    void aGridWithoutGapKeepsItsPositionsExactly() {
        var plain = grid("columns: 3, rows: 2", FOUR + " rectangle(name: \"e\") rectangle(name: \"f\")");
        var zero = grid("columns: 3, rows: 2, gap: 0", FOUR + " rectangle(name: \"e\") rectangle(name: \"f\")");
        for (String n : new String[]{"a", "b", "c", "d", "e", "f"}) {
            assertEquals(r(plain, n), r(zero, n), n);
        }
        assertBox(plain, "b", 400.0 / 3, 0, 400.0 / 3, 100);
        assertBox(plain, "f", 800.0 / 3, 100, 400.0 / 3, 100);
    }

    // ---- compact cells in stretched tracks ----

    @Test
    void atPlacesACompactChildInsideItsStretchedSlot() {
        for (String[] c : new String[][]{{"top-left", "0", "0"}, {"center", "175", "90"}, {"bottom-right", "350", "180"}, {"top", "175", "0"}}) {
            var p = grid("columns: 1, rows: 1",
                    "rectangle(name: \"a\", size: (50px, 20px), cell-fit: both, at: " + c[0] + ")");
            assertEquals(Double.parseDouble(c[1]), r(p, "a").getX(), 0.01, c[0] + " x");
            assertEquals(Double.parseDouble(c[2]), r(p, "a").getY(), 0.01, c[0] + " y");
            assertEquals(50, r(p, "a").getWidth(), 0.01);
        }
    }

    @Test
    void aCompactChildKeepsTheSlotCornerWithoutAt() {
        var p = grid("columns: 1, rows: 1", "rectangle(name: \"a\", size: (50px, 20px), cell-fit: both)");
        assertBox(p, "a", 0, 0, 50, 20);
    }

    // ---- nested grids ----

    @Test
    void aNestedGridFillsItsSlotAndHasItsOwnGaps() {
        var p = page("grid(columns: 2, rows: 1, gap: 20px, position: (0, 0), size: (100, 100), origin: top-left) { "
                + "grid(columns: 2, rows: 1, gap: 10px, name: \"in\") { rectangle(name: \"a\") rectangle(name: \"b\") } rectangle(name: \"o\") }");
        assertBox(p, "in", 0, 0, 190, 200);
        assertBox(p, "o", 210, 0, 190, 200);
        // inner tracks: (190 - 10) / 2 = 90
        assertBox(p, "a", 0, 0, 90, 200);
        assertBox(p, "b", 100, 0, 90, 200);
    }

    @Test
    void aNestedGridWithoutGapIsNotAffectedByTheOuterGap() {
        var p = page("grid(columns: 2, rows: 1, gap: 20px, position: (0, 0), size: (100, 100), origin: top-left) { "
                + "grid(columns: 2, rows: 1, name: \"in\") { rectangle(name: \"a\") rectangle(name: \"b\") } rectangle(name: \"o\") }");
        assertBox(p, "a", 0, 0, 95, 200);
        assertBox(p, "b", 95, 0, 95, 200);
    }

    // ---- narrow wrapped text ----

    @Test
    void wrappedTextGrowsItsFittedRowWhenTheTrackGetsNarrower() {
        String lorem = "text(\"one two three four five six seven eight nine ten eleven twelve\", name: \"t\", row-fit: min, text-wrap: wrap)";
        var wide = grid("columns: 1, rows: 1", lorem);
        var narrow = page("grid(columns: 1, rows: 1, position: (0, 0), size: (25, 100), origin: top-left) { " + lorem + " }");
        assertTrue(r(narrow, "t").getHeight() > 2 * r(wide, "t").getHeight(),
                "narrow " + r(narrow, "t").getHeight() + " wide " + r(wide, "t").getHeight());
    }
}
