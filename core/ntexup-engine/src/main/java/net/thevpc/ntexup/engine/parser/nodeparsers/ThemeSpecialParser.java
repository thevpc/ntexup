package net.thevpc.ntexup.engine.parser.nodeparsers;

import net.thevpc.ntexup.api.document.node.NTxItem;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.eval.NTxResolutionContext;
import net.thevpc.ntexup.api.util.NTxUtils;
import net.thevpc.ntexup.engine.parser.NTxNodeParserBase;
import net.thevpc.ntexup.engine.parser.ctrlnodes.CtrlNTxNodeTheme;
import net.thevpc.nuts.concurrent.NScoredCallable;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NTupleElement;
import net.thevpc.nuts.text.NMsg;

public class ThemeSpecialParser extends NTxNodeParserBase {
    public ThemeSpecialParser() {
        super(true, NTxNodeType.CTRL_THEME);
    }

    @Override
    public NScoredCallable<NTxItem> parseNode(NTxResolutionContext context) {
        NElement tsonElement = context.element();
        if (tsonElement != null && tsonElement.isNamedTuple()) {
            NTupleElement tuple = tsonElement.asTuple().get();
            if (tuple.isNamed("theme")) {
                return NScoredCallable.ofValid(() -> new CtrlNTxNodeTheme(context.source(), tuple.params()));
            }
        }
        return NScoredCallable.ofInvalid(NMsg.ofC("missing theme from %s", NTxUtils.snippet(tsonElement)).asError());
    }

    @Override
    public void compileNode(NTxNode node, NTxResolutionContext context) {
    }
}
