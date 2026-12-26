package net.thevpc.ntexup.engine.eval;

import net.thevpc.ntexup.api.document.style.DefaultNTxStyleRule;
import net.thevpc.ntexup.api.document.style.NTxProp;
import net.thevpc.ntexup.api.document.style.NTxStyleRule;
import net.thevpc.ntexup.api.eval.NTxResolutionContext;
import net.thevpc.nuts.elem.NElement;

import java.util.ArrayList;
import java.util.List;

/**
 * Reusable theme values. A theme value is an ordinary variable of the scope that declares it
 * ({@code accent = "#075985"}, or {@code accent := "#075985"} for an overridable default) and
 * {@code token("accent")} reads it. Style declarations are stored unevaluated, so a rule that calls
 * {@code token(...)} is resolved once, when the rule is compiled, against the variables visible where the
 * rule is declared. Everything else in a rule is left untouched, which keeps the meaning of bare words such
 * as {@code center} or {@code red} unchanged.
 */
public final class NTxThemeValues {
    public static final String FUNCTION_NAME = "token";
    private static final String CALL_MARK = FUNCTION_NAME + "(";

    private NTxThemeValues() {
    }

    /**
     * @return the rule itself when it does not use {@code token(...)}, otherwise a copy whose declarations
     * were evaluated in {@code context}. A declaration that evaluates to null (a missing value without
     * fallback) is dropped so that the next candidate in the cascade applies.
     */
    public static NTxStyleRule resolve(NTxStyleRule rule, NTxResolutionContext context) {
        if (!(rule instanceof DefaultNTxStyleRule) || context == null) {
            return rule;
        }
        List<NTxProp> props = rule.styles().toList();
        boolean any = false;
        for (NTxProp p : props) {
            if (usesToken(p.getValue())) {
                any = true;
                break;
            }
        }
        if (!any) {
            return rule;
        }
        List<NTxProp> resolved = new ArrayList<>(props.size());
        for (NTxProp p : props) {
            if (!usesToken(p.getValue())) {
                resolved.add(p);
                continue;
            }
            NElement value = context.evalExpression(p.getValue()).orNull();
            if (value != null && !value.isNull()) {
                resolved.add(new NTxProp(p.getName(), value, p.parent()));
            }
        }
        DefaultNTxStyleRule d = (DefaultNTxStyleRule) rule;
        return DefaultNTxStyleRule.of(d.parent(), d.source(), d.selector(), resolved.toArray(new NTxProp[0]));
    }

    private static boolean usesToken(NElement value) {
        return value != null && value.toString().contains(CALL_MARK);
    }
}
