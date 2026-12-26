package net.thevpc.ntexup.extension.shapes2d.line;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.elem2d.NTxPoint2D;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.renderer.NTxGraphics;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;

import java.awt.*;
import java.awt.geom.GeneralPath;


/**
 *
 */
public class NTxArrowBuilder implements NTxNodeBuilder {

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext
                .id(NTxNodeType.ARROW)
                .parseParam().matchesNamedPair(NTxPropName.WIDTH, NTxPropName.HEIGHT,"base","hat").end()
                .renderComponent(this::render)
                ;
    }


    public void render(NTxRendererContext rendererContext) {
        NTxBounds2D b = rendererContext.selfBounds2D();
        double x = b.minX();
        double y = b.minY();
        double width = b.widthX();
        double height = b.widthY();

        Paint color = rendererContext.getLineColor(true);
        NTxPoint2D base = dimensions(rendererContext, "base", 80, 20);
        NTxPoint2D hat = dimensions(rendererContext, "hat", 0, 15);
        double baseHeight = base.y * height / 100.0;
        double baseWidth = base.x * width / 100.0;
        double hatHeight = (hat.y < 0 ? 15 : hat.y) * height / 100.0;
        double hatWidth = Math.max(0, hat.x) * width / 100.0;

        NTxGraphics g = rendererContext.graphics();
        g.setPaint(color);
        GeneralPath arrow = new GeneralPath();
        arrow.moveTo(x, y+height/2);
        arrow.lineTo(x, y+height/2-baseHeight/2);
        arrow.lineTo(x+baseWidth, y+height/2-baseHeight/2);
        arrow.lineTo(x+baseWidth-hatWidth, y+height/2-baseHeight/2-hatHeight);
        arrow.lineTo(x+width, y+height/2);
        arrow.lineTo(x+baseWidth-hatWidth, y+height/2+baseHeight/2+hatHeight);
        arrow.lineTo(x+baseWidth, y+height/2+baseHeight/2);
        arrow.lineTo(x, y+height/2+baseHeight/2);
        arrow.closePath();
        g.draw(arrow);
        g.fill(arrow);
        rendererContext.drawContour();
    }

    private static NTxPoint2D dimensions(NTxRendererContext ctx, String name, double defaultX, double defaultY) {
        NTxValue value = NTxValue.of(ctx.computePropertyValue(name));
        NTxPoint2D point = value.asPoint2D().orNull();
        if (point != null) {
            return point;
        }
        Double scalar = value.asDouble().orNull();
        return scalar == null ? new NTxPoint2D(defaultX, defaultY) : new NTxPoint2D(scalar, scalar);
    }
}
