package net.thevpc.ntexup.extension.chart;

import net.thevpc.ntexup.api.util.NTxColorMaps;
import net.thevpc.ntexup.extension.chart.model.Annotation;
import net.thevpc.ntexup.extension.chart.model.AxisSpec;
import net.thevpc.ntexup.extension.chart.model.ChartSeries;
import net.thevpc.ntexup.extension.chart.model.ChartSpec;
import net.thevpc.ntexup.extension.chart.scale.BandScale;
import net.thevpc.ntexup.extension.chart.scale.LinearScale;
import net.thevpc.ntexup.extension.chart.scale.LogScale;
import net.thevpc.ntexup.extension.chart.scale.NiceTicks;
import net.thevpc.ntexup.extension.chart.scale.Scale;
import net.thevpc.ntexup.extension.chart.scale.TimeScale;
import net.thevpc.ntexup.extension.chart.scale.Tick;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.Shape;
import java.awt.Stroke;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Point2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Draws cartesian charts (lines, steps, smooth lines, areas, bars, scatter and bubbles, error bars, reference
 * lines, bands, trend lines) with linear, log, time and category axes, a legend and a title. Pure Java2D, so the
 * result is the same on every machine; {@code progress} (0..1) reveals the marks for animation.
 */
public final class ChartPainter {
    static final Color[] DEFAULT_PALETTE = {
            new Color(0x2563eb), new Color(0xf97316), new Color(0x16a34a), new Color(0xdc2626), new Color(0x7c3aed),
            new Color(0x0891b2), new Color(0xca8a04), new Color(0xdb2777), new Color(0x4b5563), new Color(0x65a30d)};

    private final ChartSpec spec;
    private final double progress;
    // resolved geometry, filled by layout
    private Rectangle2D plot;
    private Scale xs;
    private Scale ys;
    private Scale y2s;
    private double[][] lowBase;
    private double[][] highTop;
    /** problems seen while drawing, for the layout report */
    private final List<String> notes = new ArrayList<>();
    private int labelsShown, labelsDropped;

    public ChartPainter(ChartSpec spec, double progress) {
        this.spec = spec;
        this.progress = Math.max(0, Math.min(1, progress));
    }

    /** Human readable layout problems of the last paint (plot area too small, many tick labels dropped). */
    public List<String> layoutNotes() {
        List<String> out = new ArrayList<>(notes);
        if (labelsDropped > 0 && labelsDropped > labelsShown) {
            out.add("most x axis labels were dropped because they overlap (" + labelsDropped + " of " + (labelsDropped + labelsShown) + "); use a larger chart, fewer ticks or shorter labels");
        }
        return out;
    }

    public Rectangle2D plotArea() {
        return plot;
    }

    public Scale xScale() {
        return xs;
    }

    public Scale yScale() {
        return ys;
    }

    // ------------------------------------------------------------------ data

    Color color(int i) {
        ChartSeries s = spec.series.get(i);
        if (s.color != null) {
            return s.color;
        }
        List<Color> p = spec.palette;
        return p != null && !p.isEmpty() ? p.get(i % p.size()) : DEFAULT_PALETTE[i % DEFAULT_PALETTE.length];
    }

    private boolean isBandSpec() {
        return spec.categories != null && !spec.categories.isEmpty();
    }

    private boolean stacked(ChartSeries s) {
        return !"none".equals(spec.stack) && (s.kind == ChartSeries.Kind.BAR || s.kind == ChartSeries.Kind.AREA);
    }

    /** Computes, per series and point, the bottom and top of the mark (stacked series pile up per x position). */
    private void computeStacks() {
        int n = spec.series.size();
        lowBase = new double[n][];
        highTop = new double[n][];
        java.util.Map<String, double[]> piledPos = new java.util.HashMap<>();
        java.util.Map<String, double[]> piledNeg = new java.util.HashMap<>();
        java.util.Map<String, double[]> totals = new java.util.HashMap<>();
        int maxLen = 0;
        for (ChartSeries s : spec.series) {
            maxLen = Math.max(maxLen, s.size());
        }
        if ("percent".equals(spec.stack)) {
            for (ChartSeries s : spec.series) {
                if (stacked(s)) {
                    double[] t = totals.computeIfAbsent(groupKey(s), k -> new double[spec.series.stream().mapToInt(ChartSeries::size).max().orElse(0)]);
                    for (int i = 0; i < s.size(); i++) {
                        t[i] += Math.abs(s.y[i]);
                    }
                }
            }
        }
        for (int k = 0; k < n; k++) {
            ChartSeries s = spec.series.get(k);
            lowBase[k] = new double[s.size()];
            highTop[k] = new double[s.size()];
            if (!stacked(s)) {
                boolean fromZero = s.kind == ChartSeries.Kind.BAR || s.kind == ChartSeries.Kind.AREA;
                for (int i = 0; i < s.size(); i++) {
                    lowBase[k][i] = fromZero ? 0 : s.y[i];
                    highTop[k][i] = s.y[i];
                }
                continue;
            }
            double[] pos = piledPos.computeIfAbsent(groupKey(s), g -> new double[spec.series.stream().mapToInt(ChartSeries::size).max().orElse(0)]);
            double[] neg = piledNeg.computeIfAbsent(groupKey(s), g -> new double[spec.series.stream().mapToInt(ChartSeries::size).max().orElse(0)]);
            double[] tot = totals.get(groupKey(s));
            for (int i = 0; i < s.size(); i++) {
                double v = s.y[i];
                if (tot != null) {
                    v = tot[i] == 0 ? 0 : v / tot[i] * 100;
                }
                if (v >= 0) {
                    lowBase[k][i] = pos[i];
                    pos[i] += v;
                    highTop[k][i] = pos[i];
                } else {
                    lowBase[k][i] = neg[i];
                    neg[i] += v;
                    highTop[k][i] = neg[i];
                }
            }
        }
    }

    private static double at(double[] a, int i, double def) {
        return a != null && i < a.length && Double.isFinite(a[i]) ? a[i] : def;
    }

    private String groupKey(ChartSeries s) {
        return (s.kind == ChartSeries.Kind.BAR ? "bar:" : "area:") + (s.group == null ? "" : s.group) + ":" + s.axis;
    }

