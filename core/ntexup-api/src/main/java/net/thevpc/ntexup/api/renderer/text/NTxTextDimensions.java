package net.thevpc.ntexup.api.renderer.text;

import net.thevpc.ntexup.api.document.elem2d.NTxElemNumber2;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.util.NOptional;

/** Resolve the same explicit box for line wrapping and final text placement. */
public record NTxTextDimensions(NOptional<Double> width, NOptional<Double> height) {
    public static NTxTextDimensions resolve(NTxRendererContext ctx) {
        NElement w = ctx.computePropertyValue(NTxPropName.WIDTH).orNull();
        NElement h = ctx.computePropertyValue(NTxPropName.HEIGHT).orNull();
        if (w == null || h == null) {
            NTxElemNumber2 size = NTxValue.of(ctx.computePropertyValue(NTxPropName.SIZE).orNull())
                    .asNNumberElement2Or1OrHAlign().orNull();
            if (size != null) {
                if (w == null) {
                    w = size.getX();
                }
                if (h == null) {
                    h = size.getY();
                }
            }
        }
        return new NTxTextDimensions(ctx.sizeRef().x(w), ctx.sizeRef().y(h));
    }
}
