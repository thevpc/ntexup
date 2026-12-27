package net.thevpc.ntexup.extension.shapes2d.graph;

import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;

/**
 * {@code zone(name: "dmz", label: "DMZ", accent: "#d97706", parent: "vpc")} inside a {@code graph}: a labelled box
 * drawn behind the vertices that declare {@code zone: "dmz"}. It draws nothing by itself.
 */
public class NTxZoneBuilder implements NTxNodeBuilder {
    public static final String ZONE = "zone";

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(ZONE)
                .parseParam().matchesNamedPair("label", "accent", "color", "parent", "line-style").then()
                .parseParam().matchesStringOrName().storeName("label").ignoreDuplicates(true).then()
                .renderComponent(ctx -> {
                });
    }
}
