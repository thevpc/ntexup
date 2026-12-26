package net.thevpc.ntexup.engine.base.functions.general;

import net.thevpc.ntexup.api.eval.NTxFunctionCallContext;
import net.thevpc.ntexup.api.eval.NTxResolutionContext;
import net.thevpc.ntexup.api.eval.NTxVar;
import net.thevpc.ntexup.api.extension.NTxFunction;
import net.thevpc.ntexup.engine.eval.NTxThemeValues;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.nuts.util.NOptional;

/**
 * {@code token("name")} or {@code token("name", fallback)}: reads a reusable theme value, which is an
 * ordinary variable of the scope where the call is evaluated. A missing value yields the fallback when
 * one is given. Otherwise a warning is logged and the result is null, which makes a style declaration
 * or property that uses it fall back to the next candidate.
 */
public class NTxFunctionToken implements NTxFunction {
    @Override
    public String name() {
        return NTxThemeValues.FUNCTION_NAME;
    }

    @Override
    public NElement invoke(NTxFunctionCallContext args) {
        NTxResolutionContext context = args.scopedContext();
        if (args.size() < 1 || args.size() > 2) {
            context.log(NMsg.ofC("token() expects a value name and an optional fallback, found %s argument(s)", args.size()).asSevere(), context.source());
            return NElement.ofNull();
        }
        String name = args.evalArg(0).asStringValue().orNull();
        if (name == null || name.isEmpty()) {
            context.log(NMsg.ofC("token() expects the value name as a non empty string").asSevere(), context.source());
            return NElement.ofNull();
        }
        NOptional<NTxVar> v = context.getVar(name);
        if (v.isPresent()) {
            NElement value = v.get().get();
            if (value != null && !value.isNull()) {
                return value;
            }
        }
        if (args.size() == 2) {
            return args.evalArg(1);
        }
        context.log(NMsg.ofC("theme value '%s' is not defined (and token() has no fallback)", name).asWarning(), context.source());
        return NElement.ofNull();
    }
}
