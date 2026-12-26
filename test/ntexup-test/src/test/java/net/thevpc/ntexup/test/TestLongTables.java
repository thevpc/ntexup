package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.log.NTxLogger;
import net.thevpc.ntexup.api.log.NTxMsg;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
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
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * TABLE-06: what a table that is longer than its page does. Tables never split on their own; the author pages them
 * with {@code chunks} and {@code flatten}, which repeats the header and keeps row groups together by construction,
 * and {@code --check-layout} reports whatever still does not fit. Pages here are 600 x 400 px (about 18 rows).
 */
class TestLongTables {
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
    }

    private static String rows(int n) {
        StringBuilder sb = new StringBuilder("rows = [");
        for (int i = 1; i <= n; i++) {
            sb.append(i > 1 ? ", " : "").append("[\"r").append(i).append("\", \"v").append(i).append("\"]");
        }
        return sb.append("]\n").toString();
    }

    private static List<String> layoutWarnings(String source) {
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        var renderer = (net.thevpc.ntexup.engine.renderer.image.ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig()
                .setPageWidth(600).setPageHeight(400).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false));
        var warnings = new ArrayList<String>();
        renderer.setLayoutWarningListener((page, w) -> warnings.add("page " + page + " " + w));
        renderer.renderImages(doc);
        return warnings;
    }

    private static List<NTxNode> tables(NTxNode n, List<NTxNode> out) {
        if ("table".equals(n.type())) {
            out.add(n);
            return out;
        }
        for (NTxNode c : n.children()) {
            tables(c, out);
        }
        return out;
    }

    private static List<List<String>> bodyColumn1(NTxNode table) {
        List<List<String>> rows = new ArrayList<>();
        for (NTxNode r : table.children()) {
            List<String> cells = new ArrayList<>();
            String section = r.getPropertyValue("section").map(x -> x.asStringValue().orElse("")).orElse("");
            cells.add(section);
            for (NTxNode c : r.children()) {
                cells.add(c.getPropertyValue("value").map(x -> x.asStringValue().orElse("")).orElse("·"));
            }
            rows.add(cells);
        }
        return rows;
    }

    private static List<NTxNode> pageTables(String source) {
        NTxEngine e = new DefaultNTxEngine();
        var doc = e.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        List<NTxNode> out = new ArrayList<>();
        for (int i = 0; i < doc.pages().size(); i++) {
            e.renderImage(doc.page(i).get(), new NTxNodeRendererConfig(600, 400).withPrint(true));
            tables(doc.pages().get(i).compiledPage(), out);
        }
        return out;
    }

    @Test
    void aTableLongerThanItsPageIsNotSplitAndTheLayoutCheckReportsIt() {
        var warnings = layoutWarnings(rows(30) + "page { table(header-data: [\"H1\", \"H2\"], data: rows, footer-data: [\"f1\", \"f2\"]) }");
        assertTrue(warnings.stream().anyMatch(w -> w.contains("page 1 table crosses page edge")), warnings.toString());
        assertTrue(warnings.stream().anyMatch(w -> w.contains("'r30' crosses page edge")), "rows past the edge are reported one by one");
    }

    @Test
    void chunksPagesATableAndEveryPageRepeatsTheHeader() {
        String deck = rows(25) + "parts = chunks(rows, 10)\n"
                + "page { table(header-data: [\"H1\", \"H2\"], data: parts[0]) }\n"
                + "page { table(header-data: [\"H1\", \"H2\"], data: parts[1]) }\n"
                + "page { table(header-data: [\"H1\", \"H2\"], data: parts[2]) }";
        var tables = pageTables(deck);
        assertEquals(3, tables.size());
        int[] expectedBody = {10, 10, 5};
        for (int i = 0; i < 3; i++) {
            var shape = bodyColumn1(tables.get(i));
            assertEquals(List.of("header", "H1", "H2"), shape.get(0), "page " + (i + 1) + " header");
            assertEquals(1 + expectedBody[i], shape.size(), "page " + (i + 1) + " rows");
        }
        assertEquals("r1", bodyColumn1(tables.get(0)).get(1).get(1));
        assertEquals("r11", bodyColumn1(tables.get(1)).get(1).get(1));
        assertEquals("r25", bodyColumn1(tables.get(2)).get(5).get(1));
        assertTrue(layoutWarnings(deck).isEmpty(), layoutWarnings(deck).toString());
    }

    @Test
    void chunkingGroupsInsteadOfRowsKeepsEveryGroupOnOnePage() {
        // three groups of three rows; the first cell of each group spans its three rows
        StringBuilder g = new StringBuilder("groups = [");
        for (int k = 1; k <= 3; k++) {
            g.append(k > 1 ? ", " : "").append("[[text(\"G").append(k).append("\", rowspan: 3), \"a").append(k).append("\"], [\"b").append(k).append("\"], [\"c").append(k).append("\"]]");
        }
        g.append("]\n");
        String deck = g + "parts = chunks(groups, 2)\n"
                + "page { table(header-data: [\"Group\", \"Item\"], data: flatten(parts[0])) }\n"
                + "page { table(header-data: [\"Group\", \"Item\"], data: flatten(parts[1])) }";
        var tables = pageTables(deck);
        assertEquals(2, tables.size(), "three groups, two per page");
        // page 1 holds groups 1 and 2 (6 body rows), page 2 holds group 3 (3 body rows); no span crosses a page
        assertEquals(1 + 6, tables.get(0).children().size());
        assertEquals(1 + 3, tables.get(1).children().size());
        for (NTxNode t : tables) {
            int rows = t.children().size();
            for (int r = 0; r < rows; r++) {
                for (NTxNode c : t.children().get(r).children()) {
                    int span = c.getPropertyValue("rowspan", "row-span").map(x -> x.asIntValue().orElse(1)).orElse(1);
                    assertTrue(r + span <= rows, "a rowspan of " + span + " at row " + r + " leaves a table of " + rows + " rows");
                }
            }
        }
    }

    @Test
    void aSingleRowTallerThanThePageStaysInOnePieceAndIsReported() {
        String tall = "text(\"" + "word ".repeat(400) + "\", text-wrap: wrap, name: \"tall\")";
        var warnings = layoutWarnings("page { table(header-data: [\"H1\", \"H2\"], data: [[" + tall + ", \"x\"]], columns-weight: [1, 1]) }");
        assertTrue(warnings.stream().anyMatch(w -> w.contains("page 1") && w.contains("crosses page edge")), warnings.toString());
        // it is one table row on one page: nothing is split or repeated
        var tables = pageTables("page { table(header-data: [\"H1\", \"H2\"], data: [[" + tall + ", \"x\"]]) }");
        assertEquals(1, tables.size());
        assertEquals(2, tables.get(0).children().size(), "header and the one row");
    }

    @Test
    void aRowThatNeedsItsOwnPageGetsOneWithAChunkSizeOfOne() {
        String tall = "text(\"" + "word ".repeat(400) + "\", text-wrap: wrap)";
        String deck = "rows = [[\"a\", \"1\"], [" + tall + ", \"2\"], [\"c\", \"3\"]]\n"
                + "parts = chunks(rows, 1)\n"
                + "page { table(header-data: [\"H1\", \"H2\"], data: parts[0]) }\n"
                + "page { table(header-data: [\"H1\", \"H2\"], data: parts[1]) }\n"
                + "page { table(header-data: [\"H1\", \"H2\"], data: parts[2]) }";
        var tables = pageTables(deck);
        assertEquals(3, tables.size());
        for (NTxNode t : tables) {
            assertEquals(2, t.children().size(), "each page: header and its single row");
        }
    }

    @Test
    void chunksAndFlattenHandleEdgeCases() {
        // an empty array has no chunks; a short array is one chunk; flatten joins one level of groups
        var t = pageTables("parts = chunks([[\"a\", \"b\"]], 5)\npage { table(data: parts[0]) }");
        assertEquals(1, t.get(0).children().size());
        var flat = pageTables("page { table(data: flatten([[[\"a\", \"b\"]], [[\"c\", \"d\"], [\"e\", \"f\"]]])) }");
        assertEquals(3, flat.get(0).children().size(), "flatten joins the groups: three rows");
        var items = pageTables("page { table(columns: 2, data: flatten([\"a\", \"b\", [\"c\", \"d\"]])) }");
        assertEquals(2, items.get(0).children().size(), "items that are not arrays are kept: a b c d in two rows");
    }

    @Test
    void aBadChunkSizeIsReportedAndYieldsNoPages() {
        NTxEngine e = new DefaultNTxEngine();
        Logs logs = new Logs();
        e.addLog(logs);
        var doc = e.loadDocument(new ByteArrayInputStream("parts = chunks([1, 2, 3], 0)\npage { text(\"x\") }".getBytes(StandardCharsets.UTF_8)));
        doc.page(0).get();
        assertTrue(logs.messages.stream().anyMatch(m -> m.contains("chunks() expects a chunk size of at least 1")), logs.messages.toString());
    }
}
