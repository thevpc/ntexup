package net.thevpc.ntexup.extension.shapes2d.line;

import net.thevpc.ntexup.api.document.NTxArrow;
import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.elem2d.NTxPoint2D;
import net.thevpc.ntexup.api.document.elem2d.NtxElement2DPrimitive;
import net.thevpc.ntexup.api.document.elem2d.primitives.NtxElement2DLine;
import net.thevpc.ntexup.api.document.elem2d.primitives.NtxElement2DPolyline;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.eval.NTxValueByName;
import net.thevpc.ntexup.api.eval.NTxValueByType;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.renderer.NTxGeometryIndex;
import net.thevpc.ntexup.api.renderer.NTxGraphics;
import net.thevpc.ntexup.api.renderer.NTxPlaced;
import net.thevpc.ntexup.api.renderer.NTxRenderSession;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.lib.geometry2d.NTxElement2DFactory;
import net.thevpc.nuts.elem.NArrayElementBuilder;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NObjectElementBuilder;
import net.thevpc.nuts.elem.NParamOrChild;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.nuts.util.NOptional;

import java.awt.Paint;
import java.awt.geom.AffineTransform;
import java.awt.geom.Point2D;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;

/**
 * A line whose endpoints are named nodes. Endpoints are clipped against the
 * target outline, then the connector is drawn after the whole page so the
 * geometry index contains every node regardless of source order.
 */
