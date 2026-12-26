package net.thevpc.ntexup.engine.base.functions.general;

import net.thevpc.ntexup.api.eval.NTxFunctionCallContext;
import net.thevpc.ntexup.api.eval.NTxResolutionContext;
import net.thevpc.ntexup.api.extension.NTxFunction;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.text.NMsg;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code chunks(array, n)}: the array cut into consecutive arrays of at most {@code n} items, in order. Meant for
 * paging, e.g. {@code for (part: chunks(rows, 10)) { page { table(header-data: h, data: part) } }}.
 */
public class NTxFunctionChunks implements NTxFunction {
    @Override
    public String name() {
        return "chunks";
    }

    @Override
    public NElement invoke(NTxFunctionCallContext args) {
        NTxResolutionContext context = args.scopedContext();
        if (args.size() != 2) {
            context.log(NMsg.ofC("chunks() expects an array and a chunk size, found %s argument(s)", args.size()).asSevere(), context.source());
            return NElement.ofArray();
        }
        NElement array = args.evalArg(0);
        int size = args.evalArg(1).asIntValue().orElse(0);
        if (array == null || !array.isListContainer() || array.isNamed()) {
            context.log(NMsg.ofC("chunks() expects an array as its first argument, found %s", array).asSevere(), context.source());
            return NElement.ofArray();
        }
        if (size <= 0) {
            context.log(NMsg.ofC("chunks() expects a chunk size of at least 1, found %s", size).asSevere(), context.source());
            return NElement.ofArray();
        }
        List<NElement> items = array.asListContainer().get().children();
        List<NElement> chunks = new ArrayList<>();
        for (int i = 0; i < items.size(); i += size) {
            chunks.add(NElement.ofArray(items.subList(i, Math.min(items.size(), i + size)).toArray(new NElement[0])));
        }
        return NElement.ofArray(chunks.toArray(new NElement[0]));
    }
}