    private Scale makeScale(AxisSpec a, double lo, double hi, boolean zero, boolean band) {
        if (band) {
            return new BandScale(spec.categories);
        }
        if (a.min != null) {
            lo = a.min;
        }
        if (a.max != null) {
            hi = a.max;
        }
        if (Double.isInfinite(lo) || Double.isInfinite(hi) || Double.isNaN(lo) || Double.isNaN(hi)) {
            lo = 0;
            hi = 1;
        }
        if ("time".equals(a.scale)) {
            return new TimeScale(lo, hi);
        }
        if ("log".equals(a.scale)) {
            return new LogScale(lo, hi);
        }
        if (zero && a.min == null) {
            lo = Math.min(lo, 0);
        }
        if (zero && a.max == null) {
            hi = Math.max(hi, 0);
        }
        if (hi == lo) {
            lo -= 1;
            hi += 1;
        }
        double[] ext = a.min == null || a.max == null ? NiceTicks.extend(lo, hi, a.ticks) : new double[]{lo, hi};
        return new LinearScale(a.min != null ? lo : ext[0], a.max != null ? hi : ext[1]);
    }

    // ------------------------------------------------------------------ painting

    public void paint(Graphics2D g0, Rectangle2D box) {
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            paintInto(g, box);
        } finally {
            g.dispose();
        }
    }

    private void paintInto(Graphics2D g, Rectangle2D box) {
        if (spec.background != null) {
            g.setColor(spec.background);
            g.fill(box);
        }
        double fs = spec.fontSize;
        Font base = g.getFont().deriveFont(Font.PLAIN, (float) fs);
        Font small = base.deriveFont((float) (fs * 0.88));
        Font titleFont = base.deriveFont(Font.BOLD, (float) (fs * 1.25));
        FontMetrics fmBase = g.getFontMetrics(base);
        FontMetrics fmSmall = g.getFontMetrics(small);
        FontMetrics fmTitle = g.getFontMetrics(titleFont);

        computeStacks();
        buildScales();

        // ---- margins
        double pad = fs * 0.6;
        double top = box.getY() + pad;
        double left = box.getX() + pad;
        double right = box.getMaxX() - pad;
        double bottom = box.getMaxY() - pad;
        double titleH = 0;
        if (spec.title != null && !spec.title.isBlank()) {
            titleH = fmTitle.getHeight() + pad * 0.5;
        }
        List<LegendItem> legend = legendItems();
        boolean showLegend = !legend.isEmpty() && !"none".equals(spec.legend);
        double legendW = 0;
        double legendH = 0;
        if (showLegend) {
            double maxText = 0;
            for (LegendItem it : legend) {
                maxText = Math.max(maxText, fmSmall.stringWidth(it.name));
            }
            if ("right".equals(spec.legend)) {
                legendW = maxText + fs * 2.4;
            } else {
                legendH = fmSmall.getHeight() + pad * 0.6;
            }
        }
        double xLabelH = hasLabel(spec.x) ? fmBase.getHeight() : 0;
        double yLabelW = hasLabel(spec.y) ? fmBase.getHeight() : 0;
        double y2LabelW = y2s != null && hasLabel(spec.y2) ? fmBase.getHeight() : 0;
        // widest tick label of the value axes
        double yTickW = widestTick(fmSmall, valueScaleLeft());
        double y2TickW = y2s == null ? 0 : widestTick(fmSmall, y2s);
        boolean horizontal = spec.horizontal;
        double catAxisH = fmSmall.getHeight() + fs * 0.5;
        double plotLeft = left + yLabelW + (yLabelW > 0 ? fs * 0.3 : 0) + (horizontal ? widestTick(fmSmall, catScale()) : yTickW) + fs * 0.5;
        double plotRight = right - legendW - (y2s != null ? y2TickW + y2LabelW + fs * 0.8 : 0) - fs * 0.5;
        double plotTop = top + titleH + ("top".equals(spec.legend) && showLegend ? legendH : 0) + fs * 0.4;
        double plotBottom = bottom - ("bottom".equals(spec.legend) && showLegend ? legendH : 0) - xLabelH - catAxisH;
        if (plotRight - plotLeft < 20 || plotBottom - plotTop < 20) {
            notes.add("the chart is too small to draw its plot area (" + Math.round(box.getWidth()) + " x " + Math.round(box.getHeight()) + " for text of " + Math.round(fs) + ")");
            return;
        }
        plot = new Rectangle2D.Double(plotLeft, plotTop, plotRight - plotLeft, plotBottom - plotTop);

        // ---- title and legend
        if (titleH > 0) {
            g.setFont(titleFont);
            g.setColor(spec.text);
            g.drawString(spec.title, (float) (box.getCenterX() - fmTitle.stringWidth(spec.title) / 2.0), (float) (top + fmTitle.getAscent()));
        }
        if (showLegend) {
            paintLegend(g, small, fmSmall, legend, box, plotTop, plotBottom, top, titleH, pad, plotLeft, plotRight, bottom, fs);
        }

        // ---- axes and grid
        g.setFont(small);
        paintGridAndAxes(g, fmSmall, fmBase, base, small, box, fs);

        // ---- marks, clipped to the plot area
        Shape oldClip = g.getClip();
        g.clip(new Rectangle2D.Double(plot.getX() - 1, plot.getY() - 1, plot.getWidth() + 2, plot.getHeight() + 2));
        paintBands(g);
        paintMarks(g, small, fmSmall);
        paintLinesAnnotations(g, small, fmSmall);
        g.setClip(oldClip);
        // frame
        g.setColor(spec.axisColor);
        g.setStroke(new BasicStroke((float) Math.max(1, fs * 0.08)));
        g.draw(new Line2D.Double(plot.getX(), plot.getMaxY(), plot.getMaxX(), plot.getMaxY()));
        g.draw(new Line2D.Double(plot.getX(), plot.getY(), plot.getX(), plot.getMaxY()));
        if (y2s != null) {
            g.draw(new Line2D.Double(plot.getMaxX(), plot.getY(), plot.getMaxX(), plot.getMaxY()));
        }
    }

    private static String label(Tick t, AxisSpec axis) {
        if (axis.format != null && !axis.format.isBlank() && Double.isFinite(t.value())) {
            try {
                return String.format(Locale.ROOT, axis.format, t.value());
            } catch (Exception ignore) {
            }
        }
        return t.label();
    }

    private static boolean hasLabel(AxisSpec a) {
        return a.label != null && !a.label.isBlank();
    }

    private Scale catScale() {
        return spec.horizontal ? ys : xs;
    }

    private Scale valueScaleLeft() {
        return spec.horizontal ? xs : ys;
    }

    private double widestTick(FontMetrics fm, Scale s) {
        AxisSpec axis = s == y2s ? spec.y2 : s == catScale() && spec.horizontal ? spec.x : s == xs && !spec.horizontal ? spec.x : spec.y;
        double w = 0;
        for (Tick t : s.ticks(8)) {
            w = Math.max(w, fm.stringWidth(label(t, axis)));
        }
        return w;
    }

    private void buildScales() {
        double xlo = Double.POSITIVE_INFINITY, xhi = Double.NEGATIVE_INFINITY;
        double ylo = Double.POSITIVE_INFINITY, yhi = Double.NEGATIVE_INFINITY;
        double y2lo = Double.POSITIVE_INFINITY, y2hi = Double.NEGATIVE_INFINITY;
        boolean zeroY = spec.y.includeZero, zeroY2 = spec.y2.includeZero;
        boolean anyY2 = false;
        for (int k = 0; k < spec.series.size(); k++) {
            ChartSeries s = spec.series.get(k);
            boolean right = "right".equals(s.axis);
            anyY2 |= right;
            if (s.kind == ChartSeries.Kind.BAR || s.kind == ChartSeries.Kind.AREA) {
                if (right) {
                    zeroY2 = true;
                } else {
                    zeroY = true;
                }
            }
            for (int i = 0; i < s.size(); i++) {
                double xv = s.x(i);
                if (Double.isFinite(xv)) {
                    xlo = Math.min(xlo, xv);
                    xhi = Math.max(xhi, xv);
                }
                double lo = Math.min(lowBase[k][i], highTop[k][i]);
                double hi = Math.max(lowBase[k][i], highTop[k][i]);
                double e = s.error != null && i < s.error.length ? Math.abs(s.error[i]) : 0;
                boolean flat = s.kind == ChartSeries.Kind.BAR || s.kind == ChartSeries.Kind.AREA;
                if (!flat) {
                    lo -= e;
                }
                hi += e;
                if (s.kind == ChartSeries.Kind.BOX || s.kind == ChartSeries.Kind.CANDLE) {
                    lo = Math.min(lo, at(s.low, i, lo));
                    hi = Math.max(hi, at(s.high, i, hi));
                    lo = Math.min(lo, at(s.open, i, lo));
                    hi = Math.max(hi, at(s.open, i, hi));
                }
                if (Double.isFinite(lo) && Double.isFinite(hi)) {
                    if (right) {
                        y2lo = Math.min(y2lo, lo);
                        y2hi = Math.max(y2hi, hi);
                    } else {
                        ylo = Math.min(ylo, lo);
                        yhi = Math.max(yhi, hi);
                    }
                }
            }
        }
        if (anyY2 && ylo > yhi) {
            // everything is on the right axis: keep the left one defined anyway
            ylo = 0;
            yhi = 1;
        }
        boolean band = isBandSpec();
        if (spec.horizontal) {
            // categories vertical, values horizontal
            xs = makeScale(spec.y, ylo, yhi, true, false);
            ys = new BandScale(spec.categories == null ? List.of("") : spec.categories);
        } else {
            xs = band ? new BandScale(spec.categories) : makeScale(spec.x, xlo, xhi, false, false);
            ys = makeScale(spec.y, ylo, yhi, zeroY || "percent".equals(spec.stack), false);
            if ("percent".equals(spec.stack) && spec.y.max == null) {
                ys = makeScale(spec.y, 0, 100, true, false);
            }
        }
        y2s = anyY2 && !spec.horizontal ? makeScale(spec.y2, y2lo, y2hi, zeroY2, false) : null;
        if (y2s instanceof LinearScale && spec.y2.min == null && spec.y2.max == null && !zeroY2) {
            double pad = (y2s.max() - y2s.min()) * 0.05;
            y2s = new LinearScale(y2s.min() - pad, y2s.max() + pad);
        }
        // continuous axes get a little air so end markers are not cut by the frame
        if (!band && !spec.horizontal && xs instanceof LinearScale && spec.x.min == null && spec.x.max == null && xlo < xhi) {
            double[] ext = NiceTicks.extend(xlo, xhi, spec.x.ticks);
            double pad = (ext[1] - ext[0]) * 0.04;
            xs = new LinearScale(ext[0] - pad, ext[1] + pad);
        }
        if (!spec.horizontal && ys instanceof LinearScale && spec.y.min == null && spec.y.max == null && !zeroY && !"percent".equals(spec.stack)) {
            double pad = (ys.max() - ys.min()) * 0.05;
            ys = new LinearScale(ys.min() - pad, ys.max() + pad);
        }
    }

    // map data to pixels ------------------------------------------------

    private double px(double xv) {
        double r = xs.ratio(xv);
        if (spec.x.reverse && !spec.horizontal) {
            r = 1 - r;
        }
        return plot.getX() + r * plot.getWidth();
    }

    private double py(double yv, boolean right) {
        Scale s = right && y2s != null ? y2s : ys;
        double r = s.ratio(yv);
        if (spec.y.reverse) {
            r = 1 - r;
        }
        return plot.getMaxY() - r * plot.getHeight();
    }

    /** Horizontal charts: value to x pixel and category index to y pixel. */
    private double hx(double value) {
        return plot.getX() + xs.ratio(value) * plot.getWidth();
    }

    private double hy(double catIndex) {
        return plot.getY() + ys.ratio(catIndex) * plot.getHeight();
    }

    // ------------------------------------------------------------------ axes

    private void paintGridAndAxes(Graphics2D g, FontMetrics fmSmall, FontMetrics fmBase, Font base, Font small, Rectangle2D box, double fs) {
        Stroke thin = new BasicStroke((float) Math.max(0.75, fs * 0.06));
        // x axis ticks (or, horizontal, category ticks on the y axis)
        double lastRight = Double.NEGATIVE_INFINITY;
        if (!spec.horizontal) {
            for (Tick t : xs.ticks(spec.x.ticks)) {
                double r = spec.x.reverse ? 1 - t.position() : t.position();
                double x = plot.getX() + r * plot.getWidth();
                if (x < plot.getX() - 0.5 || x > plot.getMaxX() + 0.5) {
                    continue;
                }
                if (spec.x.grid && !xs.isBand()) {
                    g.setColor(t.major() ? spec.gridColor : withAlpha(spec.gridColor, 0.5));
                    g.setStroke(thin);
                    g.draw(new Line2D.Double(x, plot.getY(), x, plot.getMaxY()));
                }
                g.setColor(spec.axisColor);
                g.draw(new Line2D.Double(x, plot.getMaxY(), x, plot.getMaxY() + fs * 0.3));
                if (!t.major()) {
                    continue;
                }
                String xl = label(t, spec.x);
                double w = fmSmall.stringWidth(xl);
                double lx = x - w / 2;
                if (lx > lastRight + fs * 0.4) {
                    g.setColor(spec.text);
                    g.drawString(xl, (float) lx, (float) (plot.getMaxY() + fs * 0.5 + fmSmall.getAscent()));
                    lastRight = lx + w;
                    labelsShown++;
                } else {
                    labelsDropped++;
                }
            }
            for (Tick t : ys.ticks(spec.y.ticks)) {
                double r = spec.y.reverse ? 1 - t.position() : t.position();
                double y = plot.getMaxY() - r * plot.getHeight();
                if (y < plot.getY() - 0.5 || y > plot.getMaxY() + 0.5) {
                    continue;
                }
                if (spec.y.grid) {
                    g.setColor(t.major() ? spec.gridColor : withAlpha(spec.gridColor, 0.5));
                    g.setStroke(thin);
                    g.draw(new Line2D.Double(plot.getX(), y, plot.getMaxX(), y));
                }
                if (t.major()) {
                    g.setColor(spec.text);
                    String yl = label(t, spec.y);
                    g.drawString(yl, (float) (plot.getX() - fs * 0.4 - fmSmall.stringWidth(yl)), (float) (y + fmSmall.getAscent() / 2.0 - 1));
                }
            }
            if (y2s != null) {
                for (Tick t : y2s.ticks(spec.y2.ticks)) {
                    double y = plot.getMaxY() - t.position() * plot.getHeight();
                    if (y < plot.getY() - 0.5 || y > plot.getMaxY() + 0.5 || !t.major()) {
                        continue;
                    }
                    g.setColor(spec.text);
                    g.drawString(label(t, spec.y2), (float) (plot.getMaxX() + fs * 0.4), (float) (y + fmSmall.getAscent() / 2.0 - 1));
                }
            }
        } else {
            for (Tick t : xs.ticks(spec.y.ticks)) {
                double x = plot.getX() + t.position() * plot.getWidth();
                if (x < plot.getX() - 0.5 || x > plot.getMaxX() + 0.5) {
                    continue;
                }
                if (spec.y.grid) {
                    g.setColor(t.major() ? spec.gridColor : withAlpha(spec.gridColor, 0.5));
                    g.setStroke(thin);
                    g.draw(new Line2D.Double(x, plot.getY(), x, plot.getMaxY()));
                }
                if (t.major()) {
                    String hl = label(t, spec.y);
                    double w = fmSmall.stringWidth(hl);
                    if (x - w / 2 > lastRight + fs * 0.4) {
                        g.setColor(spec.text);
                        g.drawString(hl, (float) (x - w / 2), (float) (plot.getMaxY() + fs * 0.5 + fmSmall.getAscent()));
                        lastRight = x + w / 2;
                    }
                }
            }
            for (Tick t : ys.ticks(20)) {
                double y = plot.getY() + t.position() * plot.getHeight();
                g.setColor(spec.text);
                g.drawString(t.label(), (float) (plot.getX() - fs * 0.4 - fmSmall.stringWidth(t.label())), (float) (y + fmSmall.getAscent() / 2.0 - 1));
            }
        }
        // axis titles
        g.setFont(base);
        g.setColor(spec.text);
        AxisSpec horizAxis = spec.horizontal ? spec.y : spec.x;
        AxisSpec vertAxis = spec.horizontal ? spec.x : spec.y;
        if (hasLabel(horizAxis)) {
            g.drawString(horizAxis.label, (float) (plot.getCenterX() - fmBase.stringWidth(horizAxis.label) / 2.0),
                    (float) (box.getMaxY() - fs * 0.6 - ("bottom".equals(spec.legend) ? fmSmall.getHeight() + fs * 0.4 : 0) - fmBase.getDescent()));
        }
        if (hasLabel(vertAxis) && !spec.horizontal) {
            Graphics2D r = (Graphics2D) g.create();
            r.rotate(-Math.PI / 2, box.getX() + fs * 0.6 + fmBase.getAscent(), plot.getCenterY());
            r.setFont(base);
            r.drawString(vertAxis.label, (float) (box.getX() + fs * 0.6 + fmBase.getAscent() - fmBase.stringWidth(vertAxis.label) / 2.0), (float) plot.getCenterY());
            r.dispose();
        }
        if (y2s != null && hasLabel(spec.y2)) {
            Graphics2D r = (Graphics2D) g.create();
            double cx = box.getMaxX() - fs * 0.6 - fmBase.getDescent();
            r.rotate(Math.PI / 2, cx, plot.getCenterY());
            r.setFont(base);
            r.drawString(spec.y2.label, (float) (cx - fmBase.stringWidth(spec.y2.label) / 2.0), (float) plot.getCenterY());
            r.dispose();
        }
        g.setFont(small);
    }

    private static Color withAlpha(Color c, double f) {
        return new Color(c.getRed(), c.getGreen(), c.getBlue(), (int) Math.round(c.getAlpha() * f));
    }

    // ------------------------------------------------------------------ legend

    private record LegendItem(String name, Color color, ChartSeries.Kind kind) {
    }

    private List<LegendItem> legendItems() {
        List<LegendItem> out = new ArrayList<>();
        for (int i = 0; i < spec.series.size(); i++) {
            ChartSeries s = spec.series.get(i);
            if (s.name != null && !s.name.isBlank()) {
                out.add(new LegendItem(s.name, color(i), s.kind));
            }
        }
        return out.size() < 2 && spec.series.size() < 2 ? List.of() : out;
    }

    private void paintLegend(Graphics2D g, Font small, FontMetrics fm, List<LegendItem> items, Rectangle2D box, double plotTop, double plotBottom,
                             double top, double titleH, double pad, double plotLeft, double plotRight, double bottom, double fs) {
        g.setFont(small);
        double sw = fs * 1.2;
        if ("right".equals(spec.legend)) {
            double x = plotRight + fs * 0.8 + (y2s != null ? widestTick(fm, y2s) + fs * 1.2 : 0);
            double y = plotTop + fm.getAscent();
            for (LegendItem it : items) {
                swatch(g, it, x, y - fm.getAscent() * 0.75, sw, fm.getAscent() * 0.75);
                g.setColor(spec.text);
                g.drawString(it.name, (float) (x + sw + fs * 0.4), (float) y);
                y += fm.getHeight() * 1.2;
            }
            return;
        }
        double total = 0;
        for (LegendItem it : items) {
            total += sw + fs * 0.4 + fm.stringWidth(it.name) + fs * 1.2;
        }
        double x = Math.max(plotLeft, box.getCenterX() - total / 2);
        double y = "bottom".equals(spec.legend) ? bottom - fm.getDescent() : top + titleH + fm.getAscent() + pad * 0.2;
        for (LegendItem it : items) {
            swatch(g, it, x, y - fm.getAscent() * 0.75, sw, fm.getAscent() * 0.75);
            g.setColor(spec.text);
            g.drawString(it.name, (float) (x + sw + fs * 0.4), (float) y);
            x += sw + fs * 0.4 + fm.stringWidth(it.name) + fs * 1.2;
        }
    }

    private void swatch(Graphics2D g, LegendItem it, double x, double y, double w, double h) {
        g.setColor(it.color);
        if (it.kind == ChartSeries.Kind.LINE || it.kind == ChartSeries.Kind.STEP || it.kind == ChartSeries.Kind.SMOOTH) {
            g.setStroke(new BasicStroke((float) Math.max(1.5, h * 0.25), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(new Line2D.Double(x, y + h / 2, x + w, y + h / 2));
        } else if (it.kind == ChartSeries.Kind.SCATTER) {
            g.fill(new Ellipse2D.Double(x + w / 2 - h * 0.4, y + h / 2 - h * 0.4, h * 0.8, h * 0.8));
        } else {
            g.fill(new Rectangle2D.Double(x, y, w, h));
        }
    }

    // ------------------------------------------------------------------ marks

    private void paintBands(Graphics2D g) {
        for (Annotation a : spec.annotations) {
            if (a.kind == Annotation.Kind.HBAND) {
                double y1 = py(a.a, false), y2 = py(a.b, false);
                g.setColor(a.color != null ? withAlpha(a.color, 0.18) : new Color(0, 0, 0, 20));
                g.fill(new Rectangle2D.Double(plot.getX(), Math.min(y1, y2), plot.getWidth(), Math.abs(y2 - y1)));
            } else if (a.kind == Annotation.Kind.VBAND) {
                double x1 = px(a.a), x2 = px(a.b);
                g.setColor(a.color != null ? withAlpha(a.color, 0.18) : new Color(0, 0, 0, 20));
                g.fill(new Rectangle2D.Double(Math.min(x1, x2), plot.getY(), Math.abs(x2 - x1), plot.getHeight()));
            }
        }
    }

    private void paintMarks(Graphics2D g, Font small, FontMetrics fm) {
        // order: areas, bars, lines, scatter so lines stay readable on top
        ChartSeries.Kind[] order = {ChartSeries.Kind.AREA, ChartSeries.Kind.BAR, ChartSeries.Kind.BOX, ChartSeries.Kind.CANDLE, ChartSeries.Kind.STEP, ChartSeries.Kind.SMOOTH, ChartSeries.Kind.LINE, ChartSeries.Kind.SCATTER};
        for (ChartSeries.Kind kind : order) {
            for (int k = 0; k < spec.series.size(); k++) {
                ChartSeries s = spec.series.get(k);
                if (s.kind != kind || s.size() == 0) {
                    continue;
                }
                switch (kind) {
                    case AREA -> paintArea(g, k, s);
                    case BAR -> paintBars(g, k, s, small, fm);
                    case SCATTER -> paintScatter(g, k, s, small, fm);
                    case BOX, CANDLE -> paintBoxes(g, k, s);
                    default -> paintLine(g, k, s, small, fm);
                }
                paintErrors(g, k, s);
            }
        }
    }

    private Stroke strokeOf(ChartSeries s) {
        float w = (float) s.width;
        return switch (s.dash == null ? "solid" : s.dash) {
            case "dashed" -> new BasicStroke(w, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10, new float[]{w * 4, w * 3}, 0);
            case "dotted" -> new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10, new float[]{0.1f, w * 2.5f}, 0);
            default -> new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND);
        };
    }

    /** Pixel points of a series (NaN values give null: a gap in the line). */
    private List<Point2D.Double> points(int k, ChartSeries s) {
        boolean right = "right".equals(s.axis);
        List<Point2D.Double> pts = new ArrayList<>();
        for (int i = 0; i < s.size(); i++) {
            double xv = s.x(i);
            double yv = highTop[k][i];
            if (!Double.isFinite(xv) || !Double.isFinite(yv)) {
                pts.add(null);
                continue;
            }
            double yy = spec.horizontal ? hy(xv) : py(yv, right);
            double xx = spec.horizontal ? hx(yv) : px(xv);
            pts.add(new Point2D.Double(xx, yy));
        }
        return pts;
    }

    private Path2D linePath(List<Point2D.Double> pts, ChartSeries.Kind kind) {
        Path2D.Double path = new Path2D.Double();
        boolean pen = false;
        Point2D.Double prev = null;
        for (int i = 0; i < pts.size(); i++) {
            Point2D.Double p = pts.get(i);
            if (p == null) {
                pen = false;
                prev = null;
                continue;
            }
            if (!pen) {
                path.moveTo(p.x, p.y);
                pen = true;
            } else if (kind == ChartSeries.Kind.STEP) {
                path.lineTo(p.x, prev.y);
                path.lineTo(p.x, p.y);
            } else if (kind == ChartSeries.Kind.SMOOTH) {
                // Catmull-Rom to cubic Bezier (tension 1/6)
                Point2D.Double p0 = i >= 2 && pts.get(i - 2) != null ? pts.get(i - 2) : prev;
                Point2D.Double p3 = i + 1 < pts.size() && pts.get(i + 1) != null ? pts.get(i + 1) : p;
                double c1x = prev.x + (p.x - p0.x) / 6, c1y = prev.y + (p.y - p0.y) / 6;
                double c2x = p.x - (p3.x - prev.x) / 6, c2y = p.y - (p3.y - prev.y) / 6;
                path.curveTo(c1x, c1y, c2x, c2y, p.x, p.y);
            } else {
                path.lineTo(p.x, p.y);
            }
            prev = p;
        }
        return path;
    }

    private void paintLine(Graphics2D g, int k, ChartSeries s, Font small, FontMetrics fm) {
        List<Point2D.Double> pts = points(k, s);
        Shape oldClip = g.getClip();
        if (progress < 1) {
            g.clip(new Rectangle2D.Double(plot.getX() - 5, plot.getY() - 5, plot.getWidth() * progress + 10, plot.getHeight() + 10));
        }
        g.setColor(color(k));
        g.setStroke(strokeOf(s));
        g.draw(linePath(pts, s.kind));
        g.setClip(oldClip);
        String marker = s.marker != null ? s.marker : (s.size() <= 24 ? "circle" : "none");
        if (!"none".equals(marker)) {
            for (Point2D.Double p : pts) {
                if (p != null && p.x <= plot.getX() + plot.getWidth() * progress + 1) {
                    drawMarker(g, marker, p.x, p.y, Math.max(3, s.width * 1.6), color(k), true);
                }
            }
        }
        paintDataLabels(g, k, s, pts, small, fm);
    }

    private void paintArea(Graphics2D g, int k, ChartSeries s) {
        boolean right = "right".equals(s.axis);
        Path2D.Double fill = new Path2D.Double();
        List<Point2D.Double> top = new ArrayList<>();
        List<Point2D.Double> low = new ArrayList<>();
        for (int i = 0; i < s.size(); i++) {
            top.add(new Point2D.Double(px(s.x(i)), py(highTop[k][i], right)));
            low.add(new Point2D.Double(px(s.x(i)), py(lowBase[k][i], right)));
        }
        if (top.isEmpty()) {
            return;
        }
        Shape oldClip = g.getClip();
        if (progress < 1) {
            g.clip(new Rectangle2D.Double(plot.getX() - 5, plot.getY() - 5, plot.getWidth() * progress + 10, plot.getHeight() + 10));
        }
        fill.moveTo(top.get(0).x, top.get(0).y);
        for (int i = 1; i < top.size(); i++) {
            fill.lineTo(top.get(i).x, top.get(i).y);
        }
        for (int i = low.size() - 1; i >= 0; i--) {
            fill.lineTo(low.get(i).x, low.get(i).y);
        }
        fill.closePath();
        Color c = color(k);
        double op = Double.isNaN(s.opacity) ? 0.35 : s.opacity;
        g.setColor(withAlpha(new Color(c.getRed(), c.getGreen(), c.getBlue(), 255), op));
        g.fill(fill);
        g.setColor(c);
        g.setStroke(strokeOf(s));
        Path2D.Double edge = new Path2D.Double();
        edge.moveTo(top.get(0).x, top.get(0).y);
        for (int i = 1; i < top.size(); i++) {
            edge.lineTo(top.get(i).x, top.get(i).y);
        }
        g.draw(edge);
        g.setClip(oldClip);
    }

    private void paintBars(Graphics2D g, int k, ChartSeries s, Font small, FontMetrics fm) {
        // position of this series inside the group: stacked series share one slot, others split the band
        List<Integer> barSeries = new ArrayList<>();
        for (int i = 0; i < spec.series.size(); i++) {
            ChartSeries o = spec.series.get(i);
            if (o.kind == ChartSeries.Kind.BAR && !stacked(o)) {
                barSeries.add(i);
            }
        }
        int slots = barSeries.size() + (hasStackedBars() ? 1 : 0);
        int slot = stacked(s) ? barSeries.size() : barSeries.indexOf(k);
        slots = Math.max(1, slots);
        boolean right = "right".equals(s.axis);
        double bandPx = (spec.horizontal ? plot.getHeight() : plot.getWidth()) / (isBandSpec() ? spec.categories.size() : Math.max(1, s.size()));
        if (!isBandSpec()) {
            // continuous x: bar width from the smallest x gap
            double minGap = Double.POSITIVE_INFINITY;
            for (int i = 1; i < s.size(); i++) {
                minGap = Math.min(minGap, Math.abs(s.x(i) - s.x(i - 1)));
            }
            if (Double.isFinite(minGap)) {
                bandPx = Math.abs(px(minGap) - px(0));
            }
        }
        double usable = bandPx * (1 - spec.bandGap);
        double barW = usable / slots;
        for (int i = 0; i < s.size(); i++) {
            double lo = lowBase[k][i];
            double hi = highTop[k][i];
            if (!Double.isFinite(hi)) {
                continue;
            }
            double full = hi;
            hi = lo + (hi - lo) * progress;
            Rectangle2D r;
            if (spec.horizontal) {
                double cy = hy(s.x(i)) - usable / 2 + slot * barW;
                double x1 = hx(lo), x2 = hx(hi);
                r = new Rectangle2D.Double(Math.min(x1, x2), cy + barW * 0.04, Math.abs(x2 - x1), barW * 0.92);
            } else {
                double cx = px(s.x(i)) - usable / 2 + slot * barW;
                double y1 = py(lo, right), y2 = py(hi, right);
                r = new Rectangle2D.Double(cx + barW * 0.04, Math.min(y1, y2), barW * 0.92, Math.abs(y2 - y1));
            }
            Color c = color(k);
            if (s.colorValue != null && i < s.colorValue.length) {
                double[] mm = minMax(s.colorValue);
                c = NTxColorMaps.at(spec.colorMap, s.colorValue[i], mm[0], mm[1]);
            }
            g.setColor(c);
            g.fill(r);
            boolean ghost = color(k).getAlpha() == 0 || s.y[i] == 0;
            if (spec.dataLabels && progress >= 1 && !ghost) {
                String t = format(s.y[i]);
                g.setColor(spec.text);
                g.setFont(small);
                float lx = (float) (r.getCenterX() - fm.stringWidth(t) / 2.0);
                float ly = spec.horizontal ? (float) (r.getCenterY() + fm.getAscent() / 2.0 - 1) : (float) (r.getY() - 2);
                if (spec.horizontal) {
                    lx = (float) (r.getMaxX() + 3);
                }
                g.drawString(t, lx, ly);
            }
        }
    }

    /** Box plots (quartile boxes with whiskers) and candlesticks (open/close body with high/low wick). */
    private void paintBoxes(Graphics2D g, int k, ChartSeries s) {
        boolean right = "right".equals(s.axis);
        double band = plot.getWidth() / (isBandSpec() ? spec.categories.size() : Math.max(1, s.size()));
        double w = band * (1 - spec.bandGap) * 0.8;
        Color base = color(k);
        for (int i = 0; i < s.size(); i++) {
            double cx = px(s.x(i));
            double lo = at(s.low, i, s.y[i]), hi = at(s.high, i, s.y[i]);
            g.setStroke(new BasicStroke((float) Math.max(1.2, spec.fontSize * 0.1)));
            if (s.kind == ChartSeries.Kind.BOX) {
                double q1 = at(s.q1, i, s.y[i]), q3 = at(s.q3, i, s.y[i]);
                g.setColor(spec.text);
                g.draw(new Line2D.Double(cx, py(lo, right), cx, py(q1, right)));
                g.draw(new Line2D.Double(cx, py(q3, right), cx, py(hi, right)));
                g.draw(new Line2D.Double(cx - w / 4, py(lo, right), cx + w / 4, py(lo, right)));
                g.draw(new Line2D.Double(cx - w / 4, py(hi, right), cx + w / 4, py(hi, right)));
                Rectangle2D box = new Rectangle2D.Double(cx - w / 2, py(q3, right), w, Math.max(1, py(q1, right) - py(q3, right)));
                g.setColor(withAlpha(base, 0.55));
                g.fill(box);
                g.setColor(base);
                g.draw(box);
                g.setColor(spec.text);
                g.setStroke(new BasicStroke((float) Math.max(2, spec.fontSize * 0.2)));
                g.draw(new Line2D.Double(cx - w / 2, py(s.y[i], right), cx + w / 2, py(s.y[i], right)));
            } else {
                double open = at(s.open, i, s.y[i]), close = s.y[i];
                boolean up = close >= open;
                Color c = up ? new Color(0x16a34a) : new Color(0xdc2626);
                g.setColor(c);
                g.draw(new Line2D.Double(cx, py(hi, right), cx, py(lo, right)));
                double y1 = py(Math.max(open, close), right), y2 = py(Math.min(open, close), right);
                g.fill(new Rectangle2D.Double(cx - w / 2, y1, w, Math.max(1.5, y2 - y1)));
            }
        }
    }

    private boolean hasStackedBars() {
        for (ChartSeries s : spec.series) {
            if (s.kind == ChartSeries.Kind.BAR && stacked(s)) {
                return true;
            }
        }
        return false;
    }

    private void paintScatter(Graphics2D g, int k, ChartSeries s, Font small, FontMetrics fm) {
        List<Point2D.Double> pts = points(k, s);
        double[] sizeRange = s.size != null ? minMax(s.size) : null;
        double[] colorRange = s.colorValue != null ? minMax(s.colorValue) : null;
        for (int i = 0; i < pts.size(); i++) {
            Point2D.Double p = pts.get(i);
            if (p == null) {
                continue;
            }
            double sz = Math.max(3, s.width * 1.8);
            if (sizeRange != null && i < s.size.length) {
                double t = sizeRange[1] > sizeRange[0] ? (s.size[i] - sizeRange[0]) / (sizeRange[1] - sizeRange[0]) : 0.5;
                sz = spec.fontSize * (0.35 + 0.9 * Math.sqrt(Math.max(0, t)));
            }
            Color c = color(k);
            if (colorRange != null && i < s.colorValue.length) {
                c = NTxColorMaps.at(spec.colorMap, s.colorValue[i], colorRange[0], colorRange[1]);
            }
            double op = Double.isNaN(s.opacity) ? (sizeRange != null ? 0.65 : 0.9) : s.opacity;
            drawMarker(g, s.marker == null ? "circle" : s.marker, p.x, p.y, sz * progress, withAlpha(new Color(c.getRed(), c.getGreen(), c.getBlue(), 255), op), sizeRange == null);
        }
        paintDataLabels(g, k, s, pts, small, fm);
    }

    private void paintDataLabels(Graphics2D g, int k, ChartSeries s, List<Point2D.Double> pts, Font small, FontMetrics fm) {
        if ((!spec.dataLabels && s.pointLabels == null) || progress < 1) {
            return;
        }
        g.setFont(small);
        g.setColor(spec.text);
        for (int i = 0; i < pts.size(); i++) {
            Point2D.Double p = pts.get(i);
            if (p == null) {
                continue;
            }
            String t = s.pointLabels != null && i < s.pointLabels.length ? s.pointLabels[i] : format(s.y[i]);
            if (t == null || t.isEmpty()) {
                continue;
            }
            g.drawString(t, (float) (p.x - fm.stringWidth(t) / 2.0), (float) (p.y - spec.fontSize * 0.7));
        }
    }

    private void paintErrors(Graphics2D g, int k, ChartSeries s) {
        if (s.error == null) {
            return;
        }
        boolean right = "right".equals(s.axis);
        g.setColor(spec.text);
        g.setStroke(new BasicStroke((float) Math.max(1, spec.fontSize * 0.1)));
        double cap = spec.fontSize * 0.35;
        int barSlots = 1;
        for (int i = 0; i < s.size() && i < s.error.length; i++) {
            double e = Math.abs(s.error[i]);
            if (e == 0 || !Double.isFinite(highTop[k][i])) {
                continue;
            }
            double v = highTop[k][i];
            double cx = spec.horizontal ? 0 : px(s.x(i));
            if (spec.horizontal) {
                double cy = hy(s.x(i));
                double x1 = hx(v - e), x2 = hx(v + e);
                g.draw(new Line2D.Double(x1, cy, x2, cy));
                g.draw(new Line2D.Double(x1, cy - cap, x1, cy + cap));
                g.draw(new Line2D.Double(x2, cy - cap, x2, cy + cap));
            } else {
                double y1 = py(v - e, right), y2 = py(v + e, right);
                g.draw(new Line2D.Double(cx, y1, cx, y2));
                g.draw(new Line2D.Double(cx - cap, y1, cx + cap, y1));
                g.draw(new Line2D.Double(cx - cap, y2, cx + cap, y2));
            }
        }
    }

    private void drawMarker(Graphics2D g, String marker, double x, double y, double size, Color color, boolean outline) {
        double r = size;
        Shape sh = switch (marker) {
            case "square" -> new Rectangle2D.Double(x - r, y - r, 2 * r, 2 * r);
            case "diamond" -> {
                Path2D.Double d = new Path2D.Double();
                d.moveTo(x, y - r * 1.3);
                d.lineTo(x + r * 1.3, y);
                d.lineTo(x, y + r * 1.3);
                d.lineTo(x - r * 1.3, y);
                d.closePath();
                yield d;
            }
            case "triangle" -> {
                Path2D.Double d = new Path2D.Double();
                d.moveTo(x, y - r * 1.2);
                d.lineTo(x + r * 1.1, y + r * 0.9);
                d.lineTo(x - r * 1.1, y + r * 0.9);
                d.closePath();
                yield d;
            }
            case "cross" -> {
                Path2D.Double d = new Path2D.Double();
                d.moveTo(x - r, y - r);
                d.lineTo(x + r, y + r);
                d.moveTo(x - r, y + r);
                d.lineTo(x + r, y - r);
                yield d;
            }
            default -> new Ellipse2D.Double(x - r, y - r, 2 * r, 2 * r);
        };
        g.setColor(color);
        if ("cross".equals(marker)) {
            g.setStroke(new BasicStroke((float) Math.max(1.2, r * 0.5)));
            g.draw(sh);
            return;
        }
        g.fill(sh);
        if (outline) {
            g.setColor(new Color(255, 255, 255, 200));
            g.setStroke(new BasicStroke((float) Math.max(0.8, r * 0.25)));
            g.draw(sh);
        }
    }

    // ------------------------------------------------------------------ reference lines, trends

    private void paintLinesAnnotations(Graphics2D g, Font small, FontMetrics fm) {
        for (Annotation a : spec.annotations) {
            Color c = a.color != null ? a.color : spec.axisColor;
            g.setColor(c);
            g.setStroke(dashStroke(a.dash, Math.max(1.2f, (float) (spec.fontSize * 0.1))));
            switch (a.kind) {
                case HLINE -> {
                    double y = spec.horizontal ? plot.getY() : py(a.a, false);
                    if (spec.horizontal) {
                        double x = hx(a.a);
                        g.draw(new Line2D.Double(x, plot.getY(), x, plot.getMaxY()));
                        label(g, a.text, x + 3, plot.getY() + fm.getAscent() + 2, small, fm, c);
                    } else {
                        g.draw(new Line2D.Double(plot.getX(), y, plot.getMaxX(), y));
                        label(g, a.text, plot.getX() + 4, y - 3, small, fm, c);
                    }
                }
                case VLINE -> {
                    double x = px(a.a);
                    g.draw(new Line2D.Double(x, plot.getY(), x, plot.getMaxY()));
                    label(g, a.text, x + 3, plot.getY() + fm.getAscent() + 2, small, fm, c);
                }
                case LABEL -> {
                    double x = px(a.a), y = py(a.b, false);
                    g.setStroke(new BasicStroke(1f));
                    g.fill(new Ellipse2D.Double(x - 3, y - 3, 6, 6));
                    double tw = fm.stringWidth(a.text == null ? "" : a.text);
                    boolean flip = x + 12 + tw > plot.getMaxX();
                    double lx = flip ? x - 12 - tw : x + 12;
                    double ly = y - 12 < plot.getY() + fm.getAscent() ? y + 14 + fm.getAscent() : y - 12;
                    g.draw(new Line2D.Double(x, y, flip ? lx + tw : lx, ly - fm.getAscent() / 2.0));
                    label(g, a.text, lx, ly, small, fm, spec.text);
                }
                case TREND -> paintTrend(g, a, small, fm);
                case MOVING_AVERAGE -> paintMovingAverage(g, a);
                default -> {
                }
            }
        }
    }

    private Stroke dashStroke(String dash, float w) {
        return switch (dash == null ? "solid" : dash) {
            case "dashed" -> new BasicStroke(w, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10, new float[]{w * 4, w * 3}, 0);
            case "dotted" -> new BasicStroke(w, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND, 10, new float[]{0.1f, w * 2.5f}, 0);
            default -> new BasicStroke(w);
        };
    }

    private void label(Graphics2D g, String text, double x, double y, Font small, FontMetrics fm, Color c) {
        if (text == null || text.isEmpty()) {
            return;
        }
        g.setFont(small);
        g.setColor(c);
        g.drawString(text, (float) x, (float) y);
    }

    /** Least squares line of series {@code a.a}; returns {slope, intercept, r2}. */
    public static double[] regression(double[] x, double[] y) {
        int n = Math.min(x.length, y.length);
        double sx = 0, sy = 0, sxx = 0, sxy = 0, syy = 0;
        int m = 0;
        for (int i = 0; i < n; i++) {
            if (!Double.isFinite(x[i]) || !Double.isFinite(y[i])) {
                continue;
            }
            sx += x[i];
            sy += y[i];
            sxx += x[i] * x[i];
            sxy += x[i] * y[i];
            syy += y[i] * y[i];
            m++;
        }
        double den = m * sxx - sx * sx;
        if (m < 2 || den == 0) {
            return new double[]{0, m == 0 ? 0 : sy / m, 0};
        }
        double slope = (m * sxy - sx * sy) / den;
        double icpt = (sy - slope * sx) / m;
        double ssTot = syy - sy * sy / m;
        double ssRes = 0;
        for (int i = 0; i < n; i++) {
            if (Double.isFinite(x[i]) && Double.isFinite(y[i])) {
                double e = y[i] - (slope * x[i] + icpt);
                ssRes += e * e;
            }
        }
        return new double[]{slope, icpt, ssTot <= 0 ? 1 : 1 - ssRes / ssTot};
    }

    private void paintTrend(Graphics2D g, Annotation a, Font small, FontMetrics fm) {
        int idx = (int) a.a;
        if (idx < 0 || idx >= spec.series.size() || spec.horizontal) {
            return;
        }
        ChartSeries s = spec.series.get(idx);
        double[] xs2 = new double[s.size()];
        for (int i = 0; i < xs2.length; i++) {
            xs2[i] = s.x(i);
        }
        double[] r = regression(xs2, s.y);
        double x1 = xs.min(), x2 = xs.max();
        boolean right = "right".equals(s.axis);
        g.draw(new Line2D.Double(px(x1), py(r[0] * x1 + r[1], right), px(x2), py(r[0] * x2 + r[1], right)));
        String t = a.text != null ? a.text : String.format(Locale.ROOT, "y = %.3g x %s %.3g   R² = %.2f", r[0], r[1] < 0 ? "-" : "+", Math.abs(r[1]), r[2]);
        label(g, t, plot.getX() + 6, plot.getY() + fm.getAscent() + 4, small, fm, a.color != null ? a.color : spec.text);
    }

    private void paintMovingAverage(Graphics2D g, Annotation a) {
        int idx = (int) a.a;
        int w = Math.max(2, (int) a.b);
        if (idx < 0 || idx >= spec.series.size() || spec.horizontal) {
            return;
        }
        ChartSeries s = spec.series.get(idx);
        boolean right = "right".equals(s.axis);
        Path2D.Double p = new Path2D.Double();
        boolean started = false;
        for (int i = w - 1; i < s.size(); i++) {
            double sum = 0;
            for (int j = 0; j < w; j++) {
                sum += s.y[i - j];
            }
            double x = px(s.x(i));
            double y = py(sum / w, right);
            if (!started) {
                p.moveTo(x, y);
                started = true;
            } else {
                p.lineTo(x, y);
            }
        }
        g.draw(p);
    }

    // ------------------------------------------------------------------ helpers

    private static double[] minMax(double[] v) {
        double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
        for (double d : v) {
            if (Double.isFinite(d)) {
                lo = Math.min(lo, d);
                hi = Math.max(hi, d);
            }
        }
        return lo > hi ? new double[]{0, 1} : new double[]{lo, hi};
    }

    private String format(double v) {
        if (spec.labelFormat != null && !spec.labelFormat.isBlank()) {
            try {
                return String.format(Locale.ROOT, spec.labelFormat, v);
            } catch (Exception ignore) {
            }
        }
        return NiceTicks.format(v, Math.abs(v - Math.rint(v)) < 1e-9 ? 1 : 0.01);
    }
}
