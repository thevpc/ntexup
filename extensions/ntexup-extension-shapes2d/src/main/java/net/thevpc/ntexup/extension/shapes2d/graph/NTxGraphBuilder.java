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
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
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
 * <p>Zones may nest through {@code parent}: top-level zones become compound blocks ranked along the flow, and
 * subzones inside a parent zone are stacked inside that block (see {@link NTxGraphLayout#layoutNested}).</p>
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

    /**
     * Collects graph vertices, edges, traces and zones recursively. A node directly inside a {@code zone}
     * belongs to that zone; nested zones inherit their structural parent when no explicit {@code parent} is set.
     */
    private void collectChildren(NTxRendererContext ctx, NTxNode container, NTxBounds2D bounds, String zoneName,
                                 List<NTxNode> vertices, List<NTxNode> edges, List<NTxNode> zoneDefs,
                                 List<NTxNode> traces, Map<NTxNode, String> implicitZone) {
        for (NTxNode c : container.children()) {
            if (NTxNodeType.CONNECTOR.equals(c.type())) {
                edges.add(c);
            } else if (NTxZoneBuilder.ZONE.equals(c.type())) {
                zoneDefs.add(c);
                String zn = c.name();
                if (zoneName != null && zn != null) {
                    NElement pe = ctx.engine().<NElement>computePropertyValue(c, "parent").orNull();
                    if (pe == null || NTxValue.of(pe).asStringOrName().orNull() == null) {
                        c.setProperty(NTxProp.of("parent", NElement.ofString(zoneName)));
                    }
                }
                collectChildren(ctx, c, bounds, zn != null ? zn : zoneName, vertices, edges, zoneDefs, traces, implicitZone);
            } else if (NTxTraceBuilder.TRACE.equals(c.type())) {
                traces.add(c);
            } else if (ctx.resolveNode(c, bounds).isVisible()) {
                vertices.add(c);
                if (zoneName != null) {
                    implicitZone.put(c, zoneName);
                }
            }
        }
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
        Map<NTxNode, String> implicitZone = new IdentityHashMap<>();
        collectChildren(ctx, node, bounds, null, vertices, edges, zoneDefs, traces, implicitZone);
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
        boolean allZoned = true;
        for (int i = 0; i < vertices.size(); i++) {
            NElement z = ctx.engine().<NElement>computePropertyValue(vertices.get(i), "zone").orNull();
            zoneOf[i] = z == null ? null : NTxValue.of(z).asStringOrName().orNull();
            if (zoneOf[i] == null) {
                zoneOf[i] = implicitZone.get(vertices.get(i));
            }
            group[i] = zoneOf[i] == null ? -1 : groupIds.computeIfAbsent(zoneOf[i], k -> groupIds.size());
            allZoned &= zoneOf[i] != null;
        }
        // zone hierarchy (zone definitions may name a parent zone)
        LinkedHashMap<String, Integer> zoneIds = new LinkedHashMap<>();
        List<String> zoneNames = new ArrayList<>();
        List<String> zoneParents = new ArrayList<>();
        List<Boolean> zoneRows = new ArrayList<>();
        List<Boolean> zoneMachines = new ArrayList<>();
        List<Integer> zoneWraps = new ArrayList<>();
        for (NTxNode zd : zoneDefs) {
            String zn = zd.name();
            if (zn != null && !zn.isBlank() && !zoneIds.containsKey(zn)) {
                zoneIds.put(zn, zoneIds.size());
                zoneNames.add(zn);
                NElement pe = ctx.engine().<NElement>computePropertyValue(zd, "parent").orNull();
                zoneParents.add(pe == null ? null : NTxValue.of(pe).asStringOrName().orNull());
                zoneRows.add("row".equalsIgnoreCase(nodeStr(ctx, zd, "layout")));
                String frame = nodeStr(ctx, zd, "frame");
                zoneMachines.add(frame != null && !frame.isBlank());
                NElement we = ctx.engine().<NElement>computePropertyValue(zd, "wrap").orNull();
                zoneWraps.add(we == null ? 0 : (int) (double) NTxValue.of(we).asDouble().orElse(0.0));
            }
        }
        for (String zn : zoneOf) {
            if (zn != null && !zoneIds.containsKey(zn)) {
                zoneIds.put(zn, zoneIds.size());
                zoneNames.add(zn);
                zoneParents.add(null);
                zoneRows.add(false);
                zoneMachines.add(false);
                zoneWraps.add(0);
            }
        }
        int zoneCount = zoneNames.size();
        int[] zoneParent = new int[zoneCount];
        boolean[] zoneRow = new boolean[zoneCount];
        boolean[] zoneMachine = new boolean[zoneCount];
        int[] zoneWrap = new int[zoneCount];
        int[] vertexZone = new int[vertices.size()];
        boolean hasNestedZones = false;
        for (int z = 0; z < zoneCount; z++) {
            String pn = zoneParents.get(z);
            int pid = pn == null ? -1 : zoneIds.getOrDefault(pn, -1);
            zoneParent[z] = pid;
            zoneRow[z] = zoneRows.get(z);
            zoneMachine[z] = zoneMachines.get(z);
            zoneWrap[z] = zoneWraps.get(z);
            if (pid >= 0) {
                hasNestedZones = true;
            }
        }
        for (int i = 0; i < vertices.size(); i++) {
            vertexZone[i] = zoneOf[i] == null ? -1 : zoneIds.getOrDefault(zoneOf[i], -1);
        }
        double nodeGap = number(ctx, NODE_GAP, 6);
        double layerGap = number(ctx, LAYER_GAP, 10);
        NTxGraphLayout.Result r;
        if (hasNestedZones && allZoned && (mode == NTxGraphLayout.Mode.HIERARCHICAL || mode == NTxGraphLayout.Mode.ORTHOGONAL)
                && (dir == NTxGraphLayout.Direction.RIGHT || dir == NTxGraphLayout.Direction.LEFT
                    || dir == NTxGraphLayout.Direction.UP || dir == NTxGraphLayout.Direction.DOWN)) {
            r = NTxGraphLayout.layoutNested(vertices.size(), from, to, mode, dir, nodeW, nodeH,
                    nodeGap, layerGap, vertexZone, zoneCount, zoneParent, zoneRow, zoneMachine, zoneWrap);
        } else {
            r = NTxGraphLayout.layout(vertices.size(), from, to, mode, dir, nodeW, nodeH,
                    nodeGap, layerGap, group);
        }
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
        Map<String, double[]> zoneRectsByName = null;
        if (r.zoneRects != null) {
            zoneRectsByName = new HashMap<>();
            for (int z = 0; z < zoneNames.size() && z < r.zoneRects.length; z++) {
                double[] zr = r.zoneRects[z];
                if (zr != null) {
                    double zx = bounds.minX() + bounds.widthX() * zr[0] / 100;
                    double zy = bounds.minY() + bounds.widthY() * zr[1] / 100;
                    double zw = bounds.widthX() * zr[2] / 100;
                    double zh = bounds.widthY() * zr[3] / 100;
                    zoneRectsByName.put(zoneNames.get(z), new double[]{zx, zy, zx + zw, zy + zh});
                }
            }
        }
        if (!ctx.isDry()) {
            NTxZones.paint(ctx, zoneDefs, zoneOf, boxes, bounds, zoneRectsByName);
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

    private String nodeStr(NTxRendererContext ctx, NTxNode node, String prop) {
        NElement e = ctx.engine().<NElement>computePropertyValue(node, prop).orNull();
        return e == null ? null : NTxValue.of(e).asStringOrName().orNull();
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
