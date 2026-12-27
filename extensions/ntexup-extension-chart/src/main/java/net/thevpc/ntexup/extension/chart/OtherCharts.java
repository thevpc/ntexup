package net.thevpc.ntexup.extension.chart;

import net.thevpc.ntexup.api.util.NTxColorMaps;
import net.thevpc.ntexup.extension.chart.model.ChartSeries;
import net.thevpc.ntexup.extension.chart.model.ChartSpec;
import net.thevpc.ntexup.extension.chart.scale.NiceTicks;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Arc2D;
import java.awt.geom.Area;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Charts that do not use cartesian axes: pie, donut, radar, heat map, treemap, funnel, gauge and sparkline.
 * Values come from the first series (or from every series for radar and heat map); category names label them.
 */
public final class OtherCharts {
    private OtherCharts() {
    }

    public static boolean handles(String type) {
        return switch (type) {
            case "pie", "donut", "radar", "polar", "heatmap", "treemap", "funnel", "gauge", "sparkline" -> true;
            default -> false;
        };
    }

    private static Color color(ChartSpec spec, int i) {
        ChartSeries s = i < spec.series.size() ? spec.series.get(i) : null;
        if (s != null && s.color != null) {
            return s.color;
        }
        return slice(spec, i);
    }

    private static Color slice(ChartSpec spec, int i) {
        List<Color> p = spec.palette;
        return p != null && !p.isEmpty() ? p.get(i % p.size()) : ChartPainter.DEFAULT_PALETTE[i % ChartPainter.DEFAULT_PALETTE.length];
    }

    private static String cat(ChartSpec spec, int i) {
        return spec.categories != null && i < spec.categories.size() ? spec.categories.get(i) : "#" + (i + 1);
    }

