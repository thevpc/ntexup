package net.thevpc.ntexup.extension.shapes2d.graph;

import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;

/**
 * {@code zone(name: "dmz", label: "DMZ", color: "#d97706")} inside a {@code graph}: a labelled box drawn behind its
 * member vertices. Nodes, nested zones, connectors and traces may be embedded as children of the zone; the explicit
 * {@code zone: "dmz"} / {@code parent: "vpc"} properties remain supported for the reference-based form. It draws
 * nothing by itself.
 */
public class NTxZoneBuilder implements NTxNodeBuilder {
    public static final String ZONE = "zone";

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(ZONE)
                .parseParam().matchesNamedPair("label", "parent", "line-style", "frame", "sublabel", "badge", "layout", "wrap").then()
                .parseParam().matchesStringOrName().storeName("label").ignoreDuplicates(true).then()
                .renderComponent(ctx -> {
                });
    }
}
