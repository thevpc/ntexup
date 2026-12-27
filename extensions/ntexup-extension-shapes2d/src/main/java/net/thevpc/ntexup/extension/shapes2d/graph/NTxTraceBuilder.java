package net.thevpc.ntexup.extension.shapes2d.graph;

import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;

/**
 * {@code trace(name: "dns lookup", step: 1, accent: "#2563eb") { hop(from: "client", to: "dns", text: "A example.org?") ... }}
 * inside a {@code graph}: a scenario played one hop per click. It draws nothing by itself; the graph draws
 * each hop as a packet crossing the link between the two named vertices.
 */
public class NTxTraceBuilder implements NTxNodeBuilder {
    public static final String TRACE = "trace";

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(TRACE)
                .parseParam().matchesNamedPair("label", "step", "accent", "packets", "packet", "speed").then()
                .parseParam().matchesStringOrName().storeName("label").ignoreDuplicates(true).then()
                .renderComponent(ctx -> {
                });
    }
}
