package net.thevpc.ntexup.extension.commonfunctions.i18n;

import net.thevpc.ntexup.api.eval.NTxFunctionCallContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.extension.NTxFunction;
import net.thevpc.ntexup.api.i18n.NTxMessages;
import net.thevpc.nuts.elem.NElement;

/**
 * {@code tl("ar", "key", args...)}: like {@code t}, for one locale chosen by the call, so that a page can show
 * the same message in several languages.
 */
public class NTxFunctionTl implements NTxFunction {
    @Override
    public String name() {
        return "tl";
    }

    @Override
    public NElement invoke(NTxFunctionCallContext args) {
        if (args.checkTooFewArgs(2)) {
            return NElement.ofString("");
        }
        String locale = NTxValue.of(args.arg(0).eval()).asString().orElse(NTxMessages.DEFAULT_LOCALE);
        String key = NTxValue.of(args.arg(1).eval()).asString().orElse("");
        Object[] values = new Object[Math.max(0, args.size() - 2)];
        for (int i = 0; i < values.length; i++) {
            NElement e = args.arg(i + 2).eval();
            NTxValue v = NTxValue.of(e);
            values[i] = e.isNumber() ? (Object) v.asDouble().orElse(0.0) : v.asString().orElse(String.valueOf(e));
        }
        return NElement.ofString(NTxMessages.text(args.scopedContext(), locale, key, values));
    }
}
