package net.thevpc.ntexup.engine.renderer.special;

import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;

import net.thevpc.ntexup.api.document.style.NTxProp;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.eval.NTxResolutionContext;
import net.thevpc.ntexup.api.eval.NTxVar;
import net.thevpc.nuts.elem.NElement;

public class NTxAssignDefaultRenderer extends NTxDoNothingRenderer {
    public NTxAssignDefaultRenderer() {
        super(NTxNodeType.CTRL_ASSIGN_DEFAULT);
    }

    @Override
    public void renderMain(NTxRendererContext ctx) {
        net.thevpc.ntexup.api.document.node.NTxNode child = ctx.node();
        NTxProp valProp = child.getProperty(NTxPropName.VALUE).orNull();
        NTxProp nameProp = child.getProperty(NTxPropName.NAME).orNull();
        if (valProp != null && nameProp != null) {
            String varName = nameProp.getValue().asStringValue().orNull();
            if (varName != null) {
                NTxResolutionContext p = ctx.parentContext();
                NTxVar v = (p != null ? p : ctx).getVar(varName).orNull();
                boolean pinned = net.thevpc.ntexup.api.document.node.NTxAssign.isPinned(child, varName, ctx.engine());
                if (v == null || pinned) {
                    NElement varExpr = net.thevpc.ntexup.api.document.node.NTxAssign.overriddenValue(child, varName, ctx.engine());
                    NElement evaluatedExpr = ctx.evalExpression(varExpr).orNull();
                    NTxVar var = NTxVar.ofEvaluatedExpression(evaluatedExpr);
                    ctx.setVar(varName, var);
                    if (p != null) {
                        p.setVar(varName, var);
                    }
                    if (v == null && ctx.compiledDocument() != null) {
                        ctx.compiledDocument().dependencyGraph().notifyBindingUpdated(varName);
                    }
                }
            }
        }
    }
}
