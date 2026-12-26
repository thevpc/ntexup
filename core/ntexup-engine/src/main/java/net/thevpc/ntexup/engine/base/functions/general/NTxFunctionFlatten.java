package net.thevpc.ntexup.engine.base.functions.general;

import net.thevpc.ntexup.api.eval.NTxFunctionCallContext;
import net.thevpc.ntexup.api.eval.NTxResolutionContext;
import net.thevpc.ntexup.api.extension.NTxFunction;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.text.NMsg;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code flatten(array)}: one level of nesting removed, {@code [[a, b], [c]]} becomes {@code [a, b, c]}. Items that
 * are not arrays are kept. The partner of {@code chunks}: chunk a list of row groups, then flatten each chunk back
 * into rows.
 */
public class NTxFunctionFlatten implements NTxFunction {
    @Override
    public String name() {
        return "flatten";
    }

    @Override
    public NElement invoke(NTxFunctionCallContext args) {
        NTxResolutionContext context = args.scopedContext();
        if (args.size() != 1) {
            context.log(NMsg.ofC("flatten() expects one array, found %s argument(s)", args.size()).asSevere(), context.source());
            return NElement.ofArray();
        }
        NElement array = args.evalArg(0);
        if (array == null || !array.isListContainer() || array.isNamed()) {
            context.log(NMsg.ofC("flatten() expects an array, found %s", array).asSevere(), context.source());
            return NElement.ofArray();
        }
        List<NElement> out = new ArrayList<>();
        for (NElement item : array.asListContainer().get().children()) {
            if (item.isListContainer() && !item.isNamed()) {
                out.addAll(item.asListContainer().get().children());
            } else {
                out.add(item);
            }
        }
        return NElement.ofArray(out.toArray(new NElement[0]));
    }
}
