package net.thevpc.ntexup.extension.shapes2d.graph;

import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;

/**
 * {@code hop(from: "client", to: "fw", text: "SYN", result: "blocked", reason: "rule 12")}: one step of a
 * {@code trace}. {@code result} is {@code ok} (default), {@code blocked} or {@code timeout}.
 */
public class NTxHopBuilder implements NTxNodeBuilder {
    public static final String HOP = "hop";

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(HOP)
                .parseParam().matchesAnyNonPair().storeFirstMissingName("from", "to").then()
                .parseParam().matchesNamedPair("from", "to", "text", "label", "result", "reason", "accent", "protocol", "step").then()
                .renderComponent(ctx -> {
                });
    }
}
