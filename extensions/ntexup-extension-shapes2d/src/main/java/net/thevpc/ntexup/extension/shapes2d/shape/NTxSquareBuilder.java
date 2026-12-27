package net.thevpc.ntexup.extension.shapes2d.shape;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.elem2d.NTxDouble2;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.document.style.NTxProperties;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.renderer.NTxGraphics;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.util.NTxUtils;

public class NTxSquareBuilder implements NTxNodeBuilder {
    private NTxProperties defaultStyles = new NTxProperties();

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext
                .id(NTxNodeType.SQUARE)
                .parseParam().matchesNamedPair(NTxPropName.ROUND_CORNER, NTxPropName.THREED, NTxPropName.RAISED).asFlags().then()
                .renderComponent(this::renderMain)
                // a regular shape keeps its proportions (like circle) unless the author
                // sets preserve-aspect-ratio explicitly
                .initializeNodeAction(NTxPolygonHelper::defaultPreserveAspectRatio)
        ;
    }


    public void renderMain(NTxRendererContext rendererContext) {
        rendererContext = rendererContext.withDefaultStyles(defaultStyles);
        NTxNode node = rendererContext.node();
        NTxBounds2D b = rendererContext.selfBounds2D();
        double x = b.minX();
        double y = b.minY();
        NTxGraphics g = rendererContext.graphics();
        Boolean threeD = rendererContext.get3D();
        Boolean raised = rendererContext.getRaised();
        if (raised != null) {
            if (threeD == null) {
                threeD = true;
            }
        }
        NTxDouble2 roundCorners = rendererContext.getRoundCornerArcs();
        boolean round = roundCorners != null;
        boolean d3 = threeD == null ? false : threeD;
        if (!rendererContext.isDry()) {
            int ww = NTxUtils.intOf(b.widthX());
            int hh = NTxUtils.intOf(b.widthY());
            ww = Math.min(ww, hh);
            hh = ww;
            int finalWw = ww;
            int finalHh = hh;
            if (!round && !d3) {
                boolean someBG = false;
                if (someBG = rendererContext.applyBackgroundColor()) {
                    g.fillRect((int) x, (int) y, ww, hh);
                }
                if (!rendererContext.isDrawContour() && rendererContext.applyContourColor(!someBG)) {
                    rendererContext.withStroke(() -> {
                        g.drawRect((int) x, (int) y, finalWw, finalHh);
                    });
                }
            } else if (round) {
                double cx = NTxUtils.doubleOf(roundCorners.getX()) / 100 * rendererContext.globalBounds2D().widthX();
                double cy = NTxUtils.doubleOf(roundCorners.getY()) / 100 * rendererContext.globalBounds2D().widthY();
                boolean someBG = false;
                if (someBG = rendererContext.applyBackgroundColor()) {
                    g.fillRoundRect((int) x, (int) y, ww, hh, (int) cx, (int) cy);
                }
                if (!rendererContext.isDrawContour() && rendererContext.applyContourColor(!someBG)) {
                    rendererContext.withStroke(() -> {
                        g.drawRoundRect((int) x, (int) y, finalWw, finalHh, (int) cx, (int) cy);
                    });
                }
            } else if (threeD) {
                boolean someBG = false;
                if (someBG = rendererContext.applyBackgroundColor()) {
                    g.fill3DRect((int) x, (int) y, ww, hh, raised != null && raised);
                }
                if (!rendererContext.isDrawContour() && rendererContext.applyContourColor(!someBG)) {
                    rendererContext.withStroke(() -> {
                        g.draw3DRect((int) x, (int) y, finalWw, finalHh, raised != null && raised);
                    });
                }
            }
        }
        if (!node.children().isEmpty()) {
            net.thevpc.ntexup.api.document.elem2d.NTxMargin padding = net.thevpc.ntexup.api.eval.NTxValueByName.getPadding(rendererContext);
            double padLeft = padding == null ? 0 : padding.getLeft();
            double padTop = padding == null ? 0 : padding.getTop();
            double padRight = padding == null ? 0 : padding.getRight();
            double padBottom = padding == null ? 0 : padding.getBottom();
            int ww = NTxUtils.intOf(b.widthX());
            int hh = NTxUtils.intOf(b.widthY());
            ww = Math.min(ww, hh);
            hh = ww;
            NTxBounds2D sqBounds = NTxBounds2D.ofWidth(x, y, ww, hh);
            NTxBounds2D innerBounds = (padLeft == 0 && padTop == 0 && padRight == 0 && padBottom == 0)
                    ? sqBounds
                    : NTxBounds2D.ofWidth(
                            sqBounds.minX() + padLeft,
                            sqBounds.minY() + padTop,
                            Math.max(0, sqBounds.widthX() - padLeft - padRight),
                            Math.max(0, sqBounds.widthY() - padTop - padBottom)
                    );
            for (NTxNode child : node.children()) {
                NTxRendererContext ctx3 = rendererContext.resolveNode(child, innerBounds);
                if (ctx3.isVisible()) {
                    ctx3.render();
                }
            }
        }
        rendererContext.drawContour();
    }
}
