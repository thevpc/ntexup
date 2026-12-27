package net.thevpc.ntexup.extension.chart;

import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.nuts.elem.NElement;

/** Property readers shared by the chart code. */
final class ChartDefsProps {
    private ChartDefsProps() {
    }

    static NElement prop(NTxRendererContext ctx, String name) {
        return ctx.computePropertyValue(name).orNull();
    }

    static double dbl(NTxRendererContext ctx, String name, double def) {
        NElement e = prop(ctx, name);
        return e == null ? def : NTxValue.of(e).asDoubleOrNumber().orElse(def);
    }

    static NElement ev(NTxRendererContext ctx, NElement e) {
        return e == null ? null : ctx.evalExpression(e).orElse(e);
    }
}
