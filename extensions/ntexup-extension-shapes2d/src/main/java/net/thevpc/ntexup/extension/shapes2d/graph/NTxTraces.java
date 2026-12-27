package net.thevpc.ntexup.extension.shapes2d.graph;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.nuts.elem.NArrayElementBuilder;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NObjectElementBuilder;

import java.util.ArrayList;
import java.util.List;

/**
 * Turns the hops of each {@code trace} into connectors between the named vertices: hidden until their click
 * group, a packet crosses the link once, the line stays. Blocked hops are red and dashed.
 */
final class NTxTraces {
    private NTxTraces() {
    }

    private static final String[] COLORS = {"#2563eb", "#7c3aed", "#0891b2", "#d97706", "#16a34a", "#db2777"};

    private static String str(NTxRendererContext ctx, NTxNode n, String prop) {
        NElement e = ctx.engine().<NElement>computePropertyValue(n, prop).orNull();
        return e == null ? null : NTxValue.of(ctx.evalExpression(e).orElse(e)).asStringOrName().orNull();
    }

    /** An argument of this very node (never inherited), for names such as {@code color} that also cascade as styles. */
    private static String own(NTxRendererContext ctx, NTxNode n, String prop) {
        NElement e = n.getPropertyValue(prop).orNull();
        return e == null ? null : NTxValue.of(ctx.evalExpression(e).orElse(e)).asStringOrName().orNull();
    }

    private static double num(NTxRendererContext ctx, NTxNode n, String prop, double def) {
        NElement e = ctx.engine().<NElement>computePropertyValue(n, prop).orNull();
        return e == null ? def : NTxValue.of(ctx.evalExpression(e).orElse(e)).asDoubleOrNumber().orElse(def);
    }

    private static NElement tson(String text) {
        return net.thevpc.nuts.elem.NElementReader.ofTson().read(text);
    }

    private static final class Cache {
        List<NTxNode> hops;
    }

    static List<NTxNode> hops(NTxRendererContext ctx, List<NTxNode> traces, List<NTxNode> edges) {
        if (traces.isEmpty()) {
            return List.of();
        }
        NTxNode graph = ctx.node();
        Cache cache = graph.getAndSetRenderCache(Cache.class, false, () -> {
            Cache c = new Cache();
            c.hops = build(ctx, traces, edges);
            return c;
        }).get();
        return cache.hops;
    }

    private static List<NTxNode> build(NTxRendererContext ctx, List<NTxNode> traces, List<NTxNode> edges) {
        List<NTxNode> out = new ArrayList<>();
        int t = 0;
        for (NTxNode trace : traces) {
            String color = own(ctx, trace, "color");
            if (color == null) {
                color = COLORS[t % COLORS.length];
            }
            int step = (int) num(ctx, trace, "step", 1);
            int packets = (int) num(ctx, trace, "packets", 2);
            String shape = str(ctx, trace, "packet");
            if (shape == null) {
                shape = "packet";
            }
            double period = num(ctx, trace, "speed", 1.4);
            int k = 0;
            for (NTxNode hop : trace.children()) {
                if (!NTxHopBuilder.HOP.equals(hop.type())) {
                    continue;
                }
                String from = str(ctx, hop, "from");
                String to = str(ctx, hop, "to");
                if (from == null || to == null) {
                    continue;
                }
                String result = str(ctx, hop, "result");
                boolean blocked = result != null && (result.equalsIgnoreCase("blocked") || result.equalsIgnoreCase("timeout") || result.equalsIgnoreCase("denied"));
                String hopColor = own(ctx, hop, "color");
                String c = blocked ? "#dc2626" : hopColor != null ? hopColor : color;
                String text = str(ctx, hop, "text");
                if (text == null) {
                    text = str(ctx, hop, "label");
                }
                String reason = str(ctx, hop, "reason");
                if (blocked) {
                    text = (text == null ? "" : text + " ") + "✖" + (reason == null ? "" : " " + reason);
                }
                int group = (int) num(ctx, hop, "step", step + k);
                NTxNode con = ctx.engine().documentFactory().of("connector");
                con.setParent(ctx.node());
                con.setProperty("from", NElement.ofString(from));
                con.setProperty("to", NElement.ofString(to));
                con.setProperty("reveal-step", NElement.ofInt(group));
                con.setProperty("color", NElement.ofString(c));
                con.setProperty("stroke", tson(blocked ? "dashed(width:2)" : "basic(width:2.2)"));
                con.setProperty("end-arrow", tson(blocked ? "cross(5,5)" : "triangle-full(6,3)"));
                if (text != null && !text.isBlank()) {
                    con.setProperty("label", NElement.ofObjectBuilder("label")
                            .add("text", NElement.ofString(text))
                            .add("position", NElement.ofDouble(70))
                            .add("offset", NElement.ofDouble(-9))
                            .add("color", NElement.ofString(c))
                            .add("bold", NElement.ofTrue())
                            .add("font-size", tson("1.5%P")).build());
                }
                NObjectElementBuilder dots = NElement.ofObjectBuilder("dots");
                dots.add("count", NElement.ofInt(Math.max(1, packets)));
                dots.add("size", NElement.ofDouble(2.2));
                dots.add("period", NElement.ofDouble(period));
                dots.add("once", NElement.ofTrue());
                dots.add("shape", NElement.ofString(shape));
                dots.add("color", NElement.ofString(c));
                con.setProperty("flow", dots.build());
                copyRoute(ctx, con, from, to, edges);
                out.add(con);
                k++;
            }
            t++;
        }
        return out;
    }

    /** Follows the route (and the elbows) of the declared link between the same two vertices, in either direction. */
    private static void copyRoute(NTxRendererContext ctx, NTxNode hop, String from, String to, List<NTxNode> edges) {
        for (NTxNode e : edges) {
            String a = name(e, "from");
            String b = name(e, "to");
            boolean same = from.equals(a) && to.equals(b);
            boolean reverse = from.equals(b) && to.equals(a);
            if (!same && !reverse) {
                continue;
            }
            e.getPropertyValue("route").ifPresent(v -> hop.setProperty("route", v));
            e.getPropertyValue("via").ifPresent(v -> {
                if (same || !v.isAnyArray()) {
                    hop.setProperty("via", v);
                } else {
                    List<NElement> items = new ArrayList<>(v.asArray().get().children());
                    java.util.Collections.reverse(items);
                    NArrayElementBuilder rev = NElement.ofArrayBuilder();
                    items.forEach(rev::add);
                    hop.setProperty("via", rev.build());
                }
            });
            return;
        }
    }

    private static String name(NTxNode edge, String prop) {
        NElement e = edge.getPropertyValue(prop).orNull();
        if (e == null || !(e.isAnyString() || e.isName())) {
            return null;
        }
        String s = e.asStringValue().orNull();
        if (s == null) {
            return null;
        }
        int at = s.indexOf('@');
        return (at >= 0 ? s.substring(0, at) : s).trim();
    }
}
