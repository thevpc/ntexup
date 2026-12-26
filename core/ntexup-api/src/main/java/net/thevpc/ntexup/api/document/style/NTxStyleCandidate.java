package net.thevpc.ntexup.api.document.style;

/**
 * One declaration that competed for a property of a node, for style inspection.
 * The winner is the one the cascade resolved; the others were overridden.
 */
public final class NTxStyleCandidate {
    public enum Kind {
        /** written on the node itself */
        INLINE,
        /** supplied by a class or role, possibly inherited from a base class */
        CLASS,
        /** a selector rule declared in a {@code styles} block of an ancestor */
        RULE,
        /** a built-in default of the engine */
        DEFAULT
    }

    private final NTxProp property;
    private final NTxStyleMagnitude magnitude;
    private final NTxStyleRule rule;
    private final Kind kind;
    private final String scope;
    private final boolean winner;

    public NTxStyleCandidate(NTxProp property, NTxStyleMagnitude magnitude, NTxStyleRule rule, Kind kind,
                             String scope, boolean winner) {
        this.property = property;
        this.magnitude = magnitude;
        this.rule = rule;
        this.kind = kind;
        this.scope = scope;
        this.winner = winner;
    }

    public NTxProp property() {
        return property;
    }

    public NTxStyleMagnitude magnitude() {
        return magnitude;
    }

    /** The declaring rule, or null for inline values and when it cannot be recovered. */
    public NTxStyleRule rule() {
        return rule;
    }

    public Kind kind() {
        return kind;
    }

    /**
     * Where the declaration lives: {@code self} for inline values, the declaring ancestor
     * ({@code type} or {@code type:name}) for classes and rules, {@code default} for built-ins.
     */
    public String scope() {
        return scope;
    }

    public boolean winner() {
        return winner;
    }
}
