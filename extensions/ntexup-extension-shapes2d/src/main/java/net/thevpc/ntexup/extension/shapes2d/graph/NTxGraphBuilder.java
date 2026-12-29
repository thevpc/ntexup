package net.thevpc.ntexup.extension.shapes2d.graph;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.document.style.NTxProp;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.nuts.elem.NArrayElementBuilder;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NObjectElementBuilder;
import net.thevpc.nuts.text.NMsg;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code graph(...) { ... }}: places its vertices automatically. A vertex is any child that is not a
 * {@code connector} and has a {@code name}; an edge is a {@code connector} child, so edges keep the whole
 * connector vocabulary ({@code from}, {@code to}, {@code label}, {@code arrow}, {@code flow}, {@code route},
 * {@code bend-radius}) and its styling. Vertices are laid out by {@link NTxGraphLayout}; each vertex is
 * rendered in a box of {@code node-size} and fills it unless it declares its own size.
 * <p>Properties (all cascade-aware): {@code graph-layout} ({@code hierarchical} default, {@code orthogonal},
 * {@code circular}), {@code direction} ({@code down} default, {@code up}, {@code right}, {@code left}),
 * {@code node-size} (width, height as percentages of the graph box, default {@code (16, 10)}),
 * {@code node-gap} (space inside a layer, default 6), {@code layer-gap} (space between layers, default 10) and
 * {@code edge-routing} ({@code avoid} gives every edge without a {@code route} the obstacle-avoiding route;
 * {@code rounded}, with {@code graph-layout: orthogonal}, rounds the corners of the right-angled edges).
 * When the drawing does not fit, everything is scaled down together.</p>
 * <p>Manual placement is optional and per vertex: {@code place: (x, y)} pins the centre of that vertex at x%, y% of
 * the graph box ({@code N%P} values are relative to the full page instead) and the others stay automatic. Edges that touch a pinned vertex drop the automatic waypoints and
 * are routed by the connector (give them {@code route} / {@code via} to control the path).</p>
 */
