package net.thevpc.ntexup.engine.renderer.elem2d.strokes;

import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.util.NTxUtils;
import net.thevpc.nuts.elem.NElement;

import java.awt.*;
import java.awt.geom.FlatteningPathIterator;
import java.awt.geom.GeneralPath;
import java.awt.geom.PathIterator;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;

/**
 * A pen-drawn line: every outline is traced twice with a slow, smooth drift, the way a marker doubles back over a
 * shape, and the ends overshoot slightly. The drift is a function of the geometry, so the same shape is drawn the
 * same way on every render, in every export, and a different shape gets a different hand.
 * <p>
 * {@code stroke: hand}, {@code stroke: hand(width: 2.5, roughness: 1.2)}; {@code roughness} scales the drift
 * (1 = a calm hand, 3 = a shaky one), {@code passes} is the number of tracings (default 2).
 */
public class HandStroke implements Stroke {
    private final float width;
    private final float roughness;
    private final int passes;

    public static Stroke of(NElement e) {
        NTxValue o = NTxValue.of(e);
        double width = 2;
        double roughness = 1;
        int passes = 2;
        for (Map.Entry<String, NTxValue> ke : o.argsOrBodyMap().entrySet()) {
            switch (NTxUtils.uid(ke.getKey())) {
                case "width":
                case "w":
                    width = ke.getValue().asDouble().orElse(width);
                    break;
                case "roughness":
                case "r":
                    roughness = ke.getValue().asDouble().orElse(roughness);
                    break;
                case "passes":
                    passes = ke.getValue().asInt().orElse(passes);
                    break;
            }
        }
        return new HandStroke((float) width, (float) roughness, Math.max(1, Math.min(4, passes)));
    }

    public HandStroke(float width, float roughness, int passes) {
        this.width = width;
        this.roughness = roughness;
        this.passes = passes;
    }

    @Override
    public Shape createStrokedShape(Shape shape) {
        List<List<float[]>> subpaths = flatten(shape);
        Random rnd = new Random(seedOf(subpaths));
        GeneralPath traced = new GeneralPath();
        for (List<float[]> pts : subpaths) {
            if (pts.size() < 2) {
                continue;
            }
            for (int pass = 0; pass < passes; pass++) {
                trace(traced, pts, rnd, pass);
            }
        }
        return new BasicStroke(width, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND).createStrokedShape(traced);
    }

    /** Draws one pass over the polyline as a smooth curve displaced along the normal. */
    private void trace(GeneralPath out, List<float[]> pts, Random rnd, int pass) {
        double length = 0;
        for (int i = 1; i < pts.size(); i++) {
            length += Math.hypot(pts.get(i)[0] - pts.get(i - 1)[0], pts.get(i)[1] - pts.get(i - 1)[1]);
        }
        if (length < 0.5) {
            return;
        }
        // the drift stays small against the line width and the line length, so short strokes stay tidy
        double amp = Math.min(roughness * (0.35 + width * 0.2), Math.max(0.3, length * 0.012)) * (pass == 0 ? 1 : 0.9);
        double l1 = 110 + rnd.nextDouble() * 70;
        double l2 = 42 + rnd.nextDouble() * 24;
        double p1 = rnd.nextDouble() * Math.PI * 2;
        double p2 = rnd.nextDouble() * Math.PI * 2;
        double a2 = 0.3;
        // a small overshoot at both ends, different on each pass
        double startBack = (rnd.nextDouble() * 0.9 + 0.1) * Math.min(width * 1.4 * roughness, length * 0.04);
        double endOver = (rnd.nextDouble() * 0.9 + 0.1) * Math.min(width * 1.4 * roughness, length * 0.04);
        double step = Math.max(2.5, width);
        int n = Math.max(2, (int) Math.ceil(length / step));
        double[] seg = cumulative(pts);
        boolean first = true;
        for (int i = 0; i <= n; i++) {
            double s = length * i / n;
            double[] pn = pointAt(pts, seg, s);
            double d = amp * (Math.sin(s / l1 * Math.PI * 2 + p1) + a2 * Math.sin(s / l2 * Math.PI * 2 + p2));
            // fade the drift in and out so the line still starts and ends at its anchors
            double edge = Math.min(1, Math.min(s, length - s) / Math.max(6, length * 0.05));
            d *= edge;
            double x = pn[0] + pn[2] * d;
            double y = pn[1] + pn[3] * d;
            if (i == 0) {
                x -= pn[4] * startBack;
                y -= pn[5] * startBack;
            } else if (i == n) {
                x += pn[4] * endOver;
                y += pn[5] * endOver;
            }
            if (first) {
                out.moveTo(x, y);
                first = false;
            } else {
                out.lineTo(x, y);
            }
        }
    }

    private static double[] cumulative(List<float[]> pts) {
        double[] c = new double[pts.size()];
        for (int i = 1; i < pts.size(); i++) {
            c[i] = c[i - 1] + Math.hypot(pts.get(i)[0] - pts.get(i - 1)[0], pts.get(i)[1] - pts.get(i - 1)[1]);
        }
        return c;
    }

    /** {x, y, normalX, normalY, tangentX, tangentY} at distance s along the polyline. */
    private static double[] pointAt(List<float[]> pts, double[] cum, double s) {
        int i = 1;
        while (i < pts.size() - 1 && cum[i] < s) {
            i++;
        }
        float[] a = pts.get(i - 1);
        float[] b = pts.get(i);
        double len = cum[i] - cum[i - 1];
        double t = len <= 1e-9 ? 0 : (s - cum[i - 1]) / len;
        double dx = len <= 1e-9 ? 1 : (b[0] - a[0]) / len;
        double dy = len <= 1e-9 ? 0 : (b[1] - a[1]) / len;
        return new double[]{a[0] + (b[0] - a[0]) * t, a[1] + (b[1] - a[1]) * t, -dy, dx, dx, dy};
    }

    private static List<List<float[]>> flatten(Shape shape) {
        List<List<float[]>> all = new ArrayList<>();
        List<float[]> cur = null;
        float[] c = new float[6];
        float mx = 0, my = 0;
        for (PathIterator it = new FlatteningPathIterator(shape.getPathIterator(null), 0.25); !it.isDone(); it.next()) {
            switch (it.currentSegment(c)) {
                case PathIterator.SEG_MOVETO:
                    cur = new ArrayList<>();
                    all.add(cur);
                    mx = c[0];
                    my = c[1];
                    cur.add(new float[]{c[0], c[1]});
                    break;
                case PathIterator.SEG_LINETO:
                    if (cur != null) {
                        cur.add(new float[]{c[0], c[1]});
                    }
                    break;
                case PathIterator.SEG_CLOSE:
                    if (cur != null) {
                        cur.add(new float[]{mx, my});
                    }
                    break;
            }
        }
        return all;
    }

    /** A seed that depends only on where the shape is and how long it is, to the nearest pixel. */
    static long seedOf(List<List<float[]>> subpaths) {
        long h = 1125899906842597L;
        for (List<float[]> pts : subpaths) {
            if (pts.isEmpty()) {
                continue;
            }
            float[] f = pts.get(0);
            float[] l = pts.get(pts.size() - 1);
            h = 31 * h + Math.round(f[0]);
            h = 31 * h + Math.round(f[1]);
            h = 31 * h + Math.round(l[0]);
            h = 31 * h + Math.round(l[1]);
            h = 31 * h + pts.size();
        }
        return h;
    }

    static long seedOf(Shape shape) {
        return seedOf(flatten(shape));
    }
}
