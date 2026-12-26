package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.log.NTxLogger;
import net.thevpc.ntexup.api.log.NTxMsg;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.text.NMsg;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TABLE-05: how a table turns its inputs into rows, and what it does with inputs that do not fit. A table is
 * summarised as {@code cols=N} then one group per row: section letter (H, B, F), then {@code value@column}
 * with {@code cN} / {@code rN} for spans and a dot for an empty or component cell.
 */
class TestTableInputs {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static class Logs implements NTxLogger {
        final List<String> messages = new ArrayList<>();

        @Override
        public void log(NTxMsg msg) {
            messages.add(String.valueOf(msg.message()));
        }

        @Override
        public void log(NMsg message) {
            messages.add(String.valueOf(message));
        }

        @Override
        public void log(NMsg message, NTxSource source) {
            messages.add(String.valueOf(message));
        }

        boolean has(String text) {
            return messages.stream().anyMatch(m -> m.contains(text));
        }
    }

    private static NTxNode table(NTxNode n) {
        if ("table".equals(n.type())) {
            return n;
        }
        for (NTxNode c : n.children()) {
            NTxNode f = table(c);
            if (f != null) {
                return f;
            }
        }
        return null;
    }

    private static String shape(NTxNode t) {
        StringBuilder sb = new StringBuilder("cols=" + t.getPropertyValue("columns").map(Object::toString).orElse("?"));
        for (NTxNode r : t.children()) {
            sb.append(' ').append(r.getPropertyValue("section").map(x -> x.asStringValue().orElse("?").substring(0, 1).toUpperCase()).orElse("?")).append('[');
            List<String> cells = new ArrayList<>();
            for (NTxNode c : r.children()) {
                String v = c.getPropertyValue("value").map(x -> x.asStringValue().orElse("")).orElse("·");
                String cs = c.getPropertyValue("colspan", "col-span").map(x -> "c" + x).orElse("");
                String rs = c.getPropertyValue("rowspan", "row-span").map(x -> "r" + x).orElse("");
                cells.add(v + "@" + c.getPropertyValue("col-index").map(Object::toString).orElse("?") + cs + rs);
            }
            sb.append(String.join(" ", cells)).append(']');
        }
        return sb.toString();
    }

    private static String shape(Logs logs, String props) {
        NTxEngine e = new DefaultNTxEngine();
        e.addLog(logs);
        String d = "page(size: (400px, 200px)) { table(" + props + ") }";
        var doc = e.loadDocument(new ByteArrayInputStream(d.getBytes(StandardCharsets.UTF_8)));
        e.renderImage(doc.page(0).get(), new NTxNodeRendererConfig(400, 200).withPrint(true));
        NTxNode t = table(doc.pages().get(0).compiledPage());
        assertNotNull(t, "table node");
        return shape(t);
    }

    private static String shape(String props) {
        return shape(new Logs(), props);
    }

    private static final String GRID_2X2 = "cols=2 H[H1@1 H2@2] B[a@1 b@2] B[c@1 d@2]";

    @Test
    void flatAndNestedHeaderAndDataGiveTheSameTableInEveryCombination() {
        assertEquals(GRID_2X2, shape("header-data: [\"H1\", \"H2\"], data: [\"a\", \"b\", \"c\", \"d\"]"));
        assertEquals(GRID_2X2, shape("header-data: [\"H1\", \"H2\"], data: [[\"a\", \"b\"], [\"c\", \"d\"]]"));
        assertEquals(GRID_2X2, shape("header-data: [[\"H1\", \"H2\"]], data: [\"a\", \"b\", \"c\", \"d\"]"));
        assertEquals(GRID_2X2, shape("header-data: [[\"H1\", \"H2\"]], data: [[\"a\", \"b\"], [\"c\", \"d\"]]"));
    }

