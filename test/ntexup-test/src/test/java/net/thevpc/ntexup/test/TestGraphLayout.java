package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.log.NTxLogger;
import net.thevpc.ntexup.api.log.NTxMsg;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.renderer.dump.DumpDocumentRenderer;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.extension.shapes2d.graph.NTxGraphLayout;
import net.thevpc.ntexup.extension.shapes2d.graph.NTxGraphLayout.Direction;
import net.thevpc.ntexup.extension.shapes2d.graph.NTxGraphLayout.Mode;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.text.NMsg;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** GRAPH-01: automatic graph layout (algorithms) and the {@code graph} node (rendering). */
class TestGraphLayout {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    // ---- sample graphs: n, from[], to[] ----
    private static final int[][] TREE = {{7}, {0, 0, 1, 1, 2, 2}, {1, 2, 3, 4, 5, 6}};
    private static final int[][] DIAMOND = {{4}, {0, 0, 1, 2}, {1, 2, 3, 3}};
    private static final int[][] CYCLE = {{3}, {0, 1, 2}, {1, 2, 0}};
    private static final int[][] TWO_CYCLES = {{6}, {0, 1, 2, 2, 3, 4, 5, 1}, {1, 2, 0, 3, 4, 5, 3, 5}};
    private static final int[][] SELF_LOOP = {{3}, {0, 1, 1}, {1, 1, 2}};
    private static final int[][] DISCONNECTED = {{5}, {0, 2}, {1, 3}};
    private static final int[][] WIDE = {{12}, {0, 0, 0, 0, 0, 0, 0, 0, 0, 0, 0}, {1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11}};
    private static final int[][][] ALL = {TREE, DIAMOND, CYCLE, TWO_CYCLES, SELF_LOOP, DISCONNECTED, WIDE, {{1}, {}, {}}, {{0}, {}, {}}};

    private static NTxGraphLayout.Result run(int[][] g, Mode m, Direction d) {
        NTxGraphLayout.Result r = NTxGraphLayout.layout(g[0][0], g[1], g[2], m, d, 16, 10, 6, 10);
        r.fit(100, 2);
        return r;
    }

    private static void assertNoOverlap(NTxGraphLayout.Result r, String what) {
        double s = r.nodeW; // after fit the node size is scaled; recompute from spacing below
        for (int i = 0; i < r.x.length; i++) {
            for (int j = i + 1; j < r.x.length; j++) {
                boolean apartX = Math.abs(r.x[i] - r.x[j]) >= scaledW(r) - 1e-6;
                boolean apartY = Math.abs(r.y[i] - r.y[j]) >= scaledH(r) - 1e-6;
                assertTrue(apartX || apartY, what + ": vertices " + i + " and " + j + " overlap");
            }
        }
    }

    private static double scaledW(NTxGraphLayout.Result r) {
        return r.nodeW * r.scale;
    }

    private static double scaledH(NTxGraphLayout.Result r) {
        return r.nodeH * r.scale;
    }

    @Test
    void noVerticesOverlapInAnyModeOrDirection() {
        for (int[][] g : ALL) {
            for (Mode m : Mode.values()) {
                for (Direction d : Direction.values()) {
                    assertNoOverlap(run(g, m, d), m + "/" + d + "/" + g[0][0] + " vertices");
                }
            }
        }
    }

    @Test
    void everythingStaysInsideTheBox() {
        for (int[][] g : ALL) {
            for (Mode m : Mode.values()) {
                NTxGraphLayout.Result r = run(g, m, Direction.DOWN);
                for (int i = 0; i < r.x.length; i++) {
                    assertTrue(r.x[i] - scaledW(r) / 2 >= -1e-6 && r.x[i] + scaledW(r) / 2 <= 100 + 1e-6, m + " x " + r.x[i]);
                    assertTrue(r.y[i] - scaledH(r) / 2 >= -1e-6 && r.y[i] + scaledH(r) / 2 <= 100 + 1e-6, m + " y " + r.y[i]);
                }
            }
        }
    }

