package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.document.elem2d.NTxPoint2D;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.renderer.NTxPlaced;
import net.thevpc.ntexup.api.renderer.NTxRenderSessionListener;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.renderer.dump.DumpDocumentRenderer;
import net.thevpc.ntexup.extension.shapes2d.line.NTxObstacleRouter;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.elem.NElement;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.geom.Line2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** GRAPH-02: obstacle-aware connector routing ({@code route: avoid}) and separation of parallel edges. */
class TestObstacleRouting {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    // ---- the router ----

    private static boolean crosses(List<NTxPoint2D> path, Rectangle2D r) {
        Rectangle2D inner = new Rectangle2D.Double(r.getX() + 0.01, r.getY() + 0.01, r.getWidth() - 0.02, r.getHeight() - 0.02);
        for (int i = 0; i + 1 < path.size(); i++) {
            if (inner.intersectsLine(new Line2D.Double(path.get(i).x, path.get(i).y, path.get(i + 1).x, path.get(i + 1).y))) {
                return true;
            }
        }
        return false;
    }

    private static double length(List<NTxPoint2D> p) {
        double s = 0;
        for (int i = 0; i + 1 < p.size(); i++) {
            s += Math.hypot(p.get(i).x - p.get(i + 1).x, p.get(i).y - p.get(i + 1).y);
        }
        return s;
    }

    @Test
    void aFreeSegmentIsReturnedUnchanged() {
        var a = new NTxPoint2D(0, 0);
        var b = new NTxPoint2D(100, 0);
        var path = NTxObstacleRouter.route(a, b, List.of(new Rectangle2D.Double(40, 20, 20, 20)), 5);
        assertEquals(2, path.size());
        assertEquals(100, length(path), 1e-9);
    }

    @Test
    void aBlockedSegmentGoesAroundTheObstacleWithClearance() {
        var obstacle = new Rectangle2D.Double(40, -10, 20, 20);
        var path = NTxObstacleRouter.route(new NTxPoint2D(0, 0), new NTxPoint2D(100, 0), List.of(obstacle), 5);
        assertTrue(path.size() > 2);
        var inflated = new Rectangle2D.Double(35, -15, 30, 30);
        assertTrue(!crosses(path, inflated), "path must stay clear of the inflated obstacle: " + path.size());
        assertTrue(length(path) > 100);
        assertEquals(0, path.get(0).x, 1e-9);
        assertEquals(100, path.get(path.size() - 1).x, 1e-9);
    }

    @Test
    void severalObstaclesAreAllAvoidedAndTheResultIsDeterministic() {
        List<Rectangle2D> obstacles = List.of(
                new Rectangle2D.Double(30, -20, 10, 40),
                new Rectangle2D.Double(55, -5, 10, 40),
                new Rectangle2D.Double(80, -30, 10, 35));
        var a = new NTxPoint2D(0, 0);
        var b = new NTxPoint2D(120, 0);
        var first = NTxObstacleRouter.route(a, b, obstacles, 3);
        var second = NTxObstacleRouter.route(a, b, obstacles, 3);
        assertNotNull(first);
        for (Rectangle2D o : obstacles) {
            assertTrue(!crosses(first, o), "crosses " + o);
        }
        assertEquals(first.size(), second.size());
        for (int i = 0; i < first.size(); i++) {
            assertEquals(first.get(i).x, second.get(i).x, 0);
            assertEquals(first.get(i).y, second.get(i).y, 0);
        }
    }

    @Test
    void anEndTooCloseToAnObstacleStillRoutes() {
        // b is inside the clearance of the obstacle: the raw box is used instead of failing
        var path = NTxObstacleRouter.route(new NTxPoint2D(0, 0), new NTxPoint2D(38, 0),
                List.of(new Rectangle2D.Double(40, -10, 20, 20)), 5);
        assertNotNull(path);
        assertEquals(2, path.size());
    }

    // ---- connectors in a page ----

