package net.thevpc.ntexup.extension.chart;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.parser.NTxAllArgumentReader;
import net.thevpc.ntexup.api.renderer.NTxRenderDump;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.renderer.NTxReveal;
import net.thevpc.ntexup.extension.chart.model.ChartSpec;
import net.thevpc.nuts.elem.NElement;

import java.awt.Color;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

/**
 * {@code chart(...)}: line, step, smooth, area, bar (grouped, stacked, horizontal), scatter and bubble series on
 * linear, log, time or category axes, with reference lines, trends, error bars and a legend. Drawn from engine
 * primitives, so classes, theme colours, reveal cues and layout checks apply to it like to any other node.
 */
public class NTxChartBuilder implements NTxNodeBuilder {
    public static final String NODE = "chart";

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(NODE)
                .parseParam().matchesAny().end()
                .processChildren(this::processChildren)
                .renderComponent(this::render);
    }

    private void processChildren(NTxAllArgumentReader info, NTxNodeBuilderContext buildContext) {
        info.node().setUserObject("chart-def", ChartDefs.load(info.element(), buildContext));
    }

    private void render(NTxRendererContext ctx) {
        NTxNode node = ctx.node();
        NTxBounds2D b = ctx.selfBounds2D();
        if (b == null || b.minX() == null || b.minY() == null || b.widthX() == null || b.widthY() == null || b.widthX() <= 0 || b.widthY() <= 0) {
            return;
        }
        @SuppressWarnings("unchecked")
        List<ChartDefs.SeriesDef> defs = (List<ChartDefs.SeriesDef>) node.getUserObject("chart-def").orNull();
        ChartSpec spec = ChartDefs.build(ctx, defs == null ? new ArrayList<>() : defs, b);
        NTxRenderDump dump = ctx.renderDump().orNull();
        if (dump != null) {
            dump.dump(ctx, "model", ChartDefs.toDump(spec));
        }
        if (ctx.isDry()) {
            return;
        }
        double progress = progress(ctx);
        String type = NTxValue.of(ctx.computePropertyValue("type").orNull()).asStringOrName().orElse("line").toLowerCase(java.util.Locale.ROOT);
        NTxChartSupport.paint(ctx, spec, type, progress, b);
        if (progress < 1) {
            ctx.requestAnimationFrame(true);
        }
    }

    /** Marks grow over {@code grow-duration} seconds after the chart's click group (instantly when 0 or static). */
    private double progress(NTxRendererContext ctx) {
        double duration = NTxValue.of(ctx.computePropertyValue("grow-duration").orNull()).asDoubleOrNumber().orElse(0.0);
        if (duration <= 0 || !ctx.isAnimate() || NTxReveal.motion(ctx) != NTxReveal.Motion.FULL) {
            return 1;
        }
        double local = NTxReveal.localSeconds(ctx);
        if (local < 0) {
            return 0;
        }
        if (Double.isInfinite(local)) {
            return 1;
        }
        double t = Math.min(1, local / duration);
        return 1 - (1 - t) * (1 - t);
    }

    static Color toColor(NElement e) {
        return e == null ? null : NTxValue.of(e).asColor().orNull();
    }
}