    @Test
    void anIncompleteLastRowIsPaddedWithEmptyCells() {
        assertEquals("cols=3 H[H1@1 H2@2 H3@3] B[a@1 b@2 c@3] B[d@1 ·@2 ·@3]",
                shape("header-data: [\"H1\", \"H2\", \"H3\"], data: [\"a\", \"b\", \"c\", \"d\"]"));
        assertEquals("cols=3 B[a@1 b@2 c@3] B[d@1 ·@2 ·@3] B[e@1 f@2 ·@3]",
                shape("data: [[\"a\", \"b\", \"c\"], [\"d\"], [\"e\", \"f\"]]"), "nested rows of different lengths are padded to the widest");
    }

    @Test
    void aLargerColumnsValueWidensTheTableAndASmallerOneWarnsAndIsRaised() {
        assertEquals("cols=4 H[H1@1 H2@2 ·@3 ·@4] B[a@1 b@2 c@3 ·@4]",
                shape("columns: 4, header-data: [\"H1\", \"H2\"], data: [\"a\", \"b\", \"c\"]"));
        Logs logs = new Logs();
        assertEquals("cols=2 B[a@1 b@2] B[c@1 ·@2]", shape(logs, "columns: 1, data: [[\"a\", \"b\"], [\"c\"]]"));
        assertTrue(logs.has("columns: 1 is smaller than its widest row (2)"), logs.messages.toString());
        Logs none = new Logs();
        shape(none, "columns: 2, data: [[\"a\", \"b\"]]");
        assertTrue(!none.has("smaller than its widest row"));
    }

    @Test
    void aMultiRowHeaderKeepsItsSpansAndAHeaderCellCanReachIntoTheBody() {
        String shape = shape("header-data: [[text(\"Top\", colspan: 2), \"X\"], [\"A\", \"B\", text(\"C\", rowspan: 2)]], data: [[\"1\", \"2\", \"3\"]]");
        // the C cell (rowspan 2) covers column 3 of the first body row, so that row's third value moves to column 4
        assertEquals("cols=4 H[·@1c2 X@3 ·@4] H[A@1 B@2 ·@3r2 ·@4] B[1@1 2@2 3@4]", shape);
    }

    @Test
    void aSpanWiderThanTheTableIsClampedInFlatDataAndWidensTheTableInNestedRows() {
        assertEquals("cols=2 B[·@1c2] B[x@1 ·@2]", shape("columns: 2, data: [text(\"wide\", colspan: 5), \"x\"]"));
        assertEquals("cols=5 B[·@1c5]", shape("columns: 2, data: [[text(\"wide\", colspan: 5)]]"));
    }

    @Test
    void aRowSpanPastTheLastRowAddsEmptyRows() {
        assertEquals("cols=2 B[·@1r3 b@2] B[·@2] B[·@2]", shape("columns: 2, data: [[text(\"tall\", rowspan: 3), \"b\"]]"));
    }

    @Test
    void emptyInputsRenderWithoutErrorsAndKeepOnlyWhatWasGiven() {
        assertEquals("cols=2 H[H1@1 H2@2]", shape("header-data: [\"H1\", \"H2\"]"));
        assertEquals("cols=2 H[H1@1 H2@2]", shape("header-data: [\"H1\", \"H2\"], data: []"));
        assertEquals("cols=2", shape("columns: 2"));
        assertEquals("cols=1", shape(""));
    }

    @Test
    void aFlatFooterIsOneFooterRowLikeAFlatHeader() {
        assertEquals("cols=2 H[H1@1 H2@2] B[a@1 b@2] F[f1@1 f2@2]",
                shape("header-data: [\"H1\", \"H2\"], data: [\"a\", \"b\"], footer-data: [\"f1\", \"f2\"]"));
        assertEquals("cols=2 H[H1@1 H2@2] B[a@1 b@2] F[f1@1 f2@2]",
                shape("header-data: [\"H1\", \"H2\"], data: [\"a\", \"b\"], footer-data: [[\"f1\", \"f2\"]]"));
        assertEquals("cols=3 H[H1@1 H2@2 ·@3] B[a@1 b@2 ·@3] F[f1@1 f2@2 f3@3]",
                shape("header-data: [\"H1\", \"H2\"], data: [\"a\", \"b\"], footer-data: [\"f1\", \"f2\", \"f3\"]"),
                "a footer wider than the table widens it");
    }