    @Test
    void cyclicGraphsTerminateWithADeterministicLayout() {
        for (int[][] g : new int[][][]{CYCLE, TWO_CYCLES, SELF_LOOP}) {
            for (Mode m : Mode.values()) {
                NTxGraphLayout.Result a = run(g, m, Direction.DOWN);
                NTxGraphLayout.Result b = run(g, m, Direction.DOWN);
                assertArrayEquals(a.x, b.x, 0);
                assertArrayEquals(a.y, b.y, 0);
            }
        }
        // a 3-cycle still gets three distinct layers in the hierarchical mode (the back edge is ignored)
        NTxGraphLayout.Result r = run(CYCLE, Mode.HIERARCHICAL, Direction.DOWN);
        assertTrue(r.y[0] < r.y[1] && r.y[1] < r.y[2], Arrays.toString(r.y));
    }

    @Test
    void edgesPointAlongTheDirection() {
        for (Mode m : new Mode[]{Mode.HIERARCHICAL, Mode.ORTHOGONAL}) {
            NTxGraphLayout.Result down = run(DIAMOND, m, Direction.DOWN);
            NTxGraphLayout.Result up = run(DIAMOND, m, Direction.UP);
            NTxGraphLayout.Result right = run(DIAMOND, m, Direction.RIGHT);
            NTxGraphLayout.Result left = run(DIAMOND, m, Direction.LEFT);
            assertTrue(down.y[0] < down.y[1] && down.y[1] < down.y[3]);
            assertTrue(up.y[0] > up.y[1] && up.y[1] > up.y[3]);
            assertTrue(right.x[0] < right.x[1] && right.x[1] < right.x[3]);
            assertTrue(left.x[0] > left.x[1] && left.x[1] > left.x[3]);
        }
    }

    @Test
    void siblingsKeepDeclarationOrderAndTheParentIsCentred() {
        NTxGraphLayout.Result r = run(TREE, Mode.HIERARCHICAL, Direction.DOWN);
        assertTrue(r.x[1] < r.x[2]);
        assertTrue(r.x[3] < r.x[4] && r.x[4] < r.x[5] && r.x[5] < r.x[6]);
        assertEquals(50, r.x[0], 1e-6);
    }

    @Test
    void orthogonalWaypointsAreRightAngled() {
        NTxGraphLayout.Result r = run(TREE, Mode.ORTHOGONAL, Direction.DOWN);
        int[] from = TREE[1];
        int[] to = TREE[2];
        for (int e = 0; e < from.length; e++) {
            double[] w = r.waypoints[e];
            if (w.length == 0) {
                assertEquals(r.x[from[e]], r.x[to[e]], 1e-6);
                continue;
            }
            assertEquals(4, w.length);
            assertEquals(r.x[from[e]], w[0], 1e-6);
            assertEquals(w[1], w[3], 1e-6);
            assertEquals(r.x[to[e]], w[2], 1e-6);
        }
    }

    @Test
    void circularPutsEveryVertexOnOneCircle() {
        NTxGraphLayout.Result r = run(TWO_CYCLES, Mode.CIRCULAR, Direction.DOWN);
        double cx = 0, cy = 0;
        for (int i = 0; i < r.x.length; i++) {
            cx += r.x[i] / r.x.length;
            cy += r.y[i] / r.x.length;
        }
        double radius = Math.hypot(r.x[0] - cx, r.y[0] - cy);
        for (int i = 1; i < r.x.length; i++) {
            assertEquals(radius, Math.hypot(r.x[i] - cx, r.y[i] - cy), 1e-6);
        }
    }

    // ---- the node ----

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

    private static String deck(String props) {
        return "page(background-color: white, size: (400px, 300px)) {\n"
                + "  graph(" + props + ") {\n"
                + "    rectangle(name: \"a\", background-color: \"#cfe8ff\")\n"
                + "    rectangle(name: \"b\", background-color: \"#ffe0cf\")\n"
                + "    rectangle(name: \"c\", background-color: \"#d9f5d0\")\n"
                + "    rectangle(name: \"d\", background-color: \"#f1d0f5\")\n"
                + "    connector(from: \"a\", to: \"b\", end-arrow: triangle-full())\n"
                + "    connector(from: \"a\", to: \"c\", end-arrow: triangle-full())\n"
                + "    connector(from: \"b\", to: \"d\", end-arrow: triangle-full())\n"
                + "    connector(from: \"c\", to: \"d\", end-arrow: triangle-full())\n"
                + "    connector(from: \"d\", to: \"a\", end-arrow: triangle-full())\n"
                + "  }\n"
                + "}";
    }