public class NTxGraphBuilder implements NTxNodeBuilder {
    public static final String GRAPH_LAYOUT = "graph-layout";
    public static final String DIRECTION = "direction";
    public static final String NODE_SIZE = "node-size";
    public static final String NODE_GAP = "node-gap";
    public static final String LAYER_GAP = "layer-gap";
    public static final String EDGE_ROUTING = "edge-routing";
    /** Per-vertex manual position: the centre as a percentage of the graph box. */
    public static final String PLACE = "place";

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(NTxNodeType.GRAPH)
                .parseParam().matchesNamedPair(GRAPH_LAYOUT, DIRECTION, NODE_SIZE, NODE_GAP, LAYER_GAP, EDGE_ROUTING).then()
                .renderComponent(this::render);
    }

    private static String endpointName(NTxNode edge, String prop) {
        NElement e = edge.getPropertyValue(prop).orNull();
        if (e == null) {
            return null;
        }
        String s = e.isAnyString() || e.isName() ? e.asStringValue().orElse(e.toString()) : null;
        if (s == null) {
            return null;
        }
        int at = s.indexOf('@');
        return (at >= 0 ? s.substring(0, at) : s).trim();
    }

    private double number(NTxRendererContext ctx, String prop, double def) {
        return NTxValue.of(ctx.computePropertyValue(prop).orNull()).asDouble().orElse(def);
    }

    public void render(NTxRendererContext ctx) {
        NTxNode node = ctx.node();
        NTxBounds2D bounds = ctx.selfBounds2D();
        if (!ctx.isDry()) {
            ctx.paintBackground(bounds);
        }
        List<NTxNode> vertices = new ArrayList<>();
        List<NTxNode> edges = new ArrayList<>();
        List<NTxNode> zoneDefs = new ArrayList<>();
        List<NTxNode> traces = new ArrayList<>();
        for (NTxNode c : node.children()) {
            if (NTxNodeType.CONNECTOR.equals(c.type())) {
                edges.add(c);
            } else if (NTxZoneBuilder.ZONE.equals(c.type())) {
                zoneDefs.add(c);
            } else if (NTxTraceBuilder.TRACE.equals(c.type())) {
                traces.add(c);
            } else if (ctx.resolveNode(c, bounds).isVisible()) {
                vertices.add(c);
            }
        }
        Map<String, Integer> index = new HashMap<>();
        for (int i = 0; i < vertices.size(); i++) {
            String name = vertices.get(i).name();
            if (name == null || name.isEmpty()) {
                ctx.log(NMsg.ofC("graph vertex #%s (%s) has no name and cannot be the end of an edge", i + 1, vertices.get(i).type()).asWarning(), ctx.source());
            } else if (index.putIfAbsent(name, i) != null) {
                ctx.log(NMsg.ofC("graph vertex name '%s' is declared twice; edges use the first", name).asWarning(), ctx.source());
            }
        }
        // edges whose ends are not vertices are left to the connector, which reports them
        List<NTxNode> laidOut = new ArrayList<>();
        List<int[]> ends = new ArrayList<>();
        for (NTxNode e : edges) {
            Integer a = index.get(endpointName(e, NTxPropName.FROM));
            Integer b = index.get(endpointName(e, NTxPropName.TO));
            if (a != null && b != null) {
                laidOut.add(e);
                ends.add(new int[]{a, b});
            }
        }
        for (NTxNode t : traces) {
            String label = t.name() != null ? t.name() : null;
            NElement le = ctx.engine().<NElement>computePropertyValue(t, "label").orNull();
            String l = le == null ? null : NTxValue.of(le).asStringOrName().orNull();
            net.thevpc.ntexup.api.renderer.NTxPageScratch.put(ctx.session(), "trace:" + (l != null ? l : label), t);
        }
        for (NTxNode v : vertices) {
            if (v.name() != null) {
                net.thevpc.ntexup.api.renderer.NTxPageScratch.put(ctx.session(), "vertex:" + v.name(), v);
            }
        }
        NTxGraphLayout.Mode mode = NTxGraphLayout.Mode.parse(str(ctx, GRAPH_LAYOUT));
        if (mode == null) {
            ctx.log(NMsg.ofC("graph-layout '%s' is not hierarchical, orthogonal or circular; using hierarchical", str(ctx, GRAPH_LAYOUT)).asWarning(), ctx.source());
            mode = NTxGraphLayout.Mode.HIERARCHICAL;
        }
        NTxGraphLayout.Direction dir = NTxGraphLayout.Direction.parse(str(ctx, DIRECTION));
        if (dir == null) {
            ctx.log(NMsg.ofC("direction '%s' is not down, up, right or left; using down", str(ctx, DIRECTION)).asWarning(), ctx.source());
            dir = NTxGraphLayout.Direction.DOWN;
        }
        double nodeW = 16;
        double nodeH = 10;
        var size = NTxValue.of(ctx.computePropertyValue(NODE_SIZE).orNull()).asDouble2().orNull();
        if (size != null && size.getX() > 0 && size.getY() > 0) {
            nodeW = size.getX();
            nodeH = size.getY();
        }
        int[] from = new int[ends.size()];
        int[] to = new int[ends.size()];
        for (int i = 0; i < ends.size(); i++) {
            from[i] = ends.get(i)[0];
            to[i] = ends.get(i)[1];
        }
        // vertices that declare `zone: "name"` stay side by side in their layer
        String[] zoneOf = new String[vertices.size()];
        int[] group = new int[vertices.size()];
        Map<String, Integer> groupIds = new HashMap<>();
        for (int i = 0; i < vertices.size(); i++) {
            NElement z = ctx.engine().<NElement>computePropertyValue(vertices.get(i), "zone").orNull();
            zoneOf[i] = z == null ? null : NTxValue.of(z).asStringOrName().orNull();
            group[i] = zoneOf[i] == null ? -1 : groupIds.computeIfAbsent(zoneOf[i], k -> groupIds.size());
        }
        NTxGraphLayout.Result r = NTxGraphLayout.layout(vertices.size(), from, to, mode, dir, nodeW, nodeH,
                number(ctx, NODE_GAP, 6), number(ctx, LAYER_GAP, 10), group);
        double s = r.fit(100, 2);
        boolean[] pinned = new boolean[vertices.size()];
        for (int i = 0; i < vertices.size(); i++) {
            double[] p = place(ctx, vertices.get(i), bounds);
            if (p != null) {
                r.x[i] = p[0];
                r.y[i] = p[1];
                pinned[i] = true;
            }
        }
        double w = nodeW * s;
        double h = nodeH * s;
        NTxBounds2D[] boxes = new NTxBounds2D[vertices.size()];
        for (int i = 0; i < vertices.size(); i++) {
            double cx = bounds.minX() + bounds.widthX() * r.x[i] / 100;
            double cy = bounds.minY() + bounds.widthY() * r.y[i] / 100;
            double bw = bounds.widthX() * w / 100;
            double bh = bounds.widthY() * h / 100;
            boxes[i] = NTxBounds2D.ofWidth(cx - bw / 2, cy - bh / 2, bw, bh);
        }
        if (!ctx.isDry()) {
            NTxZones.paint(ctx, zoneDefs, zoneOf, boxes, bounds);
        }
        for (int i = 0; i < vertices.size(); i++) {
            ctx.resolveNode(vertices.get(i), boxes[i]).render();
        }
        boolean avoid = "avoid".equalsIgnoreCase(str(ctx, EDGE_ROUTING));
        boolean rounded = "rounded".equalsIgnoreCase(str(ctx, EDGE_ROUTING));
        for (int i = 0; i < laidOut.size(); i++) {
            NTxNode e = laidOut.get(i);
            if (avoid && e.getPropertyValue("route").isEmpty()) {
                e.setProperty(NTxProp.of("route", NElement.ofString("avoid")));
            }
            if (mode == NTxGraphLayout.Mode.ORTHOGONAL) {
                if (e.getPropertyValue("route").isEmpty()) {
                    e.setProperty(NTxProp.of("route", NElement.ofString(rounded ? "rounded" : "orthogonal")));
                }
                boolean touchesPinned = pinned[ends.get(i)[0]] || pinned[ends.get(i)[1]];
                if (!touchesPinned && e.getPropertyValue("via").isEmpty() && r.waypoints[i].length > 0) {
                    NArrayElementBuilder via = NElement.ofArrayBuilder();
                    for (int k = 0; k < r.waypoints[i].length; k += 2) {
                        via.add(NElement.ofTuple(NElement.ofDouble(r.waypoints[i][k]), NElement.ofDouble(r.waypoints[i][k + 1])));
                    }
                    e.setProperty(NTxProp.of("via", via.build()));
                }
            }
        }
        for (NTxNode e : edges) {
            ctx.resolveNode(e, bounds).render();
        }
        for (NTxNode hop : NTxTraces.hops(ctx, traces, edges)) {
            ctx.resolveNode(hop, bounds).render();
        }
        dump(ctx, vertices, laidOut, r, mode, dir, w, h);
        ctx.drawContour();
    }

    /**
     * {@code place: (x, y)} of a vertex as percentages of the graph box, or null. A plain number or {@code N%} is
     * relative to the graph box; {@code N%P} is relative to the full page (width for x, height for y) and is
     * converted to the graph box.
     */
    private double[] place(NTxRendererContext ctx, NTxNode vertex, NTxBounds2D bounds) {
        NElement e = ctx.engine().<NElement>computePropertyValue(vertex, PLACE).orNull();
        if (e == null || !e.isTuple()) {
            return null;
        }
        var t = e.asTuple().get();
        if (t.size() != 2) {
            return null;
        }
        double[] out = new double[2];
        for (int k = 0; k < 2; k++) {
            NElement c = t.get(k).orNull();
            if (c == null || !c.isNumber()) {
                return null;
            }
            double v = c.asNumberValue().get().doubleValue();
            String u = ((net.thevpc.nuts.elem.NNumberElement) c).numberSuffix();
            if (u != null && u.trim().equalsIgnoreCase("%P")) {
                var ref = ctx.sizeRef();
                double abs = v / 100 * (k == 0 ? ref.getRootWidth() : ref.getRootHeight());
                double origin = k == 0 ? bounds.minX() : bounds.minY();
                double span = k == 0 ? bounds.widthX() : bounds.widthY();
                v = (abs - origin) / span * 100;
            }
            out[k] = v;
        }
        return out;
    }

    private String str(NTxRendererContext ctx, String prop) {
        NElement e = ctx.computePropertyValue(prop).orNull();
        return e == null ? null : e.asStringValue().orNull();
    }

    private void dump(NTxRendererContext ctx, List<NTxNode> vertices, List<NTxNode> edges, NTxGraphLayout.Result r,
                      NTxGraphLayout.Mode mode, NTxGraphLayout.Direction dir, double w, double h) {
        ctx.renderDump().ifPresent(d -> {
            NObjectElementBuilder ob = NElement.ofObjectBuilder("graph");
            ob.add("layout", NElement.ofString(mode.name().toLowerCase()));
            ob.add("direction", NElement.ofString(dir.name().toLowerCase()));
            ob.add("node-size", NElement.ofTuple(NElement.ofDouble(w), NElement.ofDouble(h)));
            NArrayElementBuilder vs = NElement.ofArrayBuilder();
            for (int i = 0; i < vertices.size(); i++) {
                NObjectElementBuilder v = NElement.ofObjectBuilder("vertex");
                v.add("name", NElement.ofString(String.valueOf(vertices.get(i).name())));
                v.add("center", NElement.ofTuple(NElement.ofDouble(r.x[i]), NElement.ofDouble(r.y[i])));
                vs.add(v.build());
            }
            ob.add("vertices", vs.build());
            ob.add("edges", NElement.ofInt(edges.size()));
            d.dump(ctx, "graph", ob.build());
        });
    }
}
