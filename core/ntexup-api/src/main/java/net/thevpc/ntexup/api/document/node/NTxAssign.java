package net.thevpc.ntexup.api.document.node;

import net.thevpc.ntexup.api.document.style.NTxProp;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.nuts.elem.NElement;

/**
 * Helpers for {@code assign}/{@code defaultassign} nodes.
 * <p>
 * The compiler keeps assignment nodes inside compiled pages so that the render
 * context can be seeded with the values of the variables used by the page. Such
 * compiler-generated assignments are <b>static</b>: their value was already
 * evaluated at compile time and cannot change between two render passes. They
 * are marked with {@link #STATIC_USER_KEY} so the assign renderer can skip the
 * dependency-graph notification (which would otherwise invalidate the page
 * currently being rendered, producing an endless render loop).
 */
public final class NTxAssign {

    public static final String STATIC_USER_KEY = "ntexup.assign.static";

    private NTxAssign() {
    }

    public static NTxNode markStatic(NTxNode node) {
        if (node != null) {
            node.setUserObject(STATIC_USER_KEY, Boolean.TRUE);
        }
        return node;
    }

    public static boolean isStatic(NTxNode node) {
        return node != null && Boolean.TRUE.equals(node.getUserObject(STATIC_USER_KEY).orNull());
    }

    /**
     * true when a document assignment of {@code varName} must yield to a value pinned
     * on the engine ({@link NTxEngine#setVarOverride}) ; compiler-generated (static)
     * assignments never do
     */
    public static boolean isPinned(NTxNode node, String varName, NTxEngine engine) {
        return engine != null && varName != null && !isStatic(node)
                && engine.getVarOverride(varName).isPresent();
    }

    /**
     * the value expression of an assignment node: the engine's pinned value when
     * {@link #isPinned}, else the node's own {@code value}
     */
    public static NElement overriddenValue(NTxNode node, String varName, NTxEngine engine) {
        if (isPinned(node, varName, engine)) {
            return engine.getVarOverride(varName).get();
        }
        NTxProp p = node.getProperty(NTxPropName.VALUE).orNull();
        return p == null ? null : p.getValue();
    }
}