    private static String page(String route, String extra) {
        return "page(size: (400px, 300px)) {\n"
                + "  rectangle(name: \"a\", position: (5, 40), size: (12, 16))\n"
                + "  rectangle(name: \"o\", position: (40, 40), size: (14, 16))\n"
                + "  rectangle(name: \"b\", position: (80, 40), size: (12, 16))\n"
                + "  rectangle(name: \"p\", position: (5, 5), size: (12, 12))\n"
                + "  rectangle(name: \"q\", position: (80, 5), size: (12, 12))\n"
                + "  connector(from: \"a\", to: \"b\"" + route + extra + ")\n"
                + "  connector(from: \"p\", to: \"q\"" + route + ")\n"
                + "}";
    }

    private static List<NTxPlaced> placedOf(NTxEngine engine, String deck) {
        var doc = engine.loadDocument(new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        List<NTxPlaced> placed = new ArrayList<>();
        NTxNodeRendererConfig config = new NTxNodeRendererConfig(400, 300).withAnimate(false).withPrint(true);
        config.setCapability(NTxRenderSessionListener.CAPABILITY,
                (NTxRenderSessionListener) session -> placed.addAll(session.geometry().placed()));
        engine.renderImage(doc.page(0).get(), config);
        return placed;
    }

    private static Rectangle2D boundsOf(List<NTxPlaced> placed, String name) {
        return placed.stream().filter(p -> name.equals(p.name)).findFirst().orElseThrow().outline().getBounds2D();
    }

    private static List<NElement> connectorDumps(String deck) {
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        var cfg = new NTxDocumentStreamRendererConfig().setPageWidth(400).setPageHeight(300).setDpi(72);
        NElement root = new DumpDocumentRenderer(engine, cfg).renderDump(doc);
        List<NElement> all = new ArrayList<>();
        collect(root, all);
        List<NElement> out = new ArrayList<>();
        for (NElement e : all) {
            if ("connector".equals(string(e, "kind"))) {
                out.add(e);
            }
        }
        return out;
    }

    private static void collect(NElement e, List<NElement> out) {
        if (e == null) {
            return;
        }
        if (e.isAnyObject()) {
            out.add(e);
        }
        if (e.isNamedPair()) {
            collect(e.asNamedPair().get().value(), out);
        } else if (e.type().isAnyListContainer()) {
            for (NElement c : e.toListContainer().get().children()) {
                collect(c, out);
            }
        }
    }

    private static NElement field(NElement e, String name) {
        return e == null || !e.type().isAnyListContainer() ? null : e.toListContainer().flatMap(c -> c.get(name)).orNull();
    }

    private static String string(NElement e, String name) {
        NElement f = field(e, name);
        return f == null ? null : f.asStringValue().orNull();
    }

    private static List<NTxPoint2D> points(NElement connector) {
        NElement arr = field(field(connector, "data"), "points");
        assertNotNull(arr);
        List<NTxPoint2D> out = new ArrayList<>();
        for (NElement p : arr.asArray().get()) {
            List<NElement> v = p.asArray().get().children();
            out.add(new NTxPoint2D(v.get(0).asDoubleValue().get(), v.get(1).asDoubleValue().get()));
        }
        return out;
    }

    @Test
    void anEdgeAvoidsTheNodeInItsWayAndAFreeEdgeStaysStraight() {
        NTxEngine engine = new DefaultNTxEngine();
        Rectangle2D o = boundsOf(placedOf(engine, page("", "")), "o");

        List<NElement> plain = connectorDumps(page("", ""));
        assertTrue(crosses(points(plain.get(0)), o), "without avoid the edge goes through the node");

        List<NElement> avoid = connectorDumps(page(", route: avoid", ""));
        List<NTxPoint2D> routed = points(avoid.get(0));
        assertTrue(routed.size() > 2);
        assertTrue(!crosses(routed, o), "avoid must route around the node");
        assertEquals(2, points(avoid.get(1)).size(), "an edge with a free path stays a straight line");
        assertEquals(points(plain.get(1)).get(0).x, points(avoid.get(1)).get(0).x, 1e-9);
    }

    @Test
    void decksThatDoNotAskForRoutingAreUnchanged() {
        List<NElement> a = connectorDumps(page("", ""));
        List<NElement> b = connectorDumps(page(", route: auto", ""));
        assertEquals(points(a.get(0)).size(), points(b.get(0)).size());
        for (int i = 0; i < points(a.get(0)).size(); i++) {
            assertEquals(points(a.get(0)).get(i).x, points(b.get(0)).get(i).x, 0);
        }
    }

    @Test
    void parallelEdgesAreSeparatedAndKeepDirectionIndependentSides() {
        String deck = "page(size: (400px, 300px)) {\n"
                + "  rectangle(name: \"a\", position: (10, 40), size: (14, 20))\n"
                + "  rectangle(name: \"b\", position: (76, 40), size: (14, 20))\n"
                + "  connector(from: \"a\", to: \"b\", route: avoid)\n"
                + "  connector(from: \"a\", to: \"b\", route: avoid)\n"
                + "  connector(from: \"b\", to: \"a\", route: avoid)\n"
                + "}";
        List<NElement> c = connectorDumps(deck);
        assertEquals(3, c.size());
        double[] ys = new double[3];
        for (int i = 0; i < 3; i++) {
            List<NTxPoint2D> p = points(c.get(i));
            ys[i] = (p.get(0).y + p.get(p.size() - 1).y) / 2;
        }
        double lo = Math.min(ys[0], Math.min(ys[1], ys[2]));
        double hi = Math.max(ys[0], Math.max(ys[1], ys[2]));
        assertEquals(16, hi - lo, 1.0, "three edges spread by 2 x edge-gap (8): " + ys[0] + "," + ys[1] + "," + ys[2]);
        for (int i = 0; i < 3; i++) {
            for (int j = i + 1; j < 3; j++) {
                assertTrue(Math.abs(ys[i] - ys[j]) >= 7.0, "edges " + i + " and " + j + " too close");
            }
        }
        // each edge still starts on the outline of its own source node
        for (int i = 0; i < 3; i++) {
            List<NTxPoint2D> p = points(c.get(i));
            double x = p.get(0).x;
            assertTrue(Math.abs(x - 24 * 4) < 1.5 || Math.abs(x - 76 * 4) < 1.5, "start x " + x);
        }
    }

    @Test
    void edgeGapChangesTheSeparation() {
        String deck = "page(size: (400px, 300px)) {\n"
                + "  rectangle(name: \"a\", position: (10, 40), size: (14, 20))\n"
                + "  rectangle(name: \"b\", position: (76, 40), size: (14, 20))\n"
                + "  connector(from: \"a\", to: \"b\", route: avoid, edge-gap: 20)\n"
                + "  connector(from: \"a\", to: \"b\", route: avoid, edge-gap: 20)\n"
                + "}";
        List<NElement> c = connectorDumps(deck);
        double d = Math.abs(points(c.get(0)).get(0).y - points(c.get(1)).get(0).y);
        assertEquals(20, d, 1.0);
    }

    @Test
    void labelAndFlowFollowTheRoutedPath() {
        String deck = page(", route: avoid, label: \"hop\", flow", "");
        List<NElement> c = connectorDumps(deck);
        NElement routed = c.get(0);
        List<NTxPoint2D> pts = points(routed);
        assertTrue(pts.size() > 2);
        assertNotNull(field(field(routed, "data"), "flow"), "flow is dumped for the routed edge");
        // the label's baseline lies near the middle of the routed path, not of the straight line
        NElement dump = null;
        NTxEngine engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(deck.getBytes(StandardCharsets.UTF_8)));
        var cfg = new NTxDocumentStreamRendererConfig().setPageWidth(400).setPageHeight(300).setDpi(72);
        List<NElement> all = new ArrayList<>();
        collect(new DumpDocumentRenderer(engine, cfg).renderDump(doc), all);
        for (NElement e : all) {
            if (dump == null && "hop".equals(string(e, "s"))) {
                dump = e;
            }
        }
        assertNotNull(dump, "label text must be dumped");
        List<NElement> at = field(dump, "at").asArray().get().children();
        Point2D.Double base = new Point2D.Double(at.get(0).asDoubleValue().get(), at.get(1).asDoubleValue().get());
        double half = 0;
        for (int i = 0; i + 1 < pts.size(); i++) {
            half += Math.hypot(pts.get(i + 1).x - pts.get(i).x, pts.get(i + 1).y - pts.get(i).y);
        }
        half /= 2;
        Point2D.Double mid = null;
        double run = 0;
        for (int i = 0; i + 1 < pts.size() && mid == null; i++) {
            double seg = Math.hypot(pts.get(i + 1).x - pts.get(i).x, pts.get(i + 1).y - pts.get(i).y);
            if (run + seg >= half) {
                double t = (half - run) / seg;
                mid = new Point2D.Double(pts.get(i).x + t * (pts.get(i + 1).x - pts.get(i).x), pts.get(i).y + t * (pts.get(i + 1).y - pts.get(i).y));
            }
            run += seg;
        }
        assertNotNull(mid);
        assertEquals(mid.x, base.x, 30, "label x near the routed midpoint");
        assertEquals(mid.y, base.y, 20, "label y near the routed midpoint");
    }

