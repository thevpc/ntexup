package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxLayoutProbe;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LAYOUT-05: a {@code table} sized with the vocabulary of a {@code grid}. The same model (here a 3 x 2 set of
 * short texts) goes into both; cells are compared through the layout probe (row, column) -> rectangle.
 */
class TestTableSizing {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static final String DATA = "\"a\", \"bbbbbbbbbb\", \"c\", \"dddd\", \"e\", \"ffffffffffffffffffff\"";

    private static Map<String, NTxBounds2D> cells(String body) {
        NTxEngine e = new DefaultNTxEngine();
        String d = "page(background-color: white, size: (400px, 200px)) { " + body + " }";
        var doc = e.loadDocument(new ByteArrayInputStream(d.getBytes(StandardCharsets.UTF_8)));
        Map<String, NTxBounds2D> cells = new TreeMap<>();
        var cfg = new NTxNodeRendererConfig(400, 200).withAnimate(false).withPrint(true);
        cfg.setCapability(NTxLayoutProbe.CAPABILITY, new NTxLayoutProbe() {
            @Override
            public void text(NTxNode node, List<NTxBounds2D> lines, NTxBounds2D available) {
            }

            @Override
            public void cell(NTxNode container, NTxNode child, int row, int column, NTxBounds2D allocation) {
                cells.put(row + "," + column, allocation);
            }
        });
        e.renderImage(doc.page(0).get(), cfg);
        return cells;
    }

    private static String table(String props) {
        return "table(columns: 3" + (props.isEmpty() ? "" : ", " + props) + ", position: (0, 0), origin: top-left, data: [" + DATA + "])";
    }

    /** No `origin` here: on a grid it also shrinks the rows to their content, which is not part of this comparison. */
    private static String grid(String props) {
        return "grid(columns: 3, rows: 2, " + props + ") { text(\"a\") text(\"bbbbbbbbbb\") text(\"c\") text(\"dddd\") text(\"e\") text(\"ffffffffffffffffffff\") }";
    }

    private static double right(Map<String, NTxBounds2D> c, String key) {
        return c.get(key).minX() + c.get(key).widthX();
    }

    @Test
    void aTableAndAGridGivenTheSameSizeWeightsAndGapPlaceTheirCellsIdentically() {
        String shared = "size: (100, 100), columns-weight: [1, 2, 3], rows-weight: [1, 1], gap: 10px";
        var t = cells("table(columns: 3, " + shared + ", data: [" + DATA + "])");
        var g = cells(grid(shared));
        assertEquals(6, t.size());
        for (String key : g.keySet()) {
            assertEquals(g.get(key).minX(), t.get(key).minX(), 0.01, key + " x");
            assertEquals(g.get(key).minY(), t.get(key).minY(), 0.01, key + " y");
            assertEquals(g.get(key).widthX(), t.get(key).widthX(), 0.01, key + " width");
            assertEquals(g.get(key).widthY(), t.get(key).widthY(), 0.01, key + " height");
        }
        // 400 - 2 gaps = 380 shared 1 : 2 : 3
        assertEquals(380.0 / 6, t.get("1,1").widthX(), 0.01);
        assertEquals(380.0 / 6 + 10, t.get("1,2").minX(), 0.01);
    }

    @Test
    void withoutSizeAWeightOnlyRedistributesTheContentWidth() {
        var plain = cells(table(""));
        var weighted = cells(table("columns-weight: [1, 1, 1]"));
        assertEquals(right(plain, "1,3"), right(weighted, "1,3"), 0.01, "same total width");
        assertEquals(right(weighted, "1,3") / 3, weighted.get("1,1").widthX(), 0.01, "equal columns");
        assertTrue(plain.get("1,1").widthX() < weighted.get("1,1").widthX());
    }

    @Test
    void anExplicitSizeAddsTheSurplusEquallyToEveryTrackWhenThereAreNoWeights() {
        var natural = cells(table(""));
        var sized = cells(table("size: (100, 100)"));
        double extraW = (400 - right(natural, "1,3")) / 3;
        for (String col : new String[]{"1", "2", "3"}) {
            assertEquals(natural.get("1," + col).widthX() + extraW, sized.get("1," + col).widthX(), 0.01, "column " + col);
        }
        assertEquals(400, right(sized, "1,3"), 0.01);
        double naturalH = natural.get("2,1").minY() + natural.get("2,1").widthY();
        assertEquals(200, sized.get("2,1").minY() + sized.get("2,1").widthY(), 0.01);
        assertTrue(naturalH < 200);
    }

    @Test
    void aSizeSmallerThanTheContentNeverShrinksTheTracks() {
        var natural = cells(table(""));
        var small = cells(table("size: (10, 10)"));
        assertEquals(right(natural, "1,3"), right(small, "1,3"), 0.01);
    }

    @Test
    void aWidthAloneStretchesOnlyTheColumns() {
        var natural = cells(table(""));
        var wide = cells(table("width: 100"));
        assertEquals(400, right(wide, "1,3"), 0.01);
        assertEquals(natural.get("2,1").widthY(), wide.get("2,1").widthY(), 0.01);
    }

    @Test
    void gapSeparatesTheTracksOfAContentSizedTable() {
        var plain = cells(table(""));
        var gapped = cells(table("gap: 10px"));
        assertEquals(plain.get("1,1").widthX(), gapped.get("1,1").widthX(), 0.01, "tracks keep their content size");
        assertEquals(right(gapped, "1,1") + 10, gapped.get("1,2").minX(), 0.01);
        assertEquals(right(plain, "1,3") + 20, right(gapped, "1,3"), 0.01);
        assertEquals(plain.get("2,1").minY() + 10, gapped.get("2,1").minY(), 0.01, "row gap");
    }

    @Test
    void colGapAndRowGapOverrideGap() {
        var c = cells(table("gap: 10px, col-gap: 0, row-gap: 30px"));
        assertEquals(right(c, "1,1"), c.get("1,2").minX(), 0.01);
        assertEquals(c.get("1,1").minY() + c.get("1,1").widthY() + 30, c.get("2,1").minY(), 0.01);
    }

    @Test
    void aTableWithoutAnyNewPropertyKeepsItsPositions() {
        var a = cells(table(""));
        var b = cells(table("gap: 0"));
        for (String k : a.keySet()) {
            assertEquals(a.get(k).minX(), b.get(k).minX(), 0);
            assertEquals(a.get(k).widthX(), b.get(k).widthX(), 0);
            assertEquals(a.get(k).minY(), b.get(k).minY(), 0);
        }
    }
}
