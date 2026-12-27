package net.thevpc.ntexup.extension.plot2d;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.extension.chart.NTxChartSupport;
import net.thevpc.ntexup.extension.chart.model.ChartSeries;
import net.thevpc.ntexup.extension.chart.model.ChartSpec;
import net.thevpc.ntexup.extension.plot2d.model.NTxDrawContext;
import net.thevpc.ntexup.extension.plot2d.model.NTxPlot2DData;

import java.awt.BasicStroke;

/**
 * Draws a {@code plot2d} through the chart layer: the sampled curves, areas and bars become chart series, so they
 * share axes, theme colours, legend and motion with {@code chart}. {@code engine: jfreechart} keeps the old drawing.
 */
final class NTxChartBridge {
    private NTxChartBridge() {
    }

    static void draw(NTxRendererContext ctx, NTxDrawContext dc) {
        NTxBounds2D b = ctx.selfBounds2D();
        if (b == null || b.minX() == null || b.widthX() == null || b.widthX() <= 0 || b.widthY() <= 0 || ctx.isDry()) {
            return;
        }
        ChartSpec spec = new ChartSpec();
        spec.title = dc.title;
        spec.x.label = dc.xLabel;
        spec.y.label = dc.yLabel;
        spec.legend = dc.legend ? "top" : "none";
        NTxChartSupport.applyLook(ctx, spec, b);
        int n = 0;
        for (NTxPlot2DData d : dc.allData) {
            n++;
            if (d.pending || d.xx == null || d.yy == null) {
                continue;
            }
            ChartSeries s = new ChartSeries();
            s.name = d.title != null ? d.title : (dc.allData.size() > 1 ? "Curve " + n : null);
            s.x = d.xx;
            s.y = d.yy;
            s.color = d.color != null && !java.awt.Color.black.equals(d.color) ? d.color : null;
            if (d.stroke instanceof BasicStroke bs) {
                s.width = bs.getLineWidth();
            }
            s.marker = "none";
            switch (d.pld.plotType) {
                case AREA -> s.kind = ChartSeries.Kind.AREA;
                case BAR -> s.kind = ChartSeries.Kind.BAR;
                default -> s.kind = ChartSeries.Kind.LINE;
            }
            spec.series.add(s);
        }
        double progress = 1;
        if (ctx.isAnimate()) {
            long ms = ctx.pageLifecycle().isPresent() && ctx.pageLifecycle().get().isShowing() ? ctx.pageLifecycle().get().showElapsedMillis() : 500;
            progress = Math.min(1, ms / 500.0);
            if (progress < 1) {
                ctx.requestFrame();
            }
        }
        NTxChartSupport.paint(ctx, spec, "line", progress, b);
    }
}
