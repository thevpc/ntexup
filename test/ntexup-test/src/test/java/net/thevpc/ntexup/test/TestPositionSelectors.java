package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * SELECT-02: combined position selectors (first, last, odd, even, an+b) on grids and on
 * the header, body and footer sections of tables.
 */
class TestPositionSelectors {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    /** Names of the texts whose computed color is red after rendering the page. */
    private TreeSet<String> reds(String styles, String content) {
        var engine = new DefaultNTxEngine();
        String source = styles + "\npage(background-color: white, size: (320px, 240px)) { " + content + " }";
        var doc = engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var page = doc.page(0).get();
        engine.renderImage(page, new NTxNodeRendererConfig(320, 240).withPrint(true));
        TreeSet<String> found = new TreeSet<>();
        List<NTxNode> stack = new ArrayList<>(List.of(doc.pages().get(0).compiledPage()));
        while (!stack.isEmpty()) {
            NTxNode n = stack.remove(stack.size() - 1);
            stack.addAll(n.children());
            if ("text".equals(n.type())) {
                String color = engine.computeProperty(n, "color").map(p -> p.getValue().asStringValue().orElse("")).orElse("");
                if ("red".equals(color)) {
                    found.add(n.getPropertyValue("value").map(v -> v.asStringValue().orElse("")).orElse("?"));
                }
            }
        }
        return found;
    }

    private static TreeSet<String> set(String... names) {
        return new TreeSet<>(List.of(names));
    }

    private static final String GRID8 = "grid(columns: 3, class: g) { "
            + "text(\"c1\") text(\"c2\") text(\"c3\") text(\"c4\") text(\"c5\") text(\"c6\") text(\"c7\") text(\"c8\") }";

    private TreeSet<String> grid(String selector) {
        return reds("styles { @g { " + selector + " { color: red } } }", GRID8);
    }

    @Test
    void gridFirstLastAndPeriodicPositions() {
        assertEquals(set("c1", "c2", "c3"), grid("grid-cell(row: first)"));
        assertEquals(set("c7", "c8"), grid("grid-cell(row: last)"));
        assertEquals(set("c3", "c6"), grid("grid-cell(col: last)"));
        assertEquals(set("c1", "c4", "c7"), grid("grid-cell(col: \"3n+1\")"));
        assertEquals(set("c2", "c3", "c5", "c6", "c8"), grid("grid-cell(col: \"n+2\")"));
        assertEquals(set("c4", "c5", "c6"), grid("grid-cell(row: \"2n\")"));
        assertEquals(set("c1", "c3", "c7"), grid("grid-cell(row: odd, col: odd)"));
    }

    @Test
    void incompleteFinalRowHasNoCellInTheLastColumn() {
        // 8 children on 3 columns: the last row holds c7 and c8, so row:last col:last is empty
        assertEquals(set(), grid("grid-cell(row: last, col: last)"));
        assertEquals(set("c8"), grid("grid-cell(row: last, col: 2)"));
        assertEquals(set("c7", "c8"), grid("grid-cell(row: last, col: \"n\")"));
    }

    @Test
    void spanningCellUsesItsStartingPosition() {
        String content = "grid(columns: 3, class: g) { text(\"c1\", colspan: 2) text(\"c2\") text(\"c3\") text(\"c4\") text(\"c5\") }";
        String s = "styles { @g { grid-cell(col: 2) { color: red } } }";
        // c1 covers columns 1-2 but starts in column 1; c4 is the only cell starting in column 2
        // (c1 and c2 fill row 1, c3 and c4 start row 2)
        assertEquals(set("c4"), reds(s, content));
        String last = "styles { @g { grid-cell(col: last) { color: red } } }";
        assertEquals(set("c2", "c5"), reds(last, content));
    }

    @Test
    void rowSpanStartingEarlierDoesNotMatchTheLastRow() {
        String content = "grid(columns: 2, class: g) { text(\"c1\", rowspan: 2) text(\"c2\") text(\"c3\") }";
        assertEquals(set("c3"), reds("styles { @g { grid-cell(row: last) { color: red } } }", content));
        assertEquals(set("c1", "c2"), reds("styles { @g { grid-cell(row: first) { color: red } } }", content));
    }

