package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.renderer.image.ImageDocumentRenderer;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ARCH-01..09: nodes, zones, protocol links, traces, sequence, rules and topology render without warnings. */
class TestArchitectureDeck {
    @BeforeAll
    static void init() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static BufferedImage render(String page, List<String> warnings) {
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(page.getBytes(StandardCharsets.UTF_8)));
        var renderer = (ImageDocumentRenderer) engine.newImageRenderer().get();
        renderer.setStreamRendererConfig(new NTxDocumentStreamRendererConfig().setPageWidth(800).setPageHeight(500).setDpi(72)
                .setShowDate(false).setShowFileName(false).setShowPageNumber(false));
        if (warnings != null) {
            renderer.setLayoutIssueListener((p, i) -> warnings.add(i.text()));
        }
        try {
            return javax.imageio.ImageIO.read(new ByteArrayInputStream(renderer.renderImages(doc).get(0)));
        } catch (java.io.IOException e) {
            throw new java.io.UncheckedIOException(e);
        }
    }

    private static int colors(BufferedImage img) {
        Set<Integer> s = new HashSet<>();
        for (int y = 0; y < img.getHeight(); y += 2) {
            for (int x = 0; x < img.getWidth(); x += 2) {
                s.add(img.getRGB(x, y));
            }
        }
        return s.size();
    }

    private static final String GRAPH = "graph(position:(2,2), size:(96,60), graph-layout: orthogonal, direction: right, node-size:(18,28), layer-gap: 12) {"
            + " zone(name: \"dmz\", label: \"DMZ\", color: \"#d97706\")"
            + " node(kind: \"user\", name: \"pc\", label: \"PC\")"
            + " node(kind: \"firewall\", name: \"fw\", label: \"FW\", state: \"active\")"
            + " node(kind: \"server\", name: \"web\", label: \"Web\", zone: \"dmz\", then-state: \"down\", then-step: 2)"
            + " connector(from: \"pc\", to: \"fw\", protocol: \"https\", port: 443, bandwidth: \"1 Gbps\")"
            + " connector(from: \"fw\", to: \"web\", protocol: \"tcp\", port: 8080, bidirectional)"
            + " trace(\"req\", step: 1, color: \"#2563eb\") { hop(from: \"pc\", to: \"fw\", text: \"GET\") hop(from: \"fw\", to: \"web\", text: \"GET\", result: \"blocked\", reason: \"rule 9\") }"
            + " }";

    @Test
    void graphWithZonesLinksAndTracesRendersCleanAndRepeatably() {
        String deck = "page { " + GRAPH + " }";
        List<String> w = new ArrayList<>();
        BufferedImage a = render(deck, w);
        BufferedImage b = render(deck, null);
        assertTrue(colors(a) > colors(render("page { }", null)) + 20);
        assertArrayEquals(a.getRGB(0, 0, 800, 500, null, 0, 800), b.getRGB(0, 0, 800, 500, null, 0, 800));
        assertTrue(w.isEmpty(), w.toString());
    }

    @Test
    void protocolSugarChangesTheDrawingAndANodeStateChangesTheNode() {
        String plain = "page { graph(position:(2,2), size:(96,60), direction: right) { node(kind:\"server\", name:\"a\") node(kind:\"server\", name:\"b\") connector(from:\"a\", to:\"b\") } }";
        String proto = plain.replace("connector(from:\"a\", to:\"b\")", "connector(from:\"a\", to:\"b\", protocol:\"https\", port:443)");
        String down = plain.replace("node(kind:\"server\", name:\"b\")", "node(kind:\"server\", name:\"b\", state:\"down\")");
        int[] p = render(plain, null).getRGB(0, 0, 800, 500, null, 0, 800);
        assertFalse(java.util.Arrays.equals(p, render(proto, null).getRGB(0, 0, 800, 500, null, 0, 800)), "protocol labels and colours the link");
        assertFalse(java.util.Arrays.equals(p, render(down, null).getRGB(0, 0, 800, 500, null, 0, 800)), "state down changes the node");
    }

    @Test
    void sequenceRulesAndTopologyRenderWithoutWarnings() {
        String deck = "page { " + GRAPH
                + " sequence(of: \"req\", position:(2,65), size:(48,33))"
                + " rules(position:(52,65), size:(46,33), columns:[\"#\",\"Src\",\"Action\"], rows:[[1,\"lan\",\"allow\"],[9,\"any\",\"deny\"]], hits:[[2,1]]) }";
        List<String> w = new ArrayList<>();
        BufferedImage a = render(deck, w);
        assertTrue(w.isEmpty(), w.toString());
        BufferedImage onlyGraph = render("page { " + GRAPH + " }", null);
        assertFalse(java.util.Arrays.equals(a.getRGB(0, 0, 800, 500, null, 0, 800), onlyGraph.getRGB(0, 0, 800, 500, null, 0, 800)));
        List<String> w2 = new ArrayList<>();
        BufferedImage t = render("page { topology(\"client -> lb -> app1, app2 -> db\", position:(2,2), size:(96,90)) }", w2);
        assertTrue(w2.isEmpty(), w2.toString());
        assertTrue(colors(t) > colors(render("page { }", null)) + 20);
    }

    @Test
    void aPageVariableNamedLikeAnArgumentDoesNotRewriteTheCall() {
        // `rows` and `columns` are variables here and also argument names of rules(...)
        String table = "rules(position:(2,2), size:(96,60), columns:[\"#\",\"Src\"], rows:[[1,\"lan\"],[2,\"any\"]])";
        List<String> w = new ArrayList<>();
        BufferedImage with = render("rows = [[\"Ada\", 1]]\ncolumns = 3\npage { " + table + " }", w);
        assertTrue(w.isEmpty(), w.toString());
        BufferedImage without = render("page { " + table + " }", null);
        assertTrue(java.util.Arrays.equals(with.getRGB(0, 0, 800, 500, null, 0, 800), without.getRGB(0, 0, 800, 500, null, 0, 800)), "the variables change nothing");
    }

    @Test
    void badgeSizeFactorChangesTheNodeAndLongTextStillFitsWithoutWarnings() {
        String base = "page { graph(position:(2,2), size:(40,40), node-size:(30,30)) { node(kind:\"vm\", name:\"t\", label:\"Test\", sublabel:\"Linux Ubuntu 26 - 1T SSD\", badge:\"48 Go - 12 vCore - 1T SSD\"%s) } }";
        List<String> w = new ArrayList<>();
        int[] normal = render(String.format(base, ""), w).getRGB(0, 0, 800, 500, null, 0, 800);
        int[] small = render(String.format(base, ", badge-size:0.5"), null).getRGB(0, 0, 800, 500, null, 0, 800);
        assertFalse(java.util.Arrays.equals(normal, small), "badge-size changes the drawing");
        assertTrue(w.isEmpty(), w.toString());
    }
}