public class NTxConnectorBuilder implements NTxNodeBuilder {
    private static final Map<NTxNode, Set<String>> WARNED = new WeakHashMap<>();

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(NTxNodeType.CONNECTOR)
                .parseParam().matchesAnyNonPair().storeFirstMissingName(NTxPropName.FROM, NTxPropName.TO).then()
                .parseParam().matchesNamedPair(NTxPropName.FROM, NTxPropName.TO, "via", "bend-radius",
                        NTxPropName.START_ARROW, NTxPropName.END_ARROW, "arrow", "label", "flow", "route", "edge-gap", "avoid-gap",
                        "protocol", "port", "bandwidth", "encrypted", "bidirectional", "state").then()
                .initializeNodeAction((node, bctx) -> node.setProperty(NTxPropName.LAYOUT, NElement.ofString("none")))
                .renderComponent(this::renderMain);
    }

    public void renderMain(NTxRendererContext ctx) {
        NTxNode node = ctx.node();
        if (ctx.computePropertyValue("rotate").isPresent()) {
            warnOnce(ctx, node, "connector rotate is meaningless and ignored");
        }
        String route = resolveRoute(ctx);
        warnUnsupportedRoute(ctx, node, route);
        NTxRenderSession session = ctx.session();
        AffineTransform ancestorsToRoot = session.geometry().currentToRoot();
        session.defer(node, ctx, ancestorsToRoot, drawCtx -> draw(drawCtx, node, ancestorsToRoot, route));
    }

    private void draw(NTxRendererContext ctx, NTxNode node, AffineTransform ancestorsToRoot, String route) {
        NTxGeometryIndex geometry = ctx.session().geometry();

        NElement fromElem = eval(ctx, node.getPropertyValue(NTxPropName.FROM).orNull());
        NElement toElem = eval(ctx, node.getPropertyValue(NTxPropName.TO).orNull());

        Endpoint from = endpoint(ctx, node, geometry, ancestorsToRoot, fromElem);
        if (from == null) {
            return;
        }
        Endpoint to = endpoint(ctx, node, geometry, ancestorsToRoot, toElem);
        if (to == null) {
            return;
        }
        // A hidden target is not an error: draw nothing, silently.
        if (from.hidden || to.hidden) {
            return;
        }

        List<NTxPoint2D> vias = new ArrayList<>();
        appendVia(ctx, node, ancestorsToRoot, vias);
        boolean avoid = NTxConnectorRouting.isAvoiding(route);
        double[] lateral = avoid ? parallelShift(ctx, node, from, to) : new double[]{0, 0};
        NTxPoint2D fromAnchor = anchor(from, to, vias.isEmpty() ? preliminary(to) : vias.get(0), lateral);
        NTxPoint2D toAnchor = anchor(to, from, vias.isEmpty() ? preliminary(from) : vias.get(vias.size() - 1), lateral);
        if (fromAnchor == null || toAnchor == null) {
            return;
        }

        List<NTxPoint2D> anchors = new ArrayList<>();
        anchors.add(fromAnchor);
        anchors.addAll(vias);
        anchors.add(toAnchor);
        if (avoid) {
            anchors = avoidObstacles(ctx, node, geometry, from, to, anchors);
        }
        double bendRadius = NTxValue.of(ctx.computePropertyValue("bend-radius").orNull())
                .asDouble().orElse(NTxConnectorRouting.DEFAULT_BEND_RADIUS);
        List<NTxPoint2D> pts = NTxConnectorRouting.route(route, anchors, bendRadius);

        NTxGraphics g = ctx.graphics();
        java.awt.Color sugarColor = NTxLinkSugar.color(ctx);
        Paint linePaint = sugarColor != null ? sugarColor : ctx.getLineColor(true);
        NtxElement2DPrimitive primitive;
        if (pts.size() > 2) {
            NtxElement2DPolyline polyline = (NtxElement2DPolyline) NTxElement2DFactory.polyline(pts.toArray(new NTxPoint2D[0]));
            applyArrows(ctx, polyline);
            primitive = polyline;
        } else {
            NtxElement2DLine line = (NtxElement2DLine) NTxElement2DFactory.line(pts.get(0), pts.get(1));
            applyArrows(ctx, line);
            primitive = line;
        }
        g.draw2D(primitive
                .setLineStroke(linkStroke(ctx, g))
                .setLinePaint(linePaint));

        NTxRoutedPath path = new NTxPolylineRoutedPath(pts);
        NTxLabelDecorator.draw(ctx, g, path, NTxLinkSugar.fits(ctx, path) ? NTxLinkSugar.label(ctx) : null);
        if (path.length() > ctx.sizeRef().getRootHeight() * 0.04) {
            NTxLinkSugar.drawLock(ctx, g, path, linePaint instanceof java.awt.Color lc ? lc : null);
        }
        NTxFlow flow = NTxFlow.resolve(ctx);
        if (flow != null) {
            if (flow.color == null && sugarColor != null) {
                flow.color = sugarColor;
            }
            NTxFlowDecorator.draw(ctx, g, path, flow);
        }
        dumpConnector(ctx, from, to, fromAnchor, toAnchor, anchors, route, pts, flow);

        if (NTxValueByName.isDebug(ctx)) {
            double minX = Double.MAX_VALUE;
            double minY = Double.MAX_VALUE;
            double maxX = -Double.MAX_VALUE;
            double maxY = -Double.MAX_VALUE;
            for (NTxPoint2D pt : pts) {
                minX = Math.min(minX, pt.x);
                minY = Math.min(minY, pt.y);
                maxX = Math.max(maxX, pt.x);
                maxY = Math.max(maxY, pt.y);
            }
            if (minX <= maxX && minY <= maxY) {
                NTxBounds2D rb = NTxBounds2D.of(minX, maxX, minY, maxY);
                g.setColor(NTxValueByName.getDebugColor(ctx));
                g.drawRect(rb);
            }
        }
    }

    private NTxPoint2D anchor(Endpoint endpoint, Endpoint other, NTxPoint2D next) {
        return anchor(endpoint, other, next, new double[]{0, 0});
    }

    /** {@code shift} moves the centre line sideways (parallel edges); it is zero except for avoiding routes. */
    private NTxPoint2D anchor(Endpoint endpoint, Endpoint other, NTxPoint2D next, double[] shift) {
        if (endpoint.placed == null) {
            return endpoint.point;
        }
        NTxPoint2D explicit = explicitAnchor(endpoint);
        if (explicit != null) {
            return explicit;
        }
        NTxPlaced p = endpoint.placed;
        NTxPoint2D center = NTxConnectorGeometry.center(p.bounds, p.toRoot);
        NTxPoint2D otherPoint = next != null ? next : preliminary(other);
        if (otherPoint == null) {
            otherPoint = center;
        }
        NTxPoint2D shiftedOther = new NTxPoint2D(otherPoint.x + shift[0], otherPoint.y + shift[1]);
        return NTxConnectorGeometry.intersectOutline(p.outline(), new Point2D.Double(center.x + shift[0], center.y + shift[1]), shiftedOther);
    }

    private static String refOf(NTxNode connector, String prop) {
        NElement e = connector.getPropertyValue(prop).orNull();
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

    /**
     * Sideways offset (dx, dy) of this connector among the sibling connectors that join the same two nodes in
     * either direction. They are spread symmetrically by {@code edge-gap} (default 8), always on the normal of
     * the direction from the lexicographically smaller name to the larger one, so a pair declared both ways
     * never swaps sides.
     */
    private double[] parallelShift(NTxRendererContext ctx, NTxNode node, Endpoint from, Endpoint to) {
        String a = refOf(node, NTxPropName.FROM);
        String b = refOf(node, NTxPropName.TO);
        if (a == null || b == null || from.placed == null || to.placed == null || !(node.parent() instanceof NTxNode)) {
            return new double[]{0, 0};
        }
        int count = 0;
        int index = 0;
        for (NTxNode sib : ((NTxNode) node.parent()).children()) {
            if (!NTxNodeType.CONNECTOR.equals(sib.type())) {
                continue;
            }
            String sa = refOf(sib, NTxPropName.FROM);
            String sb = refOf(sib, NTxPropName.TO);
            if ((a.equals(sa) && b.equals(sb)) || (a.equals(sb) && b.equals(sa))) {
                if (sib == node) {
                    index = count;
                }
                count++;
            }
        }
        if (count < 2) {
            return new double[]{0, 0};
        }
        double gap = NTxValue.of(ctx.computePropertyValue("edge-gap").orNull()).asDouble().orElse(8.0);
        NTxPoint2D c1 = NTxConnectorGeometry.center(from.placed.bounds, from.placed.toRoot);
        NTxPoint2D c2 = NTxConnectorGeometry.center(to.placed.bounds, to.placed.toRoot);
        if (a.compareTo(b) > 0) {
            NTxPoint2D t = c1;
            c1 = c2;
            c2 = t;
        }
        double dx = c2.x - c1.x;
        double dy = c2.y - c1.y;
        double len = Math.hypot(dx, dy);
        if (len < 1e-9) {
            return new double[]{0, 0};
        }
        double offset = (index - (count - 1) / 2.0) * gap;
        return new double[]{-dy / len * offset, dx / len * offset};
    }

    /** Replaces every leg of the path by a detour around the obstacles when the straight leg is blocked. */
    private List<NTxPoint2D> avoidObstacles(NTxRendererContext ctx, NTxNode node, NTxGeometryIndex geometry,
                                            Endpoint from, Endpoint to, List<NTxPoint2D> anchors) {
        List<java.awt.geom.Rectangle2D> obstacles = new ArrayList<>();
        for (NTxPlaced p : geometry.placed()) {
            if (!p.obstacle || p.hidden || p.node == node || isRelated(p, from.placed) || isRelated(p, to.placed)) {
                continue;
            }
            java.awt.geom.Rectangle2D bounds = p.outline().getBounds2D();
            if (surrounds(bounds, anchors)) {
                // a backdrop (the page, a panel, a zone the whole path lies in) frames the path, it does not block it
                continue;
            }
            obstacles.add(bounds);
        }
        double clearance = NTxValue.of(ctx.computePropertyValue("avoid-gap").orNull()).asDouble().orElse(6.0);
        List<NTxPoint2D> out = new ArrayList<>();
        out.add(anchors.get(0));
        for (int i = 0; i + 1 < anchors.size(); i++) {
            List<NTxPoint2D> leg = NTxObstacleRouter.route(anchors.get(i), anchors.get(i + 1), obstacles, clearance);
            if (leg == null) {
                warnOnce(ctx, node, "connector found no way around the obstacles; drawing it straight");
                out.add(anchors.get(i + 1));
            } else {
                out.addAll(leg.subList(1, leg.size()));
            }
        }
        return out;
    }

    /** True when every point of the path lies inside the box. */
    private static boolean surrounds(java.awt.geom.Rectangle2D box, List<NTxPoint2D> points) {
        for (NTxPoint2D pt : points) {
            if (!box.contains(pt.x, pt.y)) {
                return false;
            }
        }
        return true;
    }

    /** The endpoint itself, anything inside it, and anything it sits in is never an obstacle for its own edge. */
    private static boolean isRelated(NTxPlaced p, NTxPlaced end) {
        if (end == null) {
            return false;
        }
        if (p.node == end.node) {
            return true;
        }
        for (NTxNode a : p.ancestors) {
            if (a == end.node) {
                return true;
            }
        }
        for (NTxNode a : end.ancestors) {
            if (a == p.node) {
                return true;
            }
        }
        return false;
    }

    private NTxPoint2D preliminary(Endpoint e) {
        if (e.placed == null) {
            return e.point;
        }
        NTxPoint2D explicit = explicitAnchor(e);
        if (explicit != null) {
            return explicit;
        }
        return NTxConnectorGeometry.center(e.placed.bounds, e.placed.toRoot);
    }

    private NTxPoint2D explicitAnchor(Endpoint endpoint) {
        if (endpoint.placed == null || endpoint.anchorSpec == null
                || endpoint.anchorSpec.kind() == NTxConnectorGeometry.AnchorKind.AUTO) {
            return null;
        }
        NTxPlaced p = endpoint.placed;
        return NTxConnectorGeometry.anchorPoint(p.bounds, p.toRoot, p.outline(), endpoint.anchorSpec);
    }

    private Endpoint endpoint(NTxRendererContext ctx, NTxNode node, NTxGeometryIndex geometry,
                              AffineTransform ancestorsToRoot, NElement elem) {
        Endpoint e = new Endpoint();
        if (elem != null && elem.isAnyString()) {
            String s = elem.asStringValue().get();
            int at = s.indexOf('@');
            if (at >= 0) {
                e.ref = s.substring(0, at).trim();
                e.side = s.substring(at + 1).trim();
            } else {
                e.ref = s.trim();
            }
        } else if (elem != null && elem.isName()) {
            e.ref = elem.toString().trim();
        }
        if (e.side != null) {
            e.anchorSpec = NTxConnectorGeometry.parseAnchorSpec(e.side);
            if (e.anchorSpec == null) {
                warnOnce(ctx, node, "connector endpoint anchor '" + e.side + "' is invalid");
                return null;
            }
        }
        if (e.ref != null && !e.ref.isEmpty()) {
            NOptional<NTxPlaced> placed = geometry.resolve(node, e.ref);
            if (!placed.isPresent()) {
                warnOnce(ctx, node, "connector unresolved target '" + e.ref + "'");
                return null;
            }
            e.placed = placed.get();
            e.hidden = e.placed.hidden;
            return e;
        }
        NTxPoint2D free = NTxLineBuilder.resolvePoint2D(elem, ctx, freeBounds(ctx));
        Point2D tp = ancestorsToRoot.transform(new Point2D.Double(free.x, free.y), null);
        e.point = new NTxPoint2D(tp.getX(), tp.getY());
        return e;
    }

    /**
     * Free coordinates are percentages of the connector's available (parent)
     * space, not of the zero-sized layout box of a {@code layout:none} node.
     */
    private NTxBounds2D freeBounds(NTxRendererContext ctx) {
        NTxBounds2D parent = ctx.parentBounds2D();
        return parent != null ? parent : ctx.selfBounds2D();
    }

    private void appendVia(NTxRendererContext ctx, NTxNode node, AffineTransform ancestorsToRoot, List<NTxPoint2D> pts) {
        NElement via = ctx.computePropertyValue("via").orNull();
        if (via == null) {
            return;
        }
        NOptional<NTxPoint2D> single = NTxValue.of(via).asPoint2D();
        if (via.isListContainer()) {
            java.util.List<NElement> children = via.asListContainer().get().children();
            if (children.size() == 2 && children.get(0).isNumber() && children.get(1).isNumber()) {
                pts.add(transform(ancestorsToRoot, NTxLineBuilder.resolvePoint2D(via, ctx, freeBounds(ctx))));
                return;
            }
        }
        if (via.isListOrParametrizedContainer()) {
            for (NParamOrChild c : via.asListOrParametrizedContainer().get().paramsOrChildren()) {
                NElement ce = eval(ctx, c.element());
                pts.add(transform(ancestorsToRoot, NTxLineBuilder.resolvePoint2D(ce, ctx, freeBounds(ctx))));
            }
            return;
        }
        if (single.isPresent()) {
            pts.add(transform(ancestorsToRoot, single.get()));
        }
    }

    private NTxPoint2D transform(AffineTransform t, NTxPoint2D p) {
        Point2D q = t.transform(new Point2D.Double(p.x, p.y), null);
        return new NTxPoint2D(q.getX(), q.getY());
    }

    private static java.awt.Stroke linkStroke(NTxRendererContext ctx, NTxGraphics g) {
        if (NTxLinkSugar.dashed(ctx)) {
            return g.createStroke(NElement.ofString("dashed(width:1.6)"));
        }
        return g.createStroke(ctx.getStroke());
    }

    private void applyArrows(NTxRendererContext ctx, NtxElement2DPolyline polyline) {
        NTxArrow[] arrows = resolveArrows(ctx);
        polyline.setStartArrow(arrows[0]);
        polyline.setEndArrow(arrows[1]);
    }

    private void applyArrows(NTxRendererContext ctx, NtxElement2DLine line) {
        NTxArrow[] arrows = resolveArrows(ctx);
        line.setStartArrow(arrows[0]);
        line.setEndArrow(arrows[1]);
    }

    private NTxArrow[] resolveArrows(NTxRendererContext ctx) {
        NTxArrow arrow = NTxValueByType.getArrow(ctx, "arrow").orNull();
        NTxArrow start = NTxValueByType.getArrow(ctx, NTxPropName.START_ARROW).orNull();
        NTxArrow end = NTxValueByType.getArrow(ctx, NTxPropName.END_ARROW).orNull();
        if (arrow != null) {
            if (start == null) {
                start = arrow;
            }
            if (end == null) {
                end = arrow;
            }
        }
        if (end != null && start == null && NTxLinkSugar.bidirectional(ctx)) {
            start = end;
        }
        return new NTxArrow[]{start, end};
    }

    /**
     * Records the resolved connector route next to the painted primitive. The
     * geometry registry already lists the endpoints; this payload keeps the
     * relationship (which nodes/ports, which waypoints) explicit.
     */
    private void dumpConnector(NTxRendererContext ctx, Endpoint from, Endpoint to,
                               NTxPoint2D fromAnchor, NTxPoint2D toAnchor,
                               List<NTxPoint2D> anchors, String route,
                               List<NTxPoint2D> pts, NTxFlow flow) {
        ctx.renderDump().ifPresent(d -> {
            NObjectElementBuilder ob = NElement.ofObjectBuilder("connector");
            ob.add("from", endpointElement(from, fromAnchor));
            ob.add("to", endpointElement(to, toAnchor));
            ob.add("route", NElement.of(NTxConnectorRouting.isSupported(route) ? route : "sharp"));
            NArrayElementBuilder via = NElement.ofArrayBuilder();
            int viaCount = 0;
            for (int i = 1; i < anchors.size() - 1; i++) {
                via.add(pointElement(anchors.get(i)));
                viaCount++;
            }
            if (viaCount > 0) {
                ob.add("via", via.build());
            }
            NArrayElementBuilder points = NElement.ofArrayBuilder();
            for (NTxPoint2D p : pts) {
                points.add(pointElement(p));
            }
            ob.add("points", points.build());
            if (flow != null) {
                ob.add("flow", flow.toDumpElement());
            }
            d.dump(ctx, "connector", ob.build());
        });
    }

    private NElement endpointElement(Endpoint e, NTxPoint2D anchor) {
        NObjectElementBuilder ob = NElement.ofObjectBuilder("endpoint");
        if (e.ref != null) {
            ob.add("ref", NElement.of(e.ref));
        }
        if (e.side != null) {
            ob.add("side", NElement.of(e.side));
        }
        if (e.anchorSpec != null) {
            ob.add("anchor", NElement.of(e.anchorSpec.kind().name().toLowerCase(Locale.ROOT)));
            if (e.anchorSpec.kind() == NTxConnectorGeometry.AnchorKind.EDGE
                    || e.anchorSpec.kind() == NTxConnectorGeometry.AnchorKind.RADIAL) {
                ob.add("anchor-value", NElement.of(e.anchorSpec.value()));
            }
        }
        if (e.placed != null) {
            ob.add("type", NElement.of(e.placed.node.type()));
            if (e.placed.name != null) {
                ob.add("name", NElement.of(e.placed.name));
            }
        }
        if (anchor != null) {
            ob.add("point", pointElement(anchor));
        }
        if (e.hidden) {
            ob.add("hidden", NElement.of(true));
        }
        return ob.build();
    }

    private NElement pointElement(NTxPoint2D p) {
        return NElement.ofArrayBuilder()
                .add(NElement.of(p.x))
                .add(NElement.of(p.y))
                .build();
    }

    private void warnUnsupportedRoute(NTxRendererContext ctx, NTxNode node, String route) {
        if (route != null && !NTxConnectorRouting.isStraight(route)
                && !NTxConnectorRouting.isSupported(route)) {
            warnOnce(ctx, node, "connector route '" + route + "' is not supported; using sharp waypoint routing");
        }
    }

    private String resolveRoute(NTxRendererContext ctx) {
        NElement route = ctx.computePropertyValue("route").orNull();
        if (route == null) {
            return "auto";
        }
        String value = route.asStringValue().orNull();
        return value == null || value.trim().isEmpty() ? "auto" : value.trim().toLowerCase(Locale.ROOT);
    }

    private NElement eval(NTxRendererContext ctx, NElement e) {
        return e == null ? null : ctx.evalExpression(e).orElse(e);
    }

    private void warnOnce(NTxRendererContext ctx, NTxNode node, String message) {
        synchronized (WARNED) {
            Set<String> set = WARNED.get(node);
            if (set == null) {
                set = new HashSet<>();
                WARNED.put(node, set);
            }
            if (!set.add(message)) {
                return;
            }
        }
        ctx.engine().log().log(NMsg.ofC("%s", message).asWarning(), net.thevpc.ntexup.api.util.NTxUtils.sourceOf(node));
    }

    private static final class Endpoint {
        String ref;
        String side;
        NTxConnectorGeometry.AnchorSpec anchorSpec;
        NTxPlaced placed;
        NTxPoint2D point;
        boolean hidden;
    }
}
