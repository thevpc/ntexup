package net.thevpc.ntexup.extension.plot2d;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.extension.plot2d.model.NTxDrawContext;
import net.thevpc.ntexup.extension.plot2d.model.NTxPlot2DData;
import net.thevpc.ntexup.extension.plot2d.model.NTxPlotType;
import net.thevpc.nuts.util.NStringUtils;
import org.jfree.chart.JFreeChart;
import org.jfree.chart.axis.NumberAxis;
import org.jfree.chart.plot.DrawingSupplier;
import org.jfree.chart.plot.XYPlot;
import org.jfree.chart.renderer.xy.*;
import org.jfree.data.xy.XYSeries;
import org.jfree.data.xy.XYSeriesCollection;

import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;

public class NTxJFreeChartHelper {
    static void drawCurves(NTxNode p, NTxRendererContext rendererContext, NTxDrawContext drawContext){
        NTxBounds2D bounds = rendererContext.selfBounds2D();
        XYSeriesCollection dataset = new XYSeriesCollection();
        for (int j = 0; j < drawContext.allData.size(); j++) {
            NTxPlot2DData pd = drawContext.allData.get(j);
            XYSeries series = new XYSeries(NStringUtils.firstNonBlankStripped(pd.title, "Curve " + (j+1)));
            if (!pd.pending && pd.xx != null) {
                double[] yy2 = pd.animatedYY(rendererContext);
                for (int i = 0; i < pd.xx.length; i++) {
                    series.add(pd.xx[i], yy2[i]);
                }
            }
            dataset.addSeries(series);
        }


        NumberAxis xAxis = new NumberAxis(NStringUtils.firstNonBlankStripped(drawContext.xLabel,"X"));
        xAxis.setAutoRangeIncludesZero(false);
        NumberAxis yAxis = new NumberAxis(NStringUtils.firstNonBlankStripped(drawContext.yLabel,"Y"));
        yAxis.setAutoRange(false); // disable auto-scaling
        if(drawContext.gridMaxY<=drawContext.gridMinY){
            drawContext.gridMaxY=drawContext.gridMinY+1E-9;
        }
        yAxis.setRange(drawContext.gridMinY, drawContext.gridMaxY); // fixed min/max
        XYPlot plot = new XYPlot();
        plot.setRangeAxis(yAxis);
        plot.setDomainAxis(xAxis);


        DrawingSupplier supplier = plot.getDrawingSupplier();

        plot.setBackgroundPaint(null);       // plot area
        plot.setOutlinePaint(null);          // remove plot border
        for (int i = 0; i < drawContext.allData.size(); i++) {
            NTxPlot2DData pd = drawContext.allData.get(i);
            if(pd.pld.plotType== NTxPlotType.CURVE) {
                XYSeriesCollection dataset2 = new XYSeriesCollection();
                XYSeries series = new XYSeries(NStringUtils.firstNonBlankStripped(pd.title, "Curve " + (i+1)));
                if (!pd.pending && pd.xx != null) {
                    double[] yy2 = pd.animatedYY(rendererContext);
                    for (int jx = 0; jx < pd.xx.length; jx++) {
                        series.add(pd.xx[jx], yy2[jx]);
                    }
                }
                dataset2.addSeries(series);
                plot.setDataset(i, dataset2);
                XYLineAndShapeRenderer renderer = new XYLineAndShapeRenderer(true, pd.lineShapes);
                //XYLineAndShapeRenderer renderer = new GradientXYLineAndShapeRenderer(pd, dataset, drawContext);

                plot.setRenderer(i, renderer);
            }else if(pd.pld.plotType== NTxPlotType.BAR){
                XYSeriesCollection dataset2 = new XYSeriesCollection();
                XYSeries series = new XYSeries(NStringUtils.firstNonBlankStripped(pd.title, "Bar " + (i+1)));
                if (!pd.pending && pd.xx != null) {
                    double[] yy2 = pd.animatedYY(rendererContext);
                    for (int jx = 0; jx < pd.xx.length; jx++) {
                        series.add(pd.xx[jx], yy2[jx]);
                    }
                }
                dataset2.addSeries(series);
                plot.setDataset(i, dataset2);
                plot.setRenderer(i, new XYBarRenderer());
            }else if(pd.pld.plotType== NTxPlotType.AREA){
                XYSeriesCollection dataset2 = new XYSeriesCollection();
                XYSeries series = new XYSeries(NStringUtils.firstNonBlankStripped(pd.title, "Area " + (i+1)));
                double[] yy2 = pd.animatedYY(rendererContext);
                for (int jx = 0; jx < pd.xx.length; jx++) {
                    series.add(pd.xx[jx], yy2[jx]);
                }
                dataset2.addSeries(series);
                plot.setDataset(i, dataset2);
                //XYAreaRenderer renderer = new GradientXYAreaRenderer(drawContext.gridMinY,drawContext.gridMaxY);
                XYAreaRenderer renderer = new XYAreaRenderer();
                plot.setRenderer(i, renderer);
            }

            // each curve owns its renderer (index i) holding a single series (index 0):
            // an explicit color/stroke wins, otherwise the next palette paint is used
            java.awt.Paint nextPaint = supplier.getNextPaint();
            XYItemRenderer seriesRenderer = plot.getRenderer(i);
            seriesRenderer.setSeriesPaint(0, pd.pld.color != null && pd.color != null ? pd.color : nextPaint);
            if (pd.pld.stroke != null && pd.stroke != null) {
                seriesRenderer.setSeriesStroke(0, pd.stroke);
            }
        }
        // Create chart

        JFreeChart chart = new JFreeChart(NStringUtils.firstNonBlankStripped(drawContext.title,null),
                JFreeChart.DEFAULT_TITLE_FONT,
                plot,
                drawContext.legend);

//        JFreeChart chart = ChartFactory.createXYLineChart(
//                null,
//                "X",
//                "Y",
//                plot,
//                PlotOrientation.VERTICAL,
//                true,
//                true,
//                false
//        );
        chart.setBackgroundPaint(null);      // chart area

        chart.draw(rendererContext.graphics().graphics2D(), new Rectangle2D.Double(bounds.minX(),bounds.minY(),bounds.widthX(),bounds.widthY()));
        drawPendingNotice(rendererContext, drawContext);
    }

    /**
     * A curve still waiting on its solver has no points, and its legend entry alone is
     * too small to tell a running solver from a broken one, so say so over the plot.
     */
    private static void drawPendingNotice(NTxRendererContext rendererContext, NTxDrawContext drawContext) {
        boolean anyPending = false;
        List<String> names = new ArrayList<>();
        for (NTxPlot2DData pd : drawContext.allData) {
            if (pd.pending) {
                anyPending = true;
                String name = pd.title == null ? "" : pd.title.replace("(pending...)", "").replace("pending...", "").trim();
                if (!name.isEmpty()) {
                    names.add(name);
                }
            }
        }
        if (!anyPending) {
            return;
        }
        rendererContext.drawPendingLabel(names.isEmpty() ? "Computing..." : "Computing " + String.join(", ", names) + "...");
    }

}
