package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TestCascadeScopeSemantics {

    @BeforeAll
    static void initializeNuts() {
        Nuts.require();
    }

    @Test
    void loopExpandsNodesInItsChildScope() {
        NTxEngine engine = new DefaultNTxEngine();
        String source = "page{\n"
                + "  for(i:[1,2]){\n"
                + "    rectangle(name:\"loop-item\", size:(10,10))\n"
                + "    if(i>1){\n"
                + "      text(\"nested\")\n"
                + "    }\n"
                + "  }\n"
                + "}\n";
        NTxCompiledDocument document = engine.loadDocument(new ByteArrayInputStream(
                source.getBytes(StandardCharsets.UTF_8)));

        NTxNode root = document.page(0).get().compiledPage();
        assertEquals(2, nodesOfType(root, "rectangle").size(), root.toString());
        assertEquals(1, nodesOfType(root, "text").size(), root.toString());
    }

    /**
     * A wrapper component forwarding its own 'title' to an inner component whose
     * parameter is also 'title' (the hint-* / callout pattern of the bundled
     * themes): the argument must be evaluated against the caller's 'title', not
     * against the inner component's default.
     */
    @Test
    void callArgumentReadsCallerVariableShadowedByCalleeParameter() {
        NTxEngine engine = new DefaultNTxEngine();
        String source = "@define inner(title:\"\"){\n"
                + "  rectangle(name:either(\"${title}\", \"inner-default\"), size:(10,10))\n"
                + "}\n"
                + "@define outer(title){\n"
                + "  inner(title:either(\"${title}\", \"outer-default\"))\n"
                + "}\n"
                + "page{\n"
                + "  outer(\"positional\")\n"
                + "  outer(title:\"named\")\n"
                + "  outer()\n"
                + "}\n";
        NTxCompiledDocument document = engine.loadDocument(new ByteArrayInputStream(
                source.getBytes(StandardCharsets.UTF_8)));

        NTxNode root = document.page(0).get().compiledPage();
        List<String> names = new ArrayList<>();
        for (NTxNode r : nodesOfType(root, "rectangle")) {
            names.add(r.name());
        }
        assertEquals(List.of("positional", "named", "outer-default"), names, root.toString());
    }

    private static List<NTxNode> nodesOfType(NTxNode root, String type) {
        List<NTxNode> result = new ArrayList<>();
        collect(root, type, result);
        return result;
    }

    private static void collect(NTxNode node, String type, List<NTxNode> result) {
        if (type.equals(node.type())) {
            result.add(node);
        }
        for (NTxNode child : node.children()) {
            collect(child, type, result);
        }
    }
}
