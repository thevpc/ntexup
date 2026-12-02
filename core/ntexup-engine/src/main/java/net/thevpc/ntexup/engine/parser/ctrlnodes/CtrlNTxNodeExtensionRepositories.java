package net.thevpc.ntexup.engine.parser.ctrlnodes;

import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.nuts.elem.NElement;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

/**
 * An {@code extension-repositories(...)} declaration. It configures the Nuts
 * workspace repositories used by later {@code import(...)} declarations.
 */
public class CtrlNTxNodeExtensionRepositories extends CtrlNTxNodeBase implements Cloneable {
    private List<NElement> __args = new ArrayList<>();

    public CtrlNTxNodeExtensionRepositories(NTxSource source, List<NElement> __args) {
        super(NTxNodeType.CTRL_EXTENSION_REPOSITORIES, source);
        this.__args.addAll(__args);
    }

    public List<NElement> getCallArgs() {
        return __args;
    }

    @Override
    public NTxNode copy() {
        CtrlNTxNodeExtensionRepositories c = new CtrlNTxNodeExtensionRepositories(source(), __args);
        copyTo(c);
        return c;
    }

    @Override
    public NTxNode copyTo(NTxNode other) {
        super.copyTo(other);
        if (other instanceof CtrlNTxNodeExtensionRepositories) {
            CtrlNTxNodeExtensionRepositories oc = (CtrlNTxNodeExtensionRepositories) other;
            oc.__args = new ArrayList<>(__args);
        }
        return this;
    }

    public CtrlNTxNodeExtensionRepositories setArgs(List<NElement> __args) {
        this.__args = __args;
        return this;
    }

    @Override
    public String toString() {
        return "ExtensionRepositories(" +
                __args.stream().map(Object::toString).collect(Collectors.joining(", ")) +
                ')';
    }
}