    @Test
    void aLooseValueAmongNestedRowsBecomesAOneCellRowWithAWarning() {
        Logs logs = new Logs();
        assertEquals("cols=2 B[a@1 b@2] B[loose@1 ·@2]", shape(logs, "columns: 2, data: [[\"a\", \"b\"], \"loose\"]"));
        assertTrue(logs.has("mixes rows and single values"), logs.messages.toString());
    }

    @Test
    void anInputThatIsNotAnArrayIsIgnoredWithAWarning() {
        Logs logs = new Logs();
        assertEquals("cols=2 H[H1@1 H2@2]", shape(logs, "header-data: [\"H1\", \"H2\"], data: \"abc\""));
        assertTrue(logs.has("table data must be an array"), logs.messages.toString());
    }

    @Test
    void numbersBooleansAndNullBecomeText() {
        assertEquals("cols=3 B[1@1 2.5@2 @3] B[true@1 ·@2 ·@3]", shape("columns: 3, data: [1, 2.5, null, true]"));
    }

    @Test
    void renderingAndReloadingTheSameSourceNeverAddsOrLosesRows() {
        String d = "page(size: (400px, 200px)) { table(header-data: [\"H1\", \"H2\"], data: [\"a\", \"b\", \"c\", \"d\"], footer-data: [\"f\", \"g\"]) }";
        NTxEngine e = new DefaultNTxEngine();
        var doc = e.loadDocument(new ByteArrayInputStream(d.getBytes(StandardCharsets.UTF_8)));
        String first = null;
        for (int i = 0; i < 3; i++) {
            e.renderImage(doc.page(0).get(), new NTxNodeRendererConfig(400, 200).withPrint(true));
            String s = shape(table(doc.pages().get(0).compiledPage()));
            if (first == null) {
                first = s;
            }
            assertEquals(first, s, "render " + i);
        }
        assertEquals("cols=2 H[H1@1 H2@2] B[a@1 b@2] B[c@1 d@2] F[f@1 g@2]", first);
        var again = new DefaultNTxEngine().loadDocument(new ByteArrayInputStream(d.getBytes(StandardCharsets.UTF_8)));
        assertEquals(first, shape(table(again.pages().get(0).compiledPage())));
    }

    @Test
    void aReusedDefinitionGivesEachTableItsOwnRows() {
        String d = "@define grid2(h) { table(header-data: [h, \"x\"], data: [\"a\", \"b\"]) }\n"
                + "page(size: (400px, 200px)) { col { grid2(\"one\") grid2(\"two\") } }";
        NTxEngine e = new DefaultNTxEngine();
        var doc = e.loadDocument(new ByteArrayInputStream(d.getBytes(StandardCharsets.UTF_8)));
        e.renderImage(doc.page(0).get(), new NTxNodeRendererConfig(400, 200).withPrint(true));
        List<NTxNode> tables = new ArrayList<>();
        collect(doc.pages().get(0).compiledPage(), tables);
        assertEquals(2, tables.size());
        assertEquals("cols=2 H[one@1 x@2] B[a@1 b@2]", shape(tables.get(0)));
        assertEquals("cols=2 H[two@1 x@2] B[a@1 b@2]", shape(tables.get(1)));
    }

    private static void collect(NTxNode n, List<NTxNode> out) {
        if ("table".equals(n.type())) {
            out.add(n);
            return;
        }
        for (NTxNode c : n.children()) {
            collect(c, out);
        }
    }
}
