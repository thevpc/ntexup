package net.thevpc.ntexup.extension.commonfunctions.numbers;

import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementType;

/**
 * claim-text(value, condition, passText, failText, unavailableText).
 * Unlike a hard assertion, an unmet numerical target is an ordinary reported result.
 * Empty/pending and non-finite values always select unavailableText. Unbound names and
 * invalid arguments remain authoring errors. Only the selected text is evaluated.
 * Text supports the same @v formatting markers as cases(). This checks the supplied
 * metric only; the document must separately establish model equivalence and convergence.
 */
public class NTxFunctionClaimText extends NTxNumericFunction {
    @Override public String name() { return "claim-text"; }
    @Override protected int minArgs() { return 5; }
    @Override protected int maxArgs() { return 5; }
    @Override protected String usage() {
        return "claim-text(value, condition, passText, failText, unavailableText)";
    }
    @Override protected NElement compute(Call c) {
        String condition = c.string(1);
        if (NTxFunctionCases.matches(condition, 0) == null) {
            return c.error("cannot read condition '" + condition + "'");
        }
        NTxNum value = NTxNum.of(c.raw(0));
        switch (value.kind) {
            case PENDING:
                return NElement.ofString(c.string(4));
            case NUMBER:
                if (!Double.isFinite(value.value)) {
                    return NElement.ofString(c.string(4));
                }
                int branch = Boolean.TRUE.equals(NTxFunctionCases.matches(condition, value.value)) ? 2 : 3;
                return NElement.ofString(NTxFunctionCases.fill(c.string(branch), value.value));
            case ERROR_TEXT:
                return NElement.ofString(value.text);
            case UNRESOLVED:
                // A nested metric call may be compiled before a solver publishes its values.
                // Preserve this outer call for the render pass, while still rejecting a bare typo.
                if (c.raw(0).type() == NElementType.NAMED_TUPLE) {
                    return c.unresolved();
                }
                return c.error("unresolved metric: " + value.text);
            default:
                return c.error("invalid metric: " + value.text);
        }
    }
}
