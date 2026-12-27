package net.thevpc.ntexup.api.ink;

import java.util.Arrays;

/**
 * One drawn mark on a slide. Coordinates are fractions of the page ({@code x} of its width, {@code y} of its
 * height, both 0 to 1) and the width is a fraction of the page height, so a mark lands on the same place of the
 * slide whatever the window size, zoom or output resolution.
 *
 * <p>Points: a freehand stroke ({@link Kind#PEN}, {@link Kind#MARKER}) keeps its sampled points; a
 * {@link Kind#LINE} two (start, end); a {@link Kind#CURVE} three (start, control, end) of a quadratic curve whose
 * control point can be dragged afterwards.
 */
public final class NTxInkStroke {
    public enum Kind {PEN, MARKER, LINE, CURVE}

    private final String id;
    private final Kind kind;
    private final int argb;
    private final double width;
    private final double[] points;

    public NTxInkStroke(String id, Kind kind, int argb, double width, double[] points) {
        this.id = id;
        this.kind = kind;
        this.argb = argb;
        this.width = width;
        this.points = points.clone();
    }

    public String id() {
        return id;
    }

    public Kind kind() {
        return kind;
    }

    public int argb() {
        return argb;
    }

    public double width() {
        return width;
    }

    public int pointCount() {
        return points.length / 2;
    }

    public double x(int i) {
        return points[2 * i];
    }

    public double y(int i) {
        return points[2 * i + 1];
    }

    public double[] points() {
        return points.clone();
    }

    public NTxInkStroke withPoints(double[] newPoints) {
        return new NTxInkStroke(id, kind, argb, width, newPoints);
    }

    public NTxInkStroke moved(double dx, double dy) {
        double[] p = points.clone();
        for (int i = 0; i < p.length; i += 2) {
            p[i] += dx;
            p[i + 1] += dy;
        }
        return withPoints(p);
    }

    /** The same stroke with point {@code i} put at ({@code x}, {@code y}): how the control point of a curve is edited. */
    public NTxInkStroke withPoint(int i, double x, double y) {
        double[] p = points.clone();
        p[2 * i] = x;
        p[2 * i + 1] = y;
        return withPoints(p);
    }

    /**
     * Distance from (x, y) to the mark, in page fractions of the page height (x is scaled by {@code aspect},
     * the page's width over its height, so the distance is a true distance).
     */
    public double distance(double x, double y, double aspect) {
        int n = pointCount();
        if (n == 0) {
            return Double.MAX_VALUE;
        }
        double best = Double.MAX_VALUE;
        if (kind == Kind.CURVE && n == 3) {
            int steps = 24;
            double px = x(0), py = y(0);
            for (int s = 1; s <= steps; s++) {
                double t = s / (double) steps;
                double u = 1 - t;
                double cx = u * u * x(0) + 2 * u * t * x(1) + t * t * x(2);
                double cy = u * u * y(0) + 2 * u * t * y(1) + t * t * y(2);
                best = Math.min(best, segment(x, y, px, py, cx, cy, aspect));
                px = cx;
                py = cy;
            }
            return best;
        }
        if (n == 1) {
            return Math.hypot((x - x(0)) * aspect, y - y(0));
        }
        for (int i = 0; i + 1 < n; i++) {
            best = Math.min(best, segment(x, y, x(i), y(i), x(i + 1), y(i + 1), aspect));
        }
        return best;
    }

    private static double segment(double px, double py, double ax, double ay, double bx, double by, double aspect) {
        double dx = (bx - ax) * aspect;
        double dy = by - ay;
        double len2 = dx * dx + dy * dy;
        double qx = (px - ax) * aspect;
        double qy = py - ay;
        double t = len2 == 0 ? 0 : Math.max(0, Math.min(1, (qx * dx + qy * dy) / len2));
        return Math.hypot(qx - t * dx, qy - t * dy);
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof NTxInkStroke s && id.equals(s.id) && kind == s.kind && argb == s.argb
                && width == s.width && Arrays.equals(points, s.points);
    }

    @Override
    public int hashCode() {
        return id.hashCode() * 31 + Arrays.hashCode(points);
    }

    @Override
    public String toString() {
        return kind + "#" + id + Arrays.toString(points);
    }
}
