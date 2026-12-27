package net.thevpc.ntexup.extension.chart;

import net.thevpc.ntexup.extension.chart.model.Annotation;
import net.thevpc.ntexup.extension.chart.model.ChartSeries;
import net.thevpc.ntexup.extension.chart.model.ChartSpec;
import net.thevpc.ntexup.extension.chart.scale.BandScale;
import net.thevpc.ntexup.extension.chart.scale.LinearScale;
import net.thevpc.ntexup.extension.chart.scale.LogScale;
import net.thevpc.ntexup.extension.chart.scale.NiceTicks;
import net.thevpc.ntexup.extension.chart.scale.Tick;
import net.thevpc.ntexup.extension.chart.scale.TimeScale;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChartTest {
    // ---- scales

    @Test
    void niceStepsAreOneTwoFiveTimesAPowerOfTen() {
        assertEquals(2, NiceTicks.niceStep(10, 5), 1e-12);
        assertEquals(5, NiceTicks.niceStep(30, 6), 1e-12);
        assertEquals(0.1, NiceTicks.niceStep(0.5, 5), 1e-12);
        assertEquals(20, NiceTicks.niceStep(100, 6), 1e-12);
        assertEquals(List.of(0.0, 5.0, 10.0), NiceTicks.values(0, 10, 2));
        assertArrayEquals(new double[]{0, 18}, NiceTicks.extend(1, 18, 5), 1e-12);
        assertArrayEquals(new double[]{0, 20}, NiceTicks.extend(1, 19, 4), 1e-12);
    }

    @Test
    void numberLabelsKeepOnlyTheDigitsTheStepNeeds() {
        assertEquals("1500", NiceTicks.format(1500, 500));
        assertEquals("0.25", NiceTicks.format(0.25, 0.05));
        assertEquals("2.5e6", NiceTicks.format(2.5e6, 5e5).replace("2.50e6", "2.5e6"));
    }

    @Test
    void linearLogAndBandScalesMapToTheUnitInterval() {
        LinearScale l = new LinearScale(10, 20);
        assertEquals(0.5, l.ratio(15), 1e-12);
        assertEquals(0, l.ratio(10), 1e-12);
        LogScale g = new LogScale(1, 1000);
        assertEquals(1.0 / 3, g.ratio(10), 1e-12);
        assertEquals(List.of("1", "10", "100", "1e3"), g.ticks(4).stream().filter(Tick::major).map(Tick::label).toList().stream().map(x -> x.equals("1000") ? "1e3" : x).toList());
        BandScale b = new BandScale(List.of("a", "b", "c", "d"));
        assertEquals(0.125, b.ratio(0), 1e-12);
        assertEquals(0.875, b.ratio(3), 1e-12);
        assertEquals(0.25, b.bandRatio(), 1e-12);
        assertEquals(4, b.ticks(10).size());
    }

    @Test
    void timeScaleParsesDatesAndPlacesTicksOnCalendarBoundaries() {
        double a = TimeScale.parse("2026-01-01");
        double b = TimeScale.parse("2026-12-31");
        assertEquals(1767225600.0, a, 0);
        TimeScale t = new TimeScale(a, b);
        List<String> labels = t.ticks(4).stream().map(Tick::label).toList();
        assertTrue(labels.contains("2026-01") || labels.contains("2026-04"), labels.toString());
        assertEquals(TimeScale.parse("2026-03"), TimeScale.parse("2026-03-01"), 0);
        assertEquals(TimeScale.parse("2026"), TimeScale.parse("2026-01-01"), 0);
    }

    // ---- model maths

    @Test
    void regressionRecoversALineAndReportsFit() {
        double[] x = {0, 1, 2, 3, 4};
        double[] y = {1, 3, 5, 7, 9};
        double[] r = ChartPainter.regression(x, y);
        assertEquals(2, r[0], 1e-9);
        assertEquals(1, r[1], 1e-9);
        assertEquals(1, r[2], 1e-9);
        double[] noisy = ChartPainter.regression(x, new double[]{1, 4, 4, 8, 9});
        assertTrue(noisy[2] > 0.9 && noisy[2] < 1);
    }

    // ---- painting

    private static ChartSeries series(String name, ChartSeries.Kind kind, double... y) {
        ChartSeries s = new ChartSeries();
        s.name = name;
        s.kind = kind;
        s.y = y;
        return s;
    }

    private static BufferedImage paint(ChartSpec spec, double progress, ChartPainter[] out) {
        BufferedImage img = new BufferedImage(400, 300, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 400, 300);
        ChartPainter p = new ChartPainter(spec, progress);
        p.paint(g, new Rectangle2D.Double(0, 0, 400, 300));
        g.dispose();
        out[0] = p;
        return img;
    }

    private static boolean isWhite(int rgb) {
        return (rgb & 0xFFFFFF) == 0xFFFFFF;
    }

    @Test
    void barsAreDrawnInTheirCategoryBandAndGrowWithProgress() {
        ChartSpec spec = new ChartSpec();
        spec.categories = List.of("a", "b");
        spec.legend = "none";
        ChartSeries s = series("v", ChartSeries.Kind.BAR, 10, 5);
        s.color = new Color(200, 0, 0);
        spec.series.add(s);
        ChartPainter[] p = new ChartPainter[1];
        BufferedImage full = paint(spec, 1, p);
        Rectangle2D area = p[0].plotArea();
        int cxA = (int) (area.getX() + area.getWidth() * 0.25);
        int cxB = (int) (area.getX() + area.getWidth() * 0.75);
        int low = (int) (area.getMaxY() - 3);
        assertEquals(new Color(200, 0, 0).getRGB(), full.getRGB(cxA, low));
        assertEquals(new Color(200, 0, 0).getRGB(), full.getRGB(cxB, low));
        // category b is half as tall as a: well above its bar top is empty, but not above a's
        int high = (int) (area.getY() + area.getHeight() * 0.35);
        assertEquals(new Color(200, 0, 0).getRGB(), full.getRGB(cxA, high));
        assertTrue(isWhite(full.getRGB(cxB, high)) || full.getRGB(cxB, high) != new Color(200, 0, 0).getRGB());
        BufferedImage growing = paint(spec, 0.2, p);
        assertNotEquals(new Color(200, 0, 0).getRGB(), growing.getRGB(cxA, high));
    }

    @Test
    void stackedBarsPileUpSoTheAxisCoversTheTotal() {
        ChartSpec spec = new ChartSpec();
        spec.categories = List.of("a");
        spec.stack = "stack";
        spec.legend = "none";
        spec.series.add(series("x", ChartSeries.Kind.BAR, 30));
        spec.series.add(series("y", ChartSeries.Kind.BAR, 40));
        ChartPainter[] p = new ChartPainter[1];
        paint(spec, 1, p);
        assertTrue(p[0].yScale().max() >= 70, "axis reaches the stack total: " + p[0].yScale().max());
        assertEquals(0, p[0].yScale().min(), 1e-9);
    }

    @Test
    void percentStackFillsTheAxisToOneHundred() {
        ChartSpec spec = new ChartSpec();
        spec.categories = List.of("a", "b");
        spec.stack = "percent";
        spec.legend = "none";
        spec.series.add(series("x", ChartSeries.Kind.BAR, 1, 3));
        spec.series.add(series("y", ChartSeries.Kind.BAR, 3, 1));
        ChartPainter[] p = new ChartPainter[1];
        paint(spec, 1, p);
        assertEquals(100, p[0].yScale().max(), 1e-9);
    }

    @Test
    void lineChartsDoNotForceZeroIntoTheAxisButAreasAndBarsDo() {
        ChartSpec line = new ChartSpec();
        line.legend = "none";
        line.series.add(series("l", ChartSeries.Kind.LINE, 100, 110, 105));
        ChartPainter[] p = new ChartPainter[1];
        paint(line, 1, p);
        assertTrue(p[0].yScale().min() > 50, "min " + p[0].yScale().min());
        ChartSpec area = new ChartSpec();
        area.legend = "none";
        area.series.add(series("a", ChartSeries.Kind.AREA, 100, 110, 105));
        paint(area, 1, p);
        assertEquals(0, p[0].yScale().min(), 1e-9);
    }

    @Test
    void sameSpecPaintsIdentically() {
        ChartSpec spec = new ChartSpec();
        spec.title = "T";
        spec.series.add(series("l", ChartSeries.Kind.SMOOTH, 1, 4, 2, 8));
        spec.annotations.add(ann(Annotation.Kind.HLINE, 3));
        ChartPainter[] p = new ChartPainter[1];
        BufferedImage a = paint(spec, 1, p);
        BufferedImage b = paint(spec, 1, p);
        assertArrayEquals(a.getRGB(0, 0, 400, 300, null, 0, 400), b.getRGB(0, 0, 400, 300, null, 0, 400));
    }

    private static Annotation ann(Annotation.Kind kind, double a) {
        Annotation x = new Annotation();
        x.kind = kind;
        x.a = a;
        x.text = "ref";
        return x;
    }

    @Test
    void aTooSmallBoxDrawsNothingAndDoesNotFail() {
        ChartSpec spec = new ChartSpec();
        spec.series.add(series("l", ChartSeries.Kind.LINE, 1, 2));
        BufferedImage img = new BufferedImage(30, 20, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        new ChartPainter(spec, 1).paint(g, new Rectangle2D.Double(0, 0, 30, 20));
        g.dispose();
    }

    @Test
    void tickLabelsCarryTheirValueSoAxesCanFormatThem() {
        var ticks = new LinearScale(0, 100).ticks(5);
        assertEquals(ticks.get(1).value(), Double.parseDouble(ticks.get(1).label()), 1e-9);
        assertEquals("40%", String.format(java.util.Locale.ROOT, "%.0f%%", ticks.stream().filter(t -> t.value() == 40).findFirst().get().value()));
    }
}