    public static void paint(Graphics2D g0, Rectangle2D box, ChartSpec spec, String type, double progress, double gaugeMin, double gaugeMax, double holeRatio) {
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            if (spec.background != null) {
                g.setColor(spec.background);
                g.fill(box);
            }
            double fs = spec.fontSize;
            Font base = g.getFont().deriveFont(Font.PLAIN, (float) fs);
            Font titleFont = base.deriveFont(Font.BOLD, (float) (fs * 1.25));
            g.setFont(base);
            FontMetrics fm = g.getFontMetrics();
            double top = box.getY() + fs * 0.4;
            if (spec.title != null && !spec.title.isBlank() && !"sparkline".equals(type)) {
                g.setFont(titleFont);
                g.setColor(spec.text);
                FontMetrics ft = g.getFontMetrics();
                g.drawString(spec.title, (float) (box.getCenterX() - ft.stringWidth(spec.title) / 2.0), (float) (top + ft.getAscent()));
                top += ft.getHeight() + fs * 0.3;
                g.setFont(base);
            }
            Rectangle2D area = new Rectangle2D.Double(box.getX() + fs * 0.5, top, box.getWidth() - fs, box.getMaxY() - top - fs * 0.4);
            switch (type) {
                case "pie" -> pie(g, area, spec, progress, 0);
                case "donut" -> pie(g, area, spec, progress, holeRatio);
                case "radar" -> radar(g, area, spec, progress, fm);
                case "polar" -> polar(g, area, spec, progress, fm);
                case "heatmap" -> heatmap(g, area, spec, fm);
                case "treemap" -> treemap(g, area, spec, progress, fm);
                case "funnel" -> funnel(g, area, spec, progress, fm);
                case "gauge" -> gauge(g, area, spec, progress, gaugeMin, gaugeMax);
                case "sparkline" -> sparkline(g, box, spec, progress);
                default -> {
                }
            }
        } finally {
            g.dispose();
        }
    }

    private static double[] values(ChartSpec spec) {
        return spec.series.isEmpty() || spec.series.get(0).y == null ? new double[0] : spec.series.get(0).y;
    }

    // ---------------------------------------------------------------- pie, donut

    private static void pie(Graphics2D g, Rectangle2D area, ChartSpec spec, double progress, double hole) {
        double[] v = values(spec);
        double total = 0;
        for (double d : v) {
            total += Math.max(0, d);
        }
        if (total <= 0) {
            return;
        }
        double fs = spec.fontSize;
        FontMetrics fm = g.getFontMetrics();
        boolean legendRight = !"none".equals(spec.legend);
        double legendW = 0;
        if (legendRight) {
            for (int i = 0; i < v.length; i++) {
                legendW = Math.max(legendW, fm.stringWidth(cat(spec, i)));
            }
            legendW += fs * 3.2;
        }
        double size = Math.min(area.getWidth() - legendW, area.getHeight()) - fs * 0.5;
        if (size < 20) {
            return;
        }
        double cx = area.getX() + (area.getWidth() - legendW) / 2;
        double cy = area.getCenterY();
        double r = size / 2;
        double start = 90;
        double sweepAll = 360 * progress;
        double acc = 0;
        for (int i = 0; i < v.length; i++) {
            double part = Math.max(0, v[i]) / total * 360;
            double a0 = acc;
            acc += part;
            double visible = Math.max(0, Math.min(part, sweepAll - a0));
            if (visible <= 0) {
                continue;
            }
            Arc2D.Double arc = new Arc2D.Double(cx - r, cy - r, 2 * r, 2 * r, start - a0, -visible, Arc2D.PIE);
            Area shape = new Area(arc);
            if (hole > 0) {
                shape.subtract(new Area(new Ellipse2D.Double(cx - r * hole, cy - r * hole, 2 * r * hole, 2 * r * hole)));
            }
            g.setColor(slice(spec, i));
            g.fill(shape);
            g.setColor(spec.background != null ? spec.background : new Color(255, 255, 255, 230));
            g.setStroke(new BasicStroke((float) Math.max(1, fs * 0.12)));
            g.draw(shape);
            if (progress >= 1 && part > 14) {
                double mid = Math.toRadians(start - a0 - part / 2);
                double lr = hole > 0 ? r * (1 + hole) / 2 : r * 0.65;
                String t = String.format(Locale.ROOT, "%.0f%%", v[i] / total * 100);
                g.setColor(contrast(slice(spec, i)));
                g.drawString(t, (float) (cx + Math.cos(mid) * lr - fm.stringWidth(t) / 2.0), (float) (cy - Math.sin(mid) * lr + fm.getAscent() / 2.0 - 1));
            }
        }
        if (hole > 0 && spec.title == null && progress >= 1) {
            String t = NiceTicks.format(total, 1);
            g.setColor(spec.text);
            g.drawString(t, (float) (cx - fm.stringWidth(t) / 2.0), (float) (cy + fm.getAscent() / 2.0 - 1));
        }
        if (legendRight) {
            double lx = area.getMaxX() - legendW + fs * 0.4;
            double ly = cy - v.length * fm.getHeight() * 1.2 / 2 + fm.getAscent();
            for (int i = 0; i < v.length; i++) {
                g.setColor(slice(spec, i));
                g.fill(new Rectangle2D.Double(lx, ly - fm.getAscent() * 0.75, fs, fm.getAscent() * 0.75));
                g.setColor(spec.text);
                g.drawString(cat(spec, i), (float) (lx + fs * 1.4), (float) ly);
                ly += fm.getHeight() * 1.2;
            }
        }
    }

    static Color contrast(Color c) {
        double l = 0.299 * c.getRed() + 0.587 * c.getGreen() + 0.114 * c.getBlue();
        return l > 150 ? new Color(0x111111) : Color.WHITE;
    }

    // ---------------------------------------------------------------- radar

    private static void radar(Graphics2D g, Rectangle2D area, ChartSpec spec, double progress, FontMetrics fm) {
        int n = spec.categories == null ? 0 : spec.categories.size();
        for (ChartSeries s : spec.series) {
            n = Math.max(n, s.size());
        }
        if (n < 3) {
            return;
        }
        double max = 0;
        for (ChartSeries s : spec.series) {
            for (double d : s.y) {
                max = Math.max(max, d);
            }
        }
        if (spec.y.max != null) {
            max = spec.y.max;
        }
        double[] ext = NiceTicks.extend(0, max <= 0 ? 1 : max, 4);
        max = ext[1];
        double fs = spec.fontSize;
        double legendH = spec.series.size() > 1 && !"none".equals(spec.legend) ? fm.getHeight() + fs * 0.6 : 0;
        double r = Math.min(area.getWidth(), area.getHeight() - legendH) / 2 - fm.getHeight() * 1.6;
        if (r < 20) {
            return;
        }
        double cx = area.getCenterX(), cy = area.getY() + (area.getHeight() - legendH) / 2;
        g.setStroke(new BasicStroke((float) Math.max(0.8, fs * 0.06)));
        int rings = 4;
        for (int k = 1; k <= rings; k++) {
            Path2D.Double ring = new Path2D.Double();
            for (int i = 0; i < n; i++) {
                double a = -Math.PI / 2 + 2 * Math.PI * i / n;
                double x = cx + Math.cos(a) * r * k / rings, y = cy + Math.sin(a) * r * k / rings;
                if (i == 0) {
                    ring.moveTo(x, y);
                } else {
                    ring.lineTo(x, y);
                }
            }
            ring.closePath();
            g.setColor(spec.gridColor);
            g.draw(ring);
            if (k == rings) {
                g.setColor(spec.text);
                String t = NiceTicks.format(max, max / rings);
                g.drawString(t, (float) (cx + 4), (float) (cy - r + fm.getAscent()));
            }
        }
        for (int i = 0; i < n; i++) {
            double a = -Math.PI / 2 + 2 * Math.PI * i / n;
            g.setColor(spec.gridColor);
            g.draw(new Line2D.Double(cx, cy, cx + Math.cos(a) * r, cy + Math.sin(a) * r));
            String t = cat(spec, i);
            double lx = cx + Math.cos(a) * (r + fs * 0.6);
            double ly = cy + Math.sin(a) * (r + fs * 0.6);
            double tw = fm.stringWidth(t);
            double ax = Math.cos(a) > 0.3 ? 0 : Math.cos(a) < -0.3 ? -tw : -tw / 2;
            double ay = Math.sin(a) > 0.3 ? fm.getAscent() : Math.sin(a) < -0.3 ? 0 : fm.getAscent() / 2.0;
            g.setColor(spec.text);
            g.drawString(t, (float) (lx + ax), (float) (ly + ay - 1));
        }
        for (int k = 0; k < spec.series.size(); k++) {
            ChartSeries s = spec.series.get(k);
            Path2D.Double poly = new Path2D.Double();
            for (int i = 0; i < n; i++) {
                double v = i < s.size() ? Math.max(0, s.y[i]) / max : 0;
                double a = -Math.PI / 2 + 2 * Math.PI * i / n;
                double x = cx + Math.cos(a) * r * v * progress, y = cy + Math.sin(a) * r * v * progress;
                if (i == 0) {
                    poly.moveTo(x, y);
                } else {
                    poly.lineTo(x, y);
                }
            }
            poly.closePath();
            Color c = color(spec, k);
            g.setColor(new Color(c.getRed(), c.getGreen(), c.getBlue(), 70));
            g.fill(poly);
            g.setColor(c);
            g.setStroke(new BasicStroke((float) Math.max(1.5, fs * 0.15), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(poly);
        }
        if (legendH > 0) {
            double total = 0;
            for (ChartSeries s : spec.series) {
                total += fs * 1.4 + fm.stringWidth(s.name == null ? "" : s.name) + fs;
            }
            double x = area.getCenterX() - total / 2;
            double y = area.getMaxY() - fm.getDescent();
            for (int k = 0; k < spec.series.size(); k++) {
                String nm = spec.series.get(k).name == null ? "" : spec.series.get(k).name;
                g.setColor(color(spec, k));
                g.fill(new Rectangle2D.Double(x, y - fm.getAscent() * 0.75, fs, fm.getAscent() * 0.75));
                g.setColor(spec.text);
                g.drawString(nm, (float) (x + fs * 1.4), (float) y);
                x += fs * 1.4 + fm.stringWidth(nm) + fs;
            }
        }
    }

    // ---------------------------------------------------------------- polar

    /** Curves in polar coordinates: x is the angle in degrees (0 at the right, counter clockwise), y the radius. */
    private static void polar(Graphics2D g, Rectangle2D area, ChartSpec spec, double progress, FontMetrics fm) {
        double max = 0;
        for (ChartSeries s : spec.series) {
            for (double d : s.y) {
                if (Double.isFinite(d)) {
                    max = Math.max(max, Math.abs(d));
                }
            }
        }
        if (spec.y.max != null) {
            max = spec.y.max;
        }
        if (max <= 0) {
            return;
        }
        double[] ext = NiceTicks.extend(0, max, 4);
        max = ext[1];
        double fs = spec.fontSize;
        double r = Math.min(area.getWidth(), area.getHeight()) / 2 - fm.getHeight() * 1.4;
        if (r < 20) {
            return;
        }
        double cx = area.getCenterX(), cy = area.getCenterY();
        g.setStroke(new BasicStroke((float) Math.max(0.8, fs * 0.06)));
        int rings = 4;
        for (int k = 1; k <= rings; k++) {
            double rr = r * k / rings;
            g.setColor(spec.gridColor);
            g.draw(new Ellipse2D.Double(cx - rr, cy - rr, 2 * rr, 2 * rr));
            String t = NiceTicks.format(max * k / rings, max / rings);
            g.setColor(spec.text);
            g.drawString(t, (float) (cx + 3), (float) (cy - rr + fm.getAscent()));
        }
        for (int a = 0; a < 360; a += 30) {
            double rad = Math.toRadians(a);
            g.setColor(spec.gridColor);
            g.draw(new Line2D.Double(cx, cy, cx + Math.cos(rad) * r, cy - Math.sin(rad) * r));
            String t = a + "°";
            double lx = cx + Math.cos(rad) * (r + fs * 0.9);
            double ly = cy - Math.sin(rad) * (r + fs * 0.9);
            g.setColor(spec.text);
            g.drawString(t, (float) (lx - fm.stringWidth(t) / 2.0), (float) (ly + fm.getAscent() / 2.0 - 1));
        }
        for (int k = 0; k < spec.series.size(); k++) {
            ChartSeries s = spec.series.get(k);
            Path2D.Double p = new Path2D.Double();
            boolean pen = false;
            int shown = Math.max(1, (int) Math.ceil(s.size() * progress));
            for (int i = 0; i < shown; i++) {
                if (!Double.isFinite(s.y[i])) {
                    pen = false;
                    continue;
                }
                double rad = Math.toRadians(s.x(i));
                double x = cx + Math.cos(rad) * r * s.y[i] / max, y = cy - Math.sin(rad) * r * s.y[i] / max;
                if (!pen) {
                    p.moveTo(x, y);
                    pen = true;
                } else {
                    p.lineTo(x, y);
                }
            }
            g.setColor(color(spec, k));
            g.setStroke(new BasicStroke((float) Math.max(1.5, s.width), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            g.draw(p);
        }
    }

    // ---------------------------------------------------------------- heat map

    private static void heatmap(Graphics2D g, Rectangle2D area, ChartSpec spec, FontMetrics fm) {
        int rows = spec.series.size();
        int cols = 0;
        for (ChartSeries s : spec.series) {
            cols = Math.max(cols, s.size());
        }
        if (rows == 0 || cols == 0) {
            return;
        }
        double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
        for (ChartSeries s : spec.series) {
            for (double d : s.y) {
                if (Double.isFinite(d)) {
                    lo = Math.min(lo, d);
                    hi = Math.max(hi, d);
                }
            }
        }
        if (spec.y.min != null) {
            lo = spec.y.min;
        }
        if (spec.y.max != null) {
            hi = spec.y.max;
        }
        double fs = spec.fontSize;
        double labelW = 0;
        for (ChartSeries s : spec.series) {
            labelW = Math.max(labelW, fm.stringWidth(s.name == null ? "" : s.name));
        }
        double barW = fs * 1.2;
        double barGap = fs * 3.2;
        double gx = area.getX() + labelW + fs * 0.6;
        double gy = area.getY();
        double gw = area.getWidth() - labelW - fs * 0.6 - barGap - barW;
        double gh = area.getHeight() - fm.getHeight() - fs * 0.5;
        if (gw < 20 || gh < 20) {
            return;
        }
        double cw = gw / cols, ch = gh / rows;
        for (int r = 0; r < rows; r++) {
            ChartSeries s = spec.series.get(r);
            g.setColor(spec.text);
            String nm = s.name == null ? "" : s.name;
            g.drawString(nm, (float) (gx - fs * 0.4 - fm.stringWidth(nm)), (float) (gy + r * ch + ch / 2 + fm.getAscent() / 2.0 - 1));
            for (int c = 0; c < cols; c++) {
                double v = c < s.size() ? s.y[c] : Double.NaN;
                Color col = Double.isFinite(v) ? NTxColorMaps.at(spec.colorMap, v, lo, hi) : new Color(0, 0, 0, 15);
                g.setColor(col);
                g.fill(new Rectangle2D.Double(gx + c * cw + 0.5, gy + r * ch + 0.5, cw - 1, ch - 1));
                if (spec.dataLabels && Double.isFinite(v)) {
                    String t = NiceTicks.format(v, Math.abs(v - Math.rint(v)) < 1e-9 ? 1 : 0.1);
                    g.setColor(contrast(col));
                    g.drawString(t, (float) (gx + c * cw + cw / 2 - fm.stringWidth(t) / 2.0), (float) (gy + r * ch + ch / 2 + fm.getAscent() / 2.0 - 1));
                }
            }
        }
        for (int c = 0; c < cols; c++) {
            String t = cat(spec, c);
            g.setColor(spec.text);
            g.drawString(t, (float) (gx + c * cw + cw / 2 - fm.stringWidth(t) / 2.0), (float) (gy + gh + fm.getAscent() + 2));
        }
        // colour scale legend (vertical bar)
        double bx = gx + gw + barGap / 2;
        int steps = 48;
        for (int i = 0; i < steps; i++) {
            g.setColor(NTxColorMaps.at(spec.colorMap, 1 - (i + 0.5) / steps));
            g.fill(new Rectangle2D.Double(bx, gy + gh * i / steps, barW, gh / steps + 0.6));
        }
        g.setColor(spec.text);
        g.drawString(NiceTicks.format(hi, (hi - lo) / 5), (float) (bx + barW + 3), (float) (gy + fm.getAscent()));
        g.drawString(NiceTicks.format(lo, (hi - lo) / 5), (float) (bx + barW + 3), (float) (gy + gh));
    }

    // ---------------------------------------------------------------- treemap

    /** Squarified layout of {@code values} (descending order recommended) in {@code r}. */
    static List<Rectangle2D> squarify(double[] values, Rectangle2D r) {
        int n = values.length;
        double total = 0;
        for (double v : values) {
            total += Math.max(0, v);
        }
        Rectangle2D[] out = new Rectangle2D[n];
        if (total <= 0) {
            return new ArrayList<>();
        }
        Integer[] order = new Integer[n];
        for (int i = 0; i < n; i++) {
            order[i] = i;
        }
        java.util.Arrays.sort(order, (a, b) -> Double.compare(values[b], values[a]));
        double x = r.getX(), y = r.getY(), w = r.getWidth(), h = r.getHeight();
        double scale = w * h / total;
        int i = 0;
        while (i < n) {
            boolean horizontal = w >= h;
            double side = horizontal ? h : w;
            List<Integer> row = new ArrayList<>();
            double rowArea = 0;
            double best = Double.POSITIVE_INFINITY;
            int j = i;
            while (j < n) {
                double a = Math.max(0, values[order[j]]) * scale;
                double newArea = rowArea + a;
                double min = Math.min(rowArea == 0 ? a : Math.min(a, minOf(values, order, i, j, scale)), a);
                double max = Math.max(a, maxOf(values, order, i, j, scale));
                double worst = Math.max(side * side * max / (newArea * newArea), newArea * newArea / (side * side * Math.max(1e-9, min)));
                if (!row.isEmpty() && worst > best) {
                    break;
                }
                best = worst;
                row.add(order[j]);
                rowArea = newArea;
                j++;
            }
            double thick = rowArea / side;
            double pos = horizontal ? y : x;
            for (int idx : row) {
                double a = Math.max(0, values[idx]) * scale;
                double len = thick == 0 ? 0 : a / thick;
                out[idx] = horizontal ? new Rectangle2D.Double(x, pos, thick, len) : new Rectangle2D.Double(pos, y, len, thick);
                pos += len;
            }
            if (horizontal) {
                x += thick;
                w -= thick;
            } else {
                y += thick;
                h -= thick;
            }
            i = j;
        }
        List<Rectangle2D> list = new ArrayList<>();
        for (Rectangle2D q : out) {
            list.add(q == null ? new Rectangle2D.Double(0, 0, 0, 0) : q);
        }
        return list;
    }

    private static double minOf(double[] v, Integer[] order, int from, int to, double scale) {
        double m = Double.POSITIVE_INFINITY;
        for (int k = from; k < to; k++) {
            m = Math.min(m, Math.max(0, v[order[k]]) * scale);
        }
        return m;
    }

    private static double maxOf(double[] v, Integer[] order, int from, int to, double scale) {
        double m = 0;
        for (int k = from; k < to; k++) {
            m = Math.max(m, Math.max(0, v[order[k]]) * scale);
        }
        return m;
    }

    private static void treemap(Graphics2D g, Rectangle2D area, ChartSpec spec, double progress, FontMetrics fm) {
        double[] v = values(spec);
        List<Rectangle2D> cells = squarify(v, area);
        for (int i = 0; i < cells.size(); i++) {
            Rectangle2D c = cells.get(i);
            if (c.getWidth() <= 0 || c.getHeight() <= 0) {
                continue;
            }
            Rectangle2D shown = new Rectangle2D.Double(c.getX(), c.getY(), c.getWidth() * progress, c.getHeight() * progress);
            g.setColor(slice(spec, i));
            g.fill(new Rectangle2D.Double(shown.getX() + 1, shown.getY() + 1, Math.max(0, shown.getWidth() - 2), Math.max(0, shown.getHeight() - 2)));
            String t = cat(spec, i);
            if (progress >= 1 && c.getWidth() > fm.stringWidth(t) + 8 && c.getHeight() > fm.getHeight() + 4) {
                g.setColor(contrast(slice(spec, i)));
                g.drawString(t, (float) (c.getX() + 5), (float) (c.getY() + fm.getAscent() + 3));
                String val = NiceTicks.format(v[i], Math.abs(v[i] - Math.rint(v[i])) < 1e-9 ? 1 : 0.1);
                if (c.getHeight() > fm.getHeight() * 2 + 6) {
                    g.drawString(val, (float) (c.getX() + 5), (float) (c.getY() + fm.getAscent() * 2 + 5));
                }
            }
        }
    }

    // ---------------------------------------------------------------- funnel

    private static void funnel(Graphics2D g, Rectangle2D area, ChartSpec spec, double progress, FontMetrics fm) {
        double[] v = values(spec);
        if (v.length == 0) {
            return;
        }
        double max = 0;
        for (double d : v) {
            max = Math.max(max, d);
        }
        if (max <= 0) {
            return;
        }
        double gap = spec.fontSize * 0.25;
        double rowH = (area.getHeight() - gap * (v.length - 1)) / v.length;
        for (int i = 0; i < v.length; i++) {
            double topW = area.getWidth() * (v[i] / max) * progress;
            double botW = area.getWidth() * (i + 1 < v.length ? v[i + 1] / max : v[i] / max * 0.8) * progress;
            double y = area.getY() + i * (rowH + gap);
            Path2D.Double p = new Path2D.Double();
            p.moveTo(area.getCenterX() - topW / 2, y);
            p.lineTo(area.getCenterX() + topW / 2, y);
            p.lineTo(area.getCenterX() + botW / 2, y + rowH);
            p.lineTo(area.getCenterX() - botW / 2, y + rowH);
            p.closePath();
            g.setColor(slice(spec, i));
            g.fill(p);
            if (progress >= 1) {
                String t = cat(spec, i) + "  " + NiceTicks.format(v[i], Math.abs(v[i] - Math.rint(v[i])) < 1e-9 ? 1 : 0.1);
                double fit = Math.min(topW, botW) - 8;
                if (fm.stringWidth(t) <= fit) {
                    g.setColor(contrast(slice(spec, i)));
                    g.drawString(t, (float) (area.getCenterX() - fm.stringWidth(t) / 2.0), (float) (y + rowH / 2 + fm.getAscent() / 2.0 - 1));
                } else {
                    g.setColor(spec.text);
                    g.drawString(t, (float) (area.getCenterX() + Math.max(topW, botW) / 2 + 6), (float) (y + rowH / 2 + fm.getAscent() / 2.0 - 1));
                }
            }
        }
    }

    // ---------------------------------------------------------------- gauge

    private static void gauge(Graphics2D g, Rectangle2D area, ChartSpec spec, double progress, double min, double max) {
        double[] v = values(spec);
        double value = v.length == 0 ? 0 : v[0];
        double t = max > min ? Math.max(0, Math.min(1, (value - min) / (max - min))) : 0;
        double fs = spec.fontSize;
        double r = Math.min(area.getWidth() / 2, area.getHeight() * 0.9) - fs * 0.5;
        if (r < 15) {
            return;
        }
        double cx = area.getCenterX(), cy = area.getY() + area.getHeight() * 0.5 + r * 0.45;
        double thick = r * 0.28;
        Area track = ring(cx, cy, r, thick, 180, -180);
        g.setColor(spec.gridColor.getAlpha() < 80 ? new Color(0, 0, 0, 30) : spec.gridColor);
        g.fill(track);
        Color c = color(spec, 0);
        g.setColor(c);
        g.fill(ring(cx, cy, r, thick, 180, -180 * t * progress));
        FontMetrics fm = g.getFontMetrics(g.getFont().deriveFont(Font.BOLD, (float) (fs * 2.2)));
        g.setFont(g.getFont().deriveFont(Font.BOLD, (float) (fs * 2.2)));
        String val = NiceTicks.format(value, Math.abs(value - Math.rint(value)) < 1e-9 ? 1 : 0.1);
        g.setColor(spec.text);
        g.drawString(val, (float) (cx - fm.stringWidth(val) / 2.0), (float) (cy - r * 0.1));
        g.setFont(g.getFont().deriveFont(Font.PLAIN, (float) (fs * 0.9)));
        FontMetrics fs2 = g.getFontMetrics();
        g.drawString(NiceTicks.format(min, 1), (float) (cx - r + thick / 2 - fs2.stringWidth(NiceTicks.format(min, 1)) / 2.0), (float) (cy + fs2.getAscent() + 2));
        g.drawString(NiceTicks.format(max, 1), (float) (cx + r - thick / 2 - fs2.stringWidth(NiceTicks.format(max, 1)) / 2.0), (float) (cy + fs2.getAscent() + 2));
    }

    private static Area ring(double cx, double cy, double r, double thick, double startDeg, double sweepDeg) {
        Area a = new Area(new Arc2D.Double(cx - r, cy - r, 2 * r, 2 * r, startDeg, sweepDeg, Arc2D.PIE));
        a.subtract(new Area(new Ellipse2D.Double(cx - r + thick, cy - r + thick, 2 * (r - thick), 2 * (r - thick))));
        return a;
    }

    // ---------------------------------------------------------------- sparkline

    private static void sparkline(Graphics2D g, Rectangle2D box, ChartSpec spec, double progress) {
        double[] v = values(spec);
        if (v.length < 2) {
            return;
        }
        double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
        for (double d : v) {
            lo = Math.min(lo, d);
            hi = Math.max(hi, d);
        }
        if (hi == lo) {
            hi = lo + 1;
        }
        double pad = Math.max(2, Math.min(box.getHeight() * 0.12, 6));
        Path2D.Double p = new Path2D.Double();
        int shown = Math.max(2, (int) Math.ceil(v.length * progress));
        double lastX = 0, lastY = 0;
        for (int i = 0; i < shown; i++) {
            double x = box.getX() + pad + (box.getWidth() - 2 * pad) * i / (v.length - 1);
            double y = box.getMaxY() - pad - (box.getHeight() - 2 * pad) * (v[i] - lo) / (hi - lo);
            if (i == 0) {
                p.moveTo(x, y);
            } else {
                p.lineTo(x, y);
            }
            lastX = x;
            lastY = y;
        }
        Color c = color(spec, 0);
        g.setColor(c);
        g.setStroke(new BasicStroke((float) Math.max(1.5, Math.min(box.getHeight() * 0.06, 3)), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.draw(p);
        g.fill(new Ellipse2D.Double(lastX - 3, lastY - 3, 6, 6));
    }
}
