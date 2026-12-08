package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.engine.NTxCompiledPage;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementReader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * {@code --var-NAME=VALUE} (engine {@code setInitialVar}) acts as if the document
 * began with {@code NAME = VALUE}: the document's own {@code NAME = ...} replaces it,
 * {@code NAME := ...} keeps it, and an unassigned NAME sees it. See {@code initial-vars.ntx}.
 */
public class TestInitialVars {

    @BeforeAll
    static void init() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    @Test
    public void withoutInitialVarsTheDocumentValuesApply() {
        NTxEngine e = new DefaultNTxEngine();
        NTxCompiledPage p = load(e).page(0).get();
        assertSizeIsMm(exactlyOne(p.compiledPage(), "rectangle"), 15, 6);
        assertEquals(0, allOfType(p.compiledPage(), "circle").size(), "z is undefined: no circle");
    }

    @Test
    public void assignReplacesTheInitialValueAndAssignDefaultKeepsIt() {
        NTxEngine e = new DefaultNTxEngine();
        e.setInitialVar("w", tson("20mm"));   // document: w = 14mm, then w = 15mm
        e.setInitialVar("h", tson("9mm"));    // document: h := 6mm
        NTxCompiledPage p = load(e).page(0).get();
        assertSizeIsMm(exactlyOne(p.compiledPage(), "rectangle"), 15, 9);
    }

    @Test
    public void initialVarDefinesAVariableTheDocumentNeverAssigns() {
        NTxEngine e = new DefaultNTxEngine();
        e.setInitialVar("z", tson("5mm"));
        NTxCompiledPage p = load(e).page(0).get();
        assertSizeIsMm(exactlyOne(p.compiledPage(), "circle"), 5, 5);
        assertSizeIsMm(exactlyOne(p.compiledPage(), "rectangle"), 15, 6);
    }

    private static NElement tson(String s) {
        NElement e = NElementReader.ofTson().read(s);
        if (e.isFragment()) {
            e = e.asFragment().get().children().get(0);
        }
        return e;
    }

    private static NTxCompiledDocument load(NTxEngine e) {
        try (InputStream in = TestInitialVars.class.getResourceAsStream("/initial-vars.ntx")) {
            assertNotNull(in);
            NTxCompiledDocument d = e.loadDocument(in);
            assertEquals(1, d.pages().size());
            return d;
        } catch (IOException ex) {
            throw new UncheckedIOException(ex);
        }
    }

    private static void assertSizeIsMm(NTxNode node, double... expected) {
        NElement size = node.getProperty("size").get().getValue();
        assertTrue(size.isTuple(), "size should be a tuple, got: " + size);
        List<NElement> params = size.asTuple().get().params();
        assertEquals(expected.length, params.size(), "unexpected size arity: " + size);
        for (int i = 0; i < expected.length; i++) {
            assertEquals(expected[i], params.get(i).asDoubleValue().get(), 1e-9, "size " + size);
            assertTrue(params.get(i).toString().endsWith("mm"), "unit lost: " + size);
        }
    }

    private static NTxNode exactlyOne(NTxNode root, String type) {
        List<NTxNode> all = allOfType(root, type);
        assertEquals(1, all.size(), "expected exactly one '" + type + "', got " + all.size());
        return all.get(0);
    }

    private static List<NTxNode> allOfType(NTxNode node, String type) {
        List<NTxNode> found = new ArrayList<>();
        collect(node, type, found);
        return found;
    }

    private static void collect(NTxNode node, String type, List<NTxNode> found) {
        if (type.equals(node.type())) {
            found.add(node);
        }
        for (NTxNode child : node.children()) {
            collect(child, type, found);
        }
    }
}
