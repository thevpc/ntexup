package net.thevpc.ntexup.extension.architecture;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.nuts.elem.NElement;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * {@code topology("client -> cdn -> lb -> app1, app2 -> db")}: a whole diagram from one line. {@code ->} chains,
 * a comma lists parallel nodes, {@code |} starts another chain. The kind of each node is guessed from its name
 * ({@code db}, {@code lb}, {@code firewall}, {@code dns}...); {@code name:kind} forces it. Options: {@code direction},
 * {@code protocol} for every link, {@code graph-layout}.
 */
public class NTxTopologyBuilder implements NTxNodeBuilder {
    public static final String TOPOLOGY = "topology";

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(TOPOLOGY)
                .parseParam().matchesNamedPair("text", "direction", "protocol", "graph-layout", "node-size", "node-gap", "layer-gap", "edge-routing").then()
                .parseParam().matchesStringOrName().storeName("text").ignoreDuplicates(true).then()
                .renderComponent(this::render);
    }

    /** Guesses a stencil kind from a free name. */
    static String guess(String name) {
        String n = name.toLowerCase(Locale.ROOT);
        String[][] rules = {
                {"firewall", "firewall"}, {"fw", "firewall"}, {"waf", "waf"}, {"dns", "dns"}, {"dhcp", "dhcp"}, {"nat", "nat"},
                {"vpn", "vpn"}, {"cdn", "cdn"}, {"internet", "internet"}, {"cloud", "cloud"}, {"router", "router"},
                {"switch", "switch"}, {"balancer", "load-balancer"}, {"lb", "load-balancer"}, {"gateway", "gateway"},
                {"proxy", "proxy"}, {"database", "database"}, {"postgres", "database"}, {"mysql", "database"}, {"db", "database"},
                {"cache", "cache"}, {"redis", "cache"}, {"queue", "queue"}, {"kafka", "queue"}, {"broker", "queue"},
                {"storage", "storage"}, {"bucket", "storage"}, {"monitor", "monitor"}, {"log", "log"}, {"idp", "identity"},
                {"auth", "identity"}, {"secret", "key"}, {"vault", "key"}, {"user", "user"}, {"client", "user"},
                {"browser", "browser"}, {"mobile", "mobile"}, {"phone", "mobile"}, {"container", "container"}, {"pod", "pod"},
                {"lambda", "function"}, {"function", "function"}, {"mesh", "mesh"}, {"vm", "vm"}};
        for (String[] r : rules) {
            if (n.equals(r[0]) || n.startsWith(r[0]) || n.endsWith(r[0]) || n.contains("-" + r[0]) || n.contains(r[0] + "-") || n.matches(".*" + r[0] + "\\d*")) {
                return r[1];
            }
        }
        return "server";
    }

    /** Parsed nodes (name to kind, in order) and links (pairs of names). */
    record Parsed(Map<String, String> nodes, List<String[]> links, int layers, int widest) {
    }

    static Parsed parse(String text) {
        Map<String, String> nodes = new LinkedHashMap<>();
        List<String[]> links = new ArrayList<>();
        int layers = 1;
        int widest = 1;
        for (String chain : text.split("\\|")) {
            layers = Math.max(layers, chain.split("->").length);
            List<String> previous = null;
            for (String stage : chain.split("->")) {
                List<String> current = new ArrayList<>();
                for (String part : stage.split(",")) {
                    String p = part.strip();
                    if (p.isEmpty()) {
                        continue;
                    }
                    String name = p;
                    String kind = null;
                    int colon = p.indexOf(':');
                    if (colon > 0) {
                        name = p.substring(0, colon).strip();
                        kind = p.substring(colon + 1).strip();
                    }
                    nodes.putIfAbsent(name, kind != null ? kind : guess(name));
                    if (kind != null) {
                        nodes.put(name, kind);
                    }
                    current.add(name);
                }
                widest = Math.max(widest, current.size());
                if (previous != null) {
                    for (String a : previous) {
                        for (String b : current) {
                            links.add(new String[]{a, b});
                        }
                    }
                }
                if (!current.isEmpty()) {
                    previous = current;
                }
            }
        }
        return new Parsed(nodes, links, layers, widest);
    }

    private static String str(NTxRendererContext ctx, String prop) {
        NElement e = ctx.computePropertyValue(prop).orNull();
        return e == null ? null : NTxValue.of(ctx.evalExpression(e).orElse(e)).asStringOrName().orNull();
    }

    private static class Cache {
        NTxNode graph;
    }

    private void render(NTxRendererContext ctx) {
        NTxBounds2D b = ctx.selfBounds2D();
        String text = str(ctx, "text");
        if (b == null || text == null || text.isBlank()) {
            return;
        }
        NTxNode self = ctx.node();
        Cache cache = self.getAndSetRenderCache(Cache.class, false, () -> {
            Cache c = new Cache();
            c.graph = build(ctx, text, b.widthX(), b.widthY());
            return c;
        }).get();
        ctx.resolveNode(cache.graph, b).render();
    }

    private NTxNode build(NTxRendererContext ctx, String text, double boxW, double boxH) {
        Parsed p = parse(text);
        NTxNode g = ctx.engine().documentFactory().of("graph");
        g.setParent(ctx.node());
        g.setProperty("graph-layout", NElement.ofString(orDefault(str(ctx, "graph-layout"), "orthogonal")));
        g.setProperty("direction", NElement.ofString(orDefault(str(ctx, "direction"), "right")));
        g.setProperty("edge-routing", NElement.ofString(orDefault(str(ctx, "edge-routing"), "rounded")));
        // near-square nodes whatever the shape of the box: side from the layers along the flow and the widest layer across
        boolean horizontal = !"down".equals(orDefault(str(ctx, "direction"), "right")) && !"up".equals(orDefault(str(ctx, "direction"), "right"));
        double bw = Math.max(1, boxW), bh = Math.max(1, boxH);
        double along = horizontal ? bw : bh, across = horizontal ? bh : bw;
        double side = Math.min(along / (p.layers * 1.9), across / (p.widest * 1.5));
        side = Math.min(side, Math.min(bw, bh) * 0.35);
        double nw = Math.max(6, Math.min(40, side / bw * 100));
        double nh = Math.max(6, Math.min(60, side / bh * 100));
        g.setProperty("node-size", net.thevpc.nuts.elem.NElementReader.ofTson().read(String.format(java.util.Locale.ROOT, "(%.2f,%.2f)", nw, nh)));
        g.setProperty("node-gap", NElement.ofDouble(8));
        g.setProperty("layer-gap", NElement.ofDouble(16));
        for (Map.Entry<String, String> e : p.nodes.entrySet()) {
            NTxNode node = ctx.engine().documentFactory().of("node");
            node.setParent(g);
            node.setName(e.getKey());
            node.setProperty("kind", NElement.ofString(e.getValue()));
            node.setProperty("label", NElement.ofString(e.getKey()));
            g.addChild(node);
        }
        String protocol = str(ctx, "protocol");
        for (String[] l : p.links) {
            NTxNode c = ctx.engine().documentFactory().of("connector");
            c.setParent(g);
            c.setProperty("from", NElement.ofString(l[0]));
            c.setProperty("to", NElement.ofString(l[1]));
            c.setProperty("end-arrow", net.thevpc.nuts.elem.NElementReader.ofTson().read("triangle-full(6,3)"));
            if (protocol != null) {
                c.setProperty("protocol", NElement.ofString(protocol));
            }
            g.addChild(c);
        }
        return g;
    }

    private static String orDefault(String s, String d) {
        return s == null ? d : s;
    }
}
