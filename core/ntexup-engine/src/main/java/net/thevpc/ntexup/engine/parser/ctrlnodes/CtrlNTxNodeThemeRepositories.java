package net.thevpc.ntexup.engine.parser.ctrlnodes;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.nuts.elem.NElement;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * A {@code theme-repositories(...)} declaration. It only configures theme
 * resolution; it produces no rendered output.
 */
public class CtrlNTxNodeThemeRepositories extends CtrlNTxNodeBase implements Cloneable {
    private List<NElement> __args = new ArrayList<>();

    public CtrlNTxNodeThemeRepositories(NTxSource source, List<NElement> __args) {
        super(NTxNodeType.CTRL_THEME_REPOSITORIES, source);
        this.__args.addAll(__args);
    }

    public List<NElement> getCallArgs() {
        return __args;
    }

    @Override
    public NTxNode copy() {
        CtrlNTxNodeThemeRepositories c = new CtrlNTxNodeThemeRepositories(source(), __args);
        copyTo(c);
        return c;
    }

    @Override
    public NTxNode copyTo(NTxNode other) {
        super.copyTo(other);
        if (other instanceof CtrlNTxNodeThemeRepositories) {
            CtrlNTxNodeThemeRepositories oc = (CtrlNTxNodeThemeRepositories) other;
            oc.__args = new ArrayList<>(__args);
        }
        return this;
    }

    public CtrlNTxNodeThemeRepositories setArgs(List<NElement> __args) {
        this.__args = __args;
        return this;
    }

    @Override
    public String toString() {
        return "ThemeRepositories(" +
                __args.stream().map(Object::toString).collect(Collectors.joining(", ")) +
                ')';
    }
}
