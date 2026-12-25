package net.thevpc.ntexup.api.renderer;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.node.NTxNode;

/**
 * Optional measurements for layout verification. Coordinates use the same page
 * frame as the placed node, before the node's own rotation. Report the final
 * paint pass only, so measurement probes never become visible warnings.
 */
public interface NTxLayoutProbe {
    String CAPABILITY = "layout-probe";

    void text(NTxNode node, NTxBounds2D ink, NTxBounds2D available);

    void cell(NTxNode container, NTxNode child, int row, int column, NTxBounds2D allocation);
}
