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

/**
 * LAYOUT-01: the layout behaviours that exist today for the three reference cases (see
 * documentation/todo/presentation-engine/layout-comparison.md). Only what works is pinned here, as the baseline
 * that later layout options must leave unchanged. What is missing (wrapping, in-slot alignment, gaps) is
 * described in the document, not asserted.
 */
class TestLayoutCases {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private List<NTxPlaced> place(String body) {
        NTxEngine e = new DefaultNTxEngine();
        String d = "page(background-color: white, size: (400px, 200px)) { " + body + " }";
        var doc = e.loadDocument(new ByteArrayInputStream(d.getBytes(StandardCharsets.UTF_8)));
        List<NTxPlaced> placed = new ArrayList<>();
        var cfg = new NTxNodeRendererConfig(400, 200).withAnimate(false).withPrint(true);
        cfg.setCapability(NTxRenderSessionListener.CAPABILITY, (NTxRenderSessionListener) s -> placed.addAll(s.geometry().placed()));
        e.renderImage(doc.page(0).get(), cfg);
        return placed;
    }

    private static Rectangle2D at(List<NTxPlaced> placed, String name) {
        return placed.stream().filter(p -> name.equals(p.name)).findFirst().orElseThrow().outline().getBounds2D();
    }

    @Test
    void caseA_compactLabelColumnSharesTheWidestLabelAndTheValueTakesTheRest() {
        var p = place("grid(columns: 2, rows: 2, position: (0, 0), size: (100, 40), origin: top-left) {"
                + " text(\"Name:\", name: \"l1\", col-fit: min) rectangle(name: \"v1\")"
                + " text(\"Description:\", name: \"l2\", col-fit: min) rectangle(name: \"v2\") }");
        double column = at(p, "l2").getWidth();
        assertEquals(column, at(p, "v1").getX(), 1e-6, "one label column for both rows");
        assertEquals(at(p, "v1").getX(), at(p, "v2").getX(), 1e-6);
        assertEquals(400 - column, at(p, "v1").getWidth(), 1e-6, "the value takes the remaining width");
        // the short label keeps its natural width inside the shared column
        assertEquals(true, at(p, "l1").getWidth() < column);
    }

    @Test
    void caseC_gridKeepsColumnsAlignedAcrossRowsOfDifferentWidths() {
        String cells = "rectangle(name: \"a1\", size: (60px, 20px)) rectangle(name: \"a2\", size: (120px, 20px)) rectangle(name: \"a3\", size: (40px, 20px)) "
                + "rectangle(name: \"b1\", size: (100px, 20px)) rectangle(name: \"b2\", size: (50px, 20px)) rectangle(name: \"b3\", size: (80px, 20px)) ";
        var p = place("grid(columns: 3, rows: 2, grid-fit: both, position: (0, 0), origin: top-left) { " + cells + "}");
        for (String[] column : new String[][]{{"a1", "b1"}, {"a2", "b2"}, {"a3", "b3"}}) {
            assertEquals(at(p, column[0]).getX(), at(p, column[1]).getX(), 1e-6, "column of " + column[0]);
        }
        assertEquals(100, at(p, "a2").getX(), 1e-6, "column 1 is as wide as its widest cell");
        assertEquals(220, at(p, "a3").getX(), 1e-6, "column 2 is as wide as its widest cell");
        assertEquals(20, at(p, "b1").getY(), 1e-6);
    }

    @Test
    void childMarginsAreTheOnlySpacingBetweenTracks() {
        var p = place("grid(columns: 2, rows: 1, grid-fit: both, position: (0, 0), origin: top-left) { "
                + "rectangle(name: \"a\", size: (60px, 20px), margin: 4px) rectangle(name: \"b\", size: (60px, 20px), margin: 4px) }");
        assertEquals(4, at(p, "a").getX(), 1e-6);
        assertEquals(68 + 4, at(p, "b").getX(), 1e-6, "the second track starts after the first cell and both margins");
    }
}
