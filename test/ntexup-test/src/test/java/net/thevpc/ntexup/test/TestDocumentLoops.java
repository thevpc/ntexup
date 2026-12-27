package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * ENGINE-01: a loop or a call at document level that generates pages. Each generated page sees the variables of its
 * own iteration; a loop of plain components is still one page.
 */
class TestDocumentLoops {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static void collect(NTxNode n, String type, List<NTxNode> out) {
        if (type.equals(n.type())) {
            out.add(n);
        }
        for (NTxNode c : n.children()) {
            collect(c, type, out);
        }
    }

    private static List<List<String>> textsPerPage(String source) {
        NTxEngine e = new DefaultNTxEngine();
        var doc = e.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        List<List<String>> pages = new ArrayList<>();
        for (int i = 0; i < doc.pages().size(); i++) {
            e.renderImage(doc.page(i).get(), new NTxNodeRendererConfig(400, 300).withPrint(true));
            List<NTxNode> texts = new ArrayList<>();
            collect(doc.pages().get(i).compiledPage(), "text", texts);
            pages.add(texts.stream().map(t -> t.getPropertyValue("value").map(x -> x.asStringValue().orElse("?")).orElse("?")).toList());
        }
        return pages;
    }

    @Test
    void aLoopOfPagesGivesEachPageItsOwnVariable() {
        assertEquals(List.of(List.of("1"), List.of("2"), List.of("3")),
                textsPerPage("for (k: [1 -> 3]) { page { text(\"${k}\") } }"));
    }

    @Test
    void aDefineCalledInALoopReceivesTheLoopVariable() {
        assertEquals(List.of(List.of("7"), List.of("8")),
                textsPerPage("@define tp(n) { page { text(\"${n}\") } }\nfor (k: [7, 8]) { tp(k) }"));
    }

    @Test
    void aDefineCalledWithALiteralOrATopLevelVariableStillWorks() {
        assertEquals(List.of(List.of("5"), List.of("9")),
                textsPerPage("@define tp(n) { page { text(\"${n}\") } }\nv = 9\ntp(5)\ntp(v)"));
    }

    @Test
    void aLoopOverChunksWritesOneTablePagePerChunkWithTheHeaderRepeated() {
        String deck = "rows = [[\"a\",\"1\"],[\"b\",\"2\"],[\"c\",\"3\"],[\"d\",\"4\"],[\"e\",\"5\"]]\n"
                + "for (part: chunks(rows, 2)) { page { table(header-data: [\"N\", \"V\"], data: part) } }";
        NTxEngine e = new DefaultNTxEngine();
        var doc = e.loadDocument(new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        assertEquals(3, doc.pages().size(), "five rows, two per page");
        int[] bodyRows = {2, 2, 1};
        for (int i = 0; i < 3; i++) {
            e.renderImage(doc.page(i).get(), new NTxNodeRendererConfig(400, 300).withPrint(true));
            List<NTxNode> tables = new ArrayList<>();
            collect(doc.pages().get(i).compiledPage(), "table", tables);
            assertEquals(1, tables.size());
            List<NTxNode> rows = tables.get(0).children();
            assertEquals(1 + bodyRows[i], rows.size(), "page " + (i + 1) + ": header plus its body rows");
            assertEquals("header", rows.get(0).getPropertyValue("section").map(x -> x.asStringValue().orElse("")).orElse(""));
        }
    }

    @Test
    void aDocumentLevelLoopOfComponentsGivesOnePagePerIterationAndLosesNone() {
        // each iteration has its own variables, so each gets its own page; before, the middle iteration vanished
        assertEquals(List.of(List.of("x1"), List.of("x2"), List.of("x3")), textsPerPage("for (i: [1 -> 3]) { text(\"x${i}\") }"));
    }

    @Test
    void loopsBetweenOrdinaryPagesKeepTheOrder() {
        assertEquals(List.of(List.of("first"), List.of("a"), List.of("b"), List.of("last")),
                textsPerPage("page { text(\"first\") }\nfor (k: [\"a\", \"b\"]) { page { text(\"${k}\") } }\npage { text(\"last\") }"));
    }
}