    @Test
    void aGraphCanAskItsEdgesToAvoidVertices() {
        String body = " rectangle(name: \"a\") rectangle(name: \"b\") rectangle(name: \"c\")"
                + " connector(from: \"a\", to: \"b\") connector(from: \"b\", to: \"c\") connector(from: \"a\", to: \"c\") ";
        String straight = "page(size: (400px, 300px)) { graph() {" + body + "} }";
        String avoiding = "page(size: (400px, 300px)) { graph(edge-routing: avoid) {" + body + "} }";
        NTxEngine engine = new DefaultNTxEngine();
        Rectangle2D b = boundsOf(placedOf(engine, straight), "b");
        List<NTxPoint2D> longEdgeStraight = points(connectorDumps(straight).get(2));
        List<NTxPoint2D> longEdgeAvoid = points(connectorDumps(avoiding).get(2));
        assertTrue(crosses(longEdgeStraight, b), "the a-c edge passes through b without routing");
        assertTrue(!crosses(longEdgeAvoid, b), "edge-routing: avoid sends it around b");
    }

    @Test
    void aBackdropAroundTheWholeDiagramDoesNotBlockTheRouting() {
        // a panel or the page template behind the graph is a shape that contains the whole path: it frames it
        String body = " rectangle(name: \"a\") rectangle(name: \"b\") rectangle(name: \"c\")"
                + " connector(from: \"a\", to: \"b\") connector(from: \"b\", to: \"c\") connector(from: \"a\", to: \"c\") ";
        String plain = "page(size: (400px, 300px)) { graph(edge-routing: avoid) {" + body + "} }";
        String framed = "page(size: (400px, 300px)) { rectangle(name: \"panel\", size: (100, 100), position: (0, 0), origin: top-left) "
                + "group(size: (90, 90)) { graph(edge-routing: avoid) {" + body + "} } }";
        NTxEngine engine = new DefaultNTxEngine();
        Rectangle2D b = boundsOf(placedOf(engine, framed), "b");
        List<NTxPoint2D> around = points(connectorDumps(framed).get(2));
        assertTrue(!crosses(around, b), "the a-c edge still goes around b when a panel sits behind the graph");
        assertEquals(points(connectorDumps(plain).get(2)).size() > 2, around.size() > 2, "and it bends as it does without the panel");
    }
}
