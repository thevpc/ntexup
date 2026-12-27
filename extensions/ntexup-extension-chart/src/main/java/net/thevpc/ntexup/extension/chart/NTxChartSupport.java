package net.thevpc.ntexup.extension.chart;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.extension.chart.model.ChartSpec;
import net.thevpc.nuts.elem.NElement;

import java.awt.Color;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

/** Entry points other extensions (plot2d, rf, circuits) use to draw a {@link ChartSpec} in the look of the current node. */
public final class NTxChartSupport {
    private NTxChartSupport() {
    }

    /** Font size, text and grid colours, background and palette from the node and the theme. */
    public static void applyLook(NTxRendererContext ctx, ChartSpec spec, NTxBounds2D box) {
        double h = box.widthY();
        double w = box.widthX();
        boolean explicitFont = ctx.node().getPropertyValue("font-size").isPresent() || ChartDefsProps.prop(ctx, "chart-font-size") != null;
        spec.fontSize = explicitFont ? (ChartDefsProps.prop(ctx, "chart-font-size") != null ? ChartDefsProps.dbl(ctx, "chart-font-size", 12) : ctx.getFontSize()) : Math.max(9, Math.min(44, Math.min(h, w * 0.6) * 0.065));
        if (ctx.getForegroundColor(false) instanceof Color fg) {
            spec.text = fg;
            spec.axisColor = new Color(fg.getRed(), fg.getGreen(), fg.getBlue(), 170);
            spec.gridColor = new Color(fg.getRed(), fg.getGreen(), fg.getBlue(), 38);
        }
        Color bg = NTxValue.of(ChartDefsProps.prop(ctx, "chart-background")).asColor().orNull();
        spec.background = bg;
        NElement dc = ctx.getVarValue("documentColors").orNull();
        if (dc != null && dc.isAnyArray()) {
            for (NElement c : dc.asArray().get().children()) {
                Color cc = NTxValue.of(c).asColor().orNull();
                if (cc != null) {
                    spec.palette.add(cc);
                }
            }
        }
        NElement pal = ChartDefsProps.prop(ctx, "palette");
        if (pal != null) {
            List<Color> explicit = new ArrayList<>();
            NElement pe = ChartDefsProps.ev(ctx, pal);
            if (pe != null && pe.isAnyArray()) {
                for (NElement c : pe.asArray().get().children()) {
                    Color cc = NTxValue.of(c).asColor().orNull();
                    if (cc != null) {
                        explicit.add(cc);
                    }
                }
            }
            if (!explicit.isEmpty()) {
                spec.palette = explicit;
            }
        }
        Color grid = NTxValue.of(ChartDefsProps.prop(ctx, "grid-color")).asColor().orNull();
        if (grid != null) {
            spec.gridColor = grid;
        }
        Color axis = NTxValue.of(ChartDefsProps.prop(ctx, "axis-color")).asColor().orNull();
        if (axis != null) {
            spec.axisColor = axis;
        }
        Color text = NTxValue.of(ChartDefsProps.prop(ctx, "text-color")).asColor().orNull();
        if (text != null) {
            spec.text = text;
        }
    }

    /** Draws the chart (or one of the non-cartesian types) into the node's box. */
    public static void paint(NTxRendererContext ctx, ChartSpec spec, String type, double progress, NTxBounds2D b) {
        Rectangle2D box = new Rectangle2D.Double(b.minX(), b.minY(), b.widthX(), b.widthY());
        if (OtherCharts.handles(type)) {
            double gmin = NTxValue.of(ctx.computePropertyValue("gauge-min").orNull()).asDoubleOrNumber().orElse(0.0);
            double gmax = NTxValue.of(ctx.computePropertyValue("gauge-max").orNull()).asDoubleOrNumber().orElse(100.0);
            double hole = "donut".equals(type) ? NTxValue.of(ctx.computePropertyValue("hole").orNull()).asDoubleOrNumber().orElse(0.55) : 0;
            OtherCharts.paint(ctx.graphics().graphics2D(), box, spec, type, progress, gmin, gmax, hole);
        } else {
            ChartPainter painter = new ChartPainter(spec, progress);
            painter.paint(ctx.graphics().graphics2D(), box);
            for (String note : painter.layoutNotes()) {
                ctx.log(net.thevpc.nuts.text.NMsg.ofC("chart: %s", note).asWarning(), ctx.source());
            }
        }
    }
}
