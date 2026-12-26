package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.style.NTxStyleCandidate;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.renderer.dump.DumpDocumentRenderer;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/** DEBUG-02: the style inspection reports the winner's scope and kind plus the overridden candidates. */
class TestStyleInspection {
    @BeforeAll
    static void init() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static final String DECK = """
            styles {
                @base { color: red, width: 30px }
                @card(base) { color: blue }
                text { color: green, height: 5px }
            }
            page {
                group(name: "outer") {
                    group(name: "inner") {
                        text("Nested", class: card, name: "nested")
                        text("Own", class: card, name: "own", color: "#b45309")
                        text("Plain", name: "plain")
                    }
                }
            }
            """;

    private NTxNode node(NTxEngine engine, NTxNode root, String name) {
        if (name.equals(root.name())) {
            return root;
        }
        for (NTxNode child : root.children()) {
            NTxNode found = node(engine, child, name);
            if (found != null) {
                return found;
            }
        }
        return null;
    }

    private NTxEngine engine;
    private net.thevpc.ntexup.api.engine.NTxCompiledDocument doc;

    private NTxNode find(String name) {
        return node(engine, doc.pages().get(0).compiledPage(), name);
    }

    private void load() {
        engine = new DefaultNTxEngine();
        doc = engine.loadDocument(new ByteArrayInputStream(DECK.getBytes(StandardCharsets.UTF_8)));
    }

    @Test
    void nestedNodeReportsTheThemeRuleScopeAndWhatItOverrode() {
        load();
        List<NTxStyleCandidate> color = engine.computeStyleCandidates(find("plain")).get("color");
        assertNotNull(color);
        NTxStyleCandidate winner = color.get(0);
        assertTrue(winner.winner());
        assertEquals(NTxStyleCandidate.Kind.RULE, winner.kind());
        assertEquals("green", winner.property().getValue().asStringValue().get());
        assertNotNull(winner.rule());
        assertTrue(winner.rule().selector().toString().contains("text"), winner.rule().selector().toString());
        // declared in the document-level styles block, two groups above the text
        assertFalse(winner.scope().isEmpty());
        assertNotEquals("self", winner.scope());
        assertEquals(winner.magnitude().getDistance() > 0, true);
        for (NTxStyleCandidate other : color.subList(1, color.size())) {
            assertFalse(other.winner());
        }
    }

    @Test
    void inlineValueWinsAndTheClassIsListedAsOverridden() {
        load();
        List<NTxStyleCandidate> color = engine.computeStyleCandidates(find("own")).get("color");
        assertEquals(NTxStyleCandidate.Kind.INLINE, color.get(0).kind());
        assertEquals("self", color.get(0).scope());
        NTxStyleCandidate cls = color.stream().filter(c -> c.kind() == NTxStyleCandidate.Kind.CLASS)
                .findFirst().orElse(null);
        assertNotNull(cls, "the class declaration should be an overridden candidate: " + color.size());
        assertTrue(cls.rule().selector().toString().contains("@card"), cls.rule().selector().toString());
        assertEquals("blue", cls.property().getValue().asStringValue().get());
    }

    @Test
    void inheritedBaseClassIsAttributedToTheDeclaringClass() {
        load();
        List<NTxStyleCandidate> width = engine.computeStyleCandidates(find("nested")).get("width");
        assertEquals(NTxStyleCandidate.Kind.CLASS, width.get(0).kind());
        assertTrue(width.get(0).rule().selector().toString().contains("@base"),
                width.get(0).rule().selector().toString());
    }

    @Test
    void winnerMatchesTheValueTheRendererReads() {
        load();
        for (String name : new String[]{"nested", "own", "plain"}) {
            NTxNode n = find(name);
            engine.computeStyleCandidates(n).forEach((prop, list) -> {
                var computed = engine.computeProperty(n, prop).get();
                assertSame(computed, list.get(0).property(), name + "." + prop);
            });
        }
    }

    @Test
    void dumpListsOverriddenCandidatesWithScopeAndKind() {
        load();
        var cfg = new NTxDocumentStreamRendererConfig().setPageWidth(400).setPageHeight(300).setDpi(72);
        var dump = new DumpDocumentRenderer(engine, cfg);
        dump.setProperty(DumpDocumentRenderer.PROP_STYLES, true);
        String text = dump.renderDump(doc).toString();
        assertTrue(text.contains("overridden"), text);
        assertTrue(text.contains("scope"));
        assertTrue(text.contains("kind"));
        assertTrue(text.contains("@card"));
    }
}