    private static BufferedImage render(String deck, Logs logs) {
        NTxEngine engine = new DefaultNTxEngine();
        engine.addLog(logs);
        var doc = engine.loadDocument(new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        return engine.renderImage(doc.page(0).get(), new NTxNodeRendererConfig(400, 300).withPrint(true));
    }

    private static int differing(BufferedImage a, BufferedImage b) {
        int n = 0;
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if (a.getRGB(x, y) != b.getRGB(x, y)) {
                    n++;
                }
            }
        }
        return n;
    }

    private static int nonWhite(BufferedImage a) {
        int n = 0;
        for (int y = 0; y < a.getHeight(); y++) {
            for (int x = 0; x < a.getWidth(); x++) {
                if ((a.getRGB(x, y) & 0xffffff) != 0xffffff) {
                    n++;
                }
            }
        }
        return n;
    }

    @Test
    void oneGraphSourceRendersUnderEachModeWithResolvedEdges() {
        BufferedImage[] imgs = new BufferedImage[3];
        String[] modes = {"hierarchical", "orthogonal", "circular"};
        for (int i = 0; i < 3; i++) {
            Logs logs = new Logs();
            imgs[i] = render(deck("graph-layout: " + modes[i]), logs);
            assertTrue(nonWhite(imgs[i]) > 3000, modes[i] + " should paint the nodes");
            assertTrue(logs.messages.stream().noneMatch(m -> m.contains("unresolved target")), logs.messages.toString());
        }
        assertTrue(differing(imgs[0], imgs[1]) > 100, "orthogonal edges must differ from straight ones");
        assertTrue(differing(imgs[0], imgs[2]) > 1000, "circular must place nodes elsewhere");
    }

    @Test
    void renderingIsDeterministicAndAnUnknownModeFallsBackWithAWarning() {
        Logs logs = new Logs();
        BufferedImage a = render(deck("graph-layout: hierarchical"), new Logs());
        BufferedImage b = render(deck("graph-layout: hierarchical"), new Logs());
        assertEquals(0, differing(a, b));
        BufferedImage c = render(deck("graph-layout: spiral"), logs);
        assertTrue(logs.messages.stream().anyMatch(m -> m.contains("spiral")), logs.messages.toString());
        assertEquals(0, differing(a, c));
    }

    @Test
    void directionAndNodeSizeComeFromProperties() {
        BufferedImage down = render(deck(""), new Logs());
        BufferedImage right = render(deck("direction: right"), new Logs());
        BufferedImage big = render(deck("node-size: (22, 14)"), new Logs());
        assertTrue(differing(down, right) > 1000);
        assertTrue(nonWhite(big) > nonWhite(down), "larger nodes paint more");
        assertFalse(differing(down, big) == 0);
    }

    @Test
    void edgesKeepTheConnectorVocabulary() {
        NTxEngine engine = new DefaultNTxEngine();
        String d = "page(size: (400px, 300px)) { graph(graph-layout: orthogonal) {"
                + " rectangle(name: \"a\") rectangle(name: \"b\") rectangle(name: \"c\")"
                + " connector(from: \"a\", to: \"b\", label: \"x\", route: rounded)"
                + " connector(from: \"a\", to: \"c\") } }";
        var doc = engine.loadDocument(new ByteArrayInputStream(d.getBytes(StandardCharsets.UTF_8)));
        var cfg = new NTxDocumentStreamRendererConfig().setPageWidth(400).setPageHeight(300).setDpi(72);
        String dump = new DumpDocumentRenderer(engine, cfg).renderDump(doc).toString();
        assertTrue(dump.contains("graph"), dump);
        assertTrue(dump.contains("rounded"), "an explicit route on an edge is kept");
        assertTrue(dump.contains("orthogonal"), "other edges get the orthogonal route");
    }
}