    private static final String TABLE = "table(class: t, header-data: [\"h1\", \"h2\", \"h3\"], "
            + "data: [\"a1\", \"a2\", \"a3\", \"b1\", \"b2\", \"b3\", \"c1\", \"c2\", \"c3\", \"d1\", \"d2\", \"d3\"], "
            + "footer-data: [[\"f1\", \"f2\", \"f3\"]])";

    private TreeSet<String> table(String selector) {
        return reds("styles { @t { " + selector + " { color: red } } }", TABLE);
    }

    @Test
    void tableBodyRowsFirstLastAndPeriodic() {
        assertEquals(set("a1", "a2", "a3"), table("table-row(row: first)"));
        assertEquals(set("d1", "d2", "d3"), table("table-row(row: last)"));
        assertEquals(set("b1", "b2", "b3", "d1", "d2", "d3"), table("table-row(row: \"2n\")"));
        assertEquals(set("a1", "a2", "a3", "c1", "c2", "c3"), table("table-row(row: \"2n+1\")"));
    }

    @Test
    void tableCellsCombineRowAndColumnAxes() {
        assertEquals(set("a3"), table("table-cell(row: first, col: last)"));
        assertEquals(set("d1"), table("table-cell(row: last, col: first)"));
        assertEquals(set("a1", "a3", "b1", "b3", "c1", "c3", "d1", "d3"), table("table-cell(col: odd)"));
        assertEquals(set("b2", "d2"), table("table-cell(row: even, col: 2)"));
    }

    @Test
    void headerAndFooterSectionsHaveTheirOwnLastAndFirst() {
        assertEquals(set("h3"), table("table-header(col: last)"));
        assertEquals(set("h1", "h2", "h3"), table("table-header(row: last)"));
        assertEquals(set("f1"), table("table-footer(col: first)"));
        assertEquals(set("f1", "f3"), table("table-footer(col: \"2n+1\")"));
        assertEquals(set("h1", "h2", "h3", "f1", "f2", "f3"),
                reds("styles { @t { table-header { color: red } table-footer { color: red } } }", TABLE));
    }

    @Test
    void headerAndFooterAreNeverCountedAsBodyRows() {
        // the last body row is d, not the footer; the first is a, not the header
        assertEquals(set("d3"), table("table-cell(row: last, col: last)"));
        assertEquals(set("a1"), table("table-cell(row: first, col: first)"));
    }

    @Test
    void nestedGridsIndexTheirOwnChildren() {
        String content = "grid(columns: 2, class: g) { grid(columns: 2, class: g) { text(\"t1\") text(\"t2\") text(\"t3\") } text(\"o2\") }";
        // each grid counts only its own layout children, so both have a last column and a last row
        assertEquals(set("o2", "t2"), reds("styles { @g { grid-cell(col: last) { color: red } } }", content));
        assertEquals(set("t3"), reds("styles { @g { grid-cell(row: last, col: first) { color: red } } }", content));
    }

    @Test
    void topLevelStructuralRulesTargetEveryGridAndTable() {
        // outside any class: the guide says a top-level block targets every grid and table
        assertEquals(set("c3", "c6"), reds("styles { grid-cell(col: last) { color: red } }", GRID8));
        assertEquals(set("c1", "c3", "c7"), reds("styles { grid-cell(row: odd, col: odd) { color: red } }", GRID8));
        String nested = "grid(columns: 2) { grid(columns: 2) { text(\"t1\") text(\"t2\") text(\"t3\") } text(\"o2\") }";
        assertEquals(set("o2", "t2"), reds("styles { grid-cell(col: last) { color: red } }", nested));
        assertEquals(set("d1", "d2", "d3"), reds("styles { table-row(row: last) { color: red } }", TABLE));
        assertEquals(set("a3"), reds("styles { table-cell(row: first, col: last) { color: red } }", TABLE));
        assertEquals(set("h3"), reds("styles { table-header(col: last) { color: red } }", TABLE));
    }
}
