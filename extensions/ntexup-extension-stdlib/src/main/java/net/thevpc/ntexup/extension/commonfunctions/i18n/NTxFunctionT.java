package net.thevpc.ntexup.extension.commonfunctions.i18n;

import net.thevpc.ntexup.api.eval.NTxFunctionCallContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.extension.NTxFunction;
import net.thevpc.ntexup.api.i18n.NTxMessages;
import net.thevpc.nuts.elem.NElement;

/**
 * {@code t("key", args...)}: the message of {@code key} in the deck's locale, {@code {0}}, {@code {1}}
 * replaced by the arguments. See {@link NTxMessages} for where messages are looked up.
 */
public class NTxFunctionT implements NTxFunction {
    @Override
    public String name() {
        return "t";
    }

    @Override
    public NElement invoke(NTxFunctionCallContext args) {
        if (args.checkTooFewArgs(1)) {
            return NElement.ofString("");
        }
        String key = NTxValue.of(args.arg(0).eval()).asString().orElse("");
        Object[] values = new Object[Math.max(0, args.size() - 1)];
        for (int i = 0; i < values.length; i++) {
            NElement e = args.arg(i + 1).eval();
            NTxValue v = NTxValue.of(e);
            values[i] = e.isNumber() ? (Object) v.asDouble().orElse(0.0) : v.asString().orElse(String.valueOf(e));
        }
        var ctx = args.scopedContext();
        return NElement.ofString(NTxMessages.text(ctx, NTxMessages.locale(ctx), key, values));
    }
}
