package net.thevpc.ntexup.engine.parser.ctrlnodes;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.nuts.elem.NElement;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * A {@code theme(...)} declaration. It is compiled like an include, but the
 * path is resolved through the document's ordered repositories.
 */
public class CtrlNTxNodeTheme extends CtrlNTxNodeBase implements Cloneable {
    private List<NElement> __args = new ArrayList<>();

    public CtrlNTxNodeTheme(NTxSource source, List<NElement> __args) {
        super(NTxNodeType.CTRL_THEME, source);
        this.__args.addAll(__args);
    }

    public List<NElement> getCallArgs() {
        return __args;
    }

    @Override
    public NTxNode copy() {
        CtrlNTxNodeTheme c = new CtrlNTxNodeTheme(source(), __args);
        copyTo(c);
        return c;
    }

    @Override
    public NTxNode copyTo(NTxNode other) {
        super.copyTo(other);
        if (other instanceof CtrlNTxNodeTheme) {
            CtrlNTxNodeTheme oc = (CtrlNTxNodeTheme) other;
            oc.__args = new ArrayList<>(__args);
        }
        return this;
    }

    public CtrlNTxNodeTheme setArgs(List<NElement> __args) {
        this.__args = __args;
        return this;
    }

    @Override
    public String toString() {
        return "Theme(" +
                __args.stream().map(Object::toString).collect(Collectors.joining(", ")) +
                ')';
    }
}
