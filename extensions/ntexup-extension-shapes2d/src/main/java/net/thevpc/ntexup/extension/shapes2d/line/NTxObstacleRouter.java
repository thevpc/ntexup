package net.thevpc.ntexup.extension.shapes2d.line;

import net.thevpc.ntexup.api.document.elem2d.NTxPoint2D;

import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Shortest path between two points around rectangular obstacles, over the visibility graph of the obstacle
 * corners (each obstacle inflated by a clearance). Pure geometry and deterministic: ties go to the lower
 * vertex index, and vertices are created in obstacle order, then corner order.
 * A straight segment that touches no obstacle is returned unchanged.
 */
public final class NTxObstacleRouter {
    private static final double EPS = 1e-6;

    private NTxObstacleRouter() {
    }

    /**
     * @return the polyline from {@code a} to {@code b} (always at least those two points), or null when no
     * path exists (callers fall back to a straight line)
     */
    public static List<NTxPoint2D> route(NTxPoint2D a, NTxPoint2D b, List<Rectangle2D> obstacles, double clearance) {
        List<Rectangle2D> rects = new ArrayList<>();
        for (Rectangle2D o : obstacles) {
            Rectangle2D r = inflate(o, clearance);
            // an end that sits inside the inflated box (e.g. a neighbour closer than the clearance) uses the raw box
            if (r.contains(a.x, a.y) || r.contains(b.x, b.y)) {
                r = inflate(o, 0);
            }
            rects.add(r);
        }
        if (free(a.x, a.y, b.x, b.y, rects)) {
            return new ArrayList<>(List.of(a, b));
        }
        List<double[]> v = new ArrayList<>();
        v.add(new double[]{a.x, a.y});
        v.add(new double[]{b.x, b.y});
        for (int i = 0; i < rects.size(); i++) {
            Rectangle2D r = rects.get(i);
            double[][] corners = {{r.getMinX(), r.getMinY()}, {r.getMaxX(), r.getMinY()}, {r.getMaxX(), r.getMaxY()}, {r.getMinX(), r.getMaxY()}};
            for (double[] c : corners) {
                boolean inside = false;
                for (int j = 0; j < rects.size() && !inside; j++) {
                    inside = j != i && strictlyInside(rects.get(j), c[0], c[1]);
                }
                if (!inside) {
                    v.add(c);
                }
            }
        }
        int n = v.size();
        double[] dist = new double[n];
        int[] prev = new int[n];
        boolean[] done = new boolean[n];
        java.util.Arrays.fill(dist, Double.POSITIVE_INFINITY);
        java.util.Arrays.fill(prev, -1);
        dist[0] = 0;
        for (int step = 0; step < n; step++) {
            int u = -1;
            for (int i = 0; i < n; i++) {
                if (!done[i] && dist[i] < Double.POSITIVE_INFINITY && (u < 0 || dist[i] < dist[u] - 1e-12)) {
                    u = i;
                }
            }
            if (u < 0 || u == 1) {
                break;
            }
            done[u] = true;
            for (int w = 0; w < n; w++) {
                if (done[w]) {
                    continue;
                }
                double[] p = v.get(u);
                double[] q = v.get(w);
                if (!free(p[0], p[1], q[0], q[1], rects)) {
                    continue;
                }
                double d = dist[u] + Math.hypot(p[0] - q[0], p[1] - q[1]);
                if (d < dist[w] - 1e-12) {
                    dist[w] = d;
                    prev[w] = u;
                }
            }
        }
        if (prev[1] < 0) {
            return null;
        }
        List<NTxPoint2D> path = new ArrayList<>();
        for (int at = 1; at >= 0; at = prev[at]) {
            path.add(new NTxPoint2D(v.get(at)[0], v.get(at)[1]));
            if (at == 0) {
                break;
            }
        }
        Collections.reverse(path);
        return simplify(path);
    }

    private static Rectangle2D inflate(Rectangle2D r, double c) {
        return new Rectangle2D.Double(r.getX() - c, r.getY() - c, r.getWidth() + 2 * c, r.getHeight() + 2 * c);
    }

    private static boolean strictlyInside(Rectangle2D r, double x, double y) {
        return x > r.getMinX() + EPS && x < r.getMaxX() - EPS && y > r.getMinY() + EPS && y < r.getMaxY() - EPS;
    }

    /** A segment is free when it does not enter the interior of any rectangle (grazing the border is allowed). */
    private static boolean free(double x1, double y1, double x2, double y2, List<Rectangle2D> rects) {
        for (Rectangle2D r : rects) {
            Rectangle2D inner = new Rectangle2D.Double(r.getX() + EPS, r.getY() + EPS,
                    Math.max(0, r.getWidth() - 2 * EPS), Math.max(0, r.getHeight() - 2 * EPS));
            if (inner.getWidth() > 0 && inner.getHeight() > 0 && inner.intersectsLine(new Line2D.Double(x1, y1, x2, y2))) {
                return false;
            }
        }
        return true;
    }

    private static List<NTxPoint2D> simplify(List<NTxPoint2D> p) {
        List<NTxPoint2D> out = new ArrayList<>();
        for (NTxPoint2D q : p) {
            while (out.size() >= 2) {
                NTxPoint2D a = out.get(out.size() - 2);
                NTxPoint2D b = out.get(out.size() - 1);
                double cross = (b.x - a.x) * (q.y - a.y) - (b.y - a.y) * (q.x - a.x);
                if (Math.abs(cross) < 1e-9) {
                    out.remove(out.size() - 1);
                } else {
                    break;
                }
            }
            out.add(q);
        }
        return out;
    }
}
