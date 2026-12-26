package net.thevpc.ntexup.extension.shapes2d.graph;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Automatic placement of graph vertices. Pure geometry: no rendering types, no randomness, no dependency on
 * hash ordering, so the same input always gives the same layout. Vertices are identified by their index in
 * declaration order and every tie is broken by that index.
 * <ul>
 *     <li>{@code hierarchical}: layered layout. Back edges found by a depth first search in declaration order
 *     are treated as reversed for placement, so cyclic graphs terminate.</li>
 *     <li>{@code orthogonal}: the same placement, with right-angled edge waypoints.</li>
 *     <li>{@code circular}: vertices on a circle in depth first order.</li>
 * </ul>
 * Coordinates are in an arbitrary unit; {@link Result#fit} scales them into a 0..100 box.
 */
public final class NTxGraphLayout {
    public enum Mode {
        HIERARCHICAL, ORTHOGONAL, CIRCULAR;

        public static Mode parse(String s) {
            if (s == null) {
                return HIERARCHICAL;
            }
            switch (s.trim().toLowerCase(Locale.ROOT)) {
                case "orthogonal":
                case "ortho":
                    return ORTHOGONAL;
                case "circular":
                case "cycle":
                case "circle":
                    return CIRCULAR;
                case "hierarchical":
                case "layered":
                case "":
                    return HIERARCHICAL;
                default:
                    return null;
            }
        }
    }

    public enum Direction {
        DOWN, UP, RIGHT, LEFT;

        public static Direction parse(String s) {
            if (s == null) {
                return DOWN;
            }
            switch (s.trim().toLowerCase(Locale.ROOT)) {
                case "up":
                case "top":
                    return UP;
                case "right":
                    return RIGHT;
                case "left":
                    return LEFT;
                case "down":
                case "bottom":
                case "":
                    return DOWN;
                default:
                    return null;
            }
        }
    }

    public static final class Result {
        /** Vertex centers, indexed like the input. */
        public final double[] x;
        public final double[] y;
        /** Per edge, intermediate waypoints (x0,y0,x1,y1,...) or empty. */
        public final double[][] waypoints;
        public double width;
        public double height;
        public final double nodeW;
        public final double nodeH;
        /** Factor applied by {@link #fit}; 1 before. */
        public double scale = 1;

        Result(int n, int m, double nodeW, double nodeH) {
            x = new double[n];
            y = new double[n];
            waypoints = new double[m][0];
            this.nodeW = nodeW;
            this.nodeH = nodeH;
        }

        /**
         * Scales positions and node size by one factor (never up) so the drawing fits in a
         * {@code box x box} square, and centres it there. Returns the factor.
         */
        public double fit(double box, double margin) {
            double avail = box - 2 * margin;
            double s = Math.min(1, Math.min(avail / Math.max(width, 1e-9), avail / Math.max(height, 1e-9)));
            double offX = margin + (avail - width * s) / 2;
            double offY = margin + (avail - height * s) / 2;
            for (int i = 0; i < x.length; i++) {
                x[i] = offX + x[i] * s;
                y[i] = offY + y[i] * s;
            }
            for (double[] w : waypoints) {
                for (int k = 0; k < w.length; k += 2) {
                    w[k] = offX + w[k] * s;
                    w[k + 1] = offY + w[k + 1] * s;
                }
            }
            width *= s;
            height *= s;
            scale = s;
            return s;
        }
    }

    private NTxGraphLayout() {
    }

    /**
     * @param n      vertex count
     * @param from   edge sources (vertex indexes)
     * @param to     edge targets (vertex indexes)
     * @param nodeW  node width, nodeH node height
     * @param gapX   free space between nodes of one layer, gapY between layers (before applying direction)
     */
    public static Result layout(int n, int[] from, int[] to, Mode mode, Direction dir,
                                double nodeW, double nodeH, double gapX, double gapY) {
        int m = from.length;
        // direction RIGHT/LEFT is DOWN/UP on swapped axes
        boolean horizontal = dir == Direction.RIGHT || dir == Direction.LEFT;
        double w = horizontal ? nodeH : nodeW;
        double h = horizontal ? nodeW : nodeH;
        double gx = horizontal ? gapY : gapX;
        double gy = horizontal ? gapX : gapY;
        Result r = new Result(n, m, nodeW, nodeH);
        if (n == 0) {
            return r;
        }
        if (mode == Mode.CIRCULAR) {
            circular(r, n, from, to, nodeW, nodeH, Math.max(gapX, gapY));
            return r;
        }
        List<List<Integer>> layers = layers(n, from, to);
        double maxCount = 0;
        for (List<Integer> l : layers) {
            maxCount = Math.max(maxCount, l.size());
        }
        double rowWidth = maxCount * w + (maxCount - 1) * gx;
        double[] px = new double[n];
        double[] py = new double[n];
        for (int li = 0; li < layers.size(); li++) {
            List<Integer> layer = layers.get(li);
            double lw = layer.size() * w + (layer.size() - 1) * gx;
            double start = (rowWidth - lw) / 2;
            for (int k = 0; k < layer.size(); k++) {
                int v = layer.get(k);
                px[v] = start + k * (w + gx) + w / 2;
                py[v] = li * (h + gy) + h / 2;
            }
        }
        double totalW = rowWidth;
        double totalH = layers.size() * h + (layers.size() - 1) * gy;
        // apply the direction
        for (int v = 0; v < n; v++) {
            double a = px[v];
            double b = py[v];
            switch (dir) {
                case DOWN:
                    r.x[v] = a;
                    r.y[v] = b;
                    break;
                case UP:
                    r.x[v] = a;
                    r.y[v] = totalH - b;
                    break;
                case RIGHT:
                    r.x[v] = b;
                    r.y[v] = a;
                    break;
                default:
                    r.x[v] = totalH - b;
                    r.y[v] = a;
                    break;
            }
        }
        r.width = horizontal ? totalH : totalW;
        r.height = horizontal ? totalW : totalH;
        if (mode == Mode.ORTHOGONAL) {
            for (int e = 0; e < m; e++) {
                r.waypoints[e] = elbow(r, from[e], to[e], horizontal);
            }
        }
        return r;
    }

    /** Elbow between two vertices: leave along the flow axis, turn halfway. */
    private static double[] elbow(Result r, int a, int b, boolean horizontal) {
        if (a == b) {
            return new double[0];
        }
        double ax = r.x[a], ay = r.y[a], bx = r.x[b], by = r.y[b];
        if (horizontal) {
            if (Math.abs(ay - by) < 1e-9) {
                return new double[0];
            }
            double mx = (ax + bx) / 2;
            return new double[]{mx, ay, mx, by};
        }
        if (Math.abs(ax - bx) < 1e-9) {
            return new double[0];
        }
        double my = (ay + by) / 2;
        return new double[]{ax, my, bx, my};
    }

    private static void circular(Result r, int n, int[] from, int[] to, double nodeW, double nodeH, double gap) {
        int[] order = dfsOrder(n, from, to);
        // radius large enough that neighbouring nodes on the circle do not touch
        double chord = Math.hypot(nodeW, nodeH) + gap;
        double radius = n == 1 ? 0 : Math.max(chord / (2 * Math.sin(Math.PI / n)), Math.max(nodeW, nodeH));
        double cx = radius + nodeW / 2;
        double cy = radius + nodeH / 2;
        for (int k = 0; k < n; k++) {
            double angle = -Math.PI / 2 + 2 * Math.PI * k / n;
            r.x[order[k]] = cx + radius * Math.cos(angle);
            r.y[order[k]] = cy + radius * Math.sin(angle);
        }
        r.width = 2 * radius + nodeW;
        r.height = 2 * radius + nodeH;
    }

    /** Vertices in depth first order from each unvisited vertex in declaration order, following edge order. */
    private static int[] dfsOrder(int n, int[] from, int[] to) {
        List<List<Integer>> out = adjacency(n, from, to, null);
        boolean[] seen = new boolean[n];
        int[] order = new int[n];
        int[] count = {0};
        for (int v = 0; v < n; v++) {
            if (!seen[v]) {
                dfs(v, out, seen, order, count);
            }
        }
        return order;
    }

    private static void dfs(int v, List<List<Integer>> out, boolean[] seen, int[] order, int[] count) {
        seen[v] = true;
        order[count[0]++] = v;
        for (int w : out.get(v)) {
            if (!seen[w]) {
                dfs(w, out, seen, order, count);
            }
        }
    }

    private static List<List<Integer>> adjacency(int n, int[] from, int[] to, boolean[] reversed) {
        List<List<Integer>> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(new ArrayList<>());
        }
        for (int e = 0; e < from.length; e++) {
            int a = from[e];
            int b = to[e];
            if (reversed != null && reversed[e]) {
                int t = a;
                a = b;
                b = t;
            }
            if (a != b) {
                out.get(a).add(b);
            }
        }
        return out;
    }

    /** Layered ordering: cycle removal, longest path layering, barycenter ordering. */
    private static List<List<Integer>> layers(int n, int[] from, int[] to) {
        int m = from.length;
        // 1. mark back edges with a DFS in declaration order
        boolean[] reversed = new boolean[m];
        int[] state = new int[n]; // 0 new, 1 on stack, 2 done
        for (int v = 0; v < n; v++) {
            if (state[v] == 0) {
                markBack(v, from, to, state, reversed);
            }
        }
        // 2. longest path layering over the acyclic edges
        List<List<Integer>> out = adjacency(n, from, to, reversed);
        int[] indeg = new int[n];
        for (List<Integer> l : out) {
            for (int w : l) {
                indeg[w]++;
            }
        }
        int[] layer = new int[n];
        int[] queue = new int[n];
        int head = 0, tail = 0;
        for (int v = 0; v < n; v++) {
            if (indeg[v] == 0) {
                queue[tail++] = v;
            }
        }
        while (head < tail) {
            int v = queue[head++];
            for (int w : out.get(v)) {
                layer[w] = Math.max(layer[w], layer[v] + 1);
                if (--indeg[w] == 0) {
                    queue[tail++] = w;
                }
            }
        }
        int maxLayer = 0;
        for (int v = 0; v < n; v++) {
            maxLayer = Math.max(maxLayer, layer[v]);
        }
        List<List<Integer>> layers = new ArrayList<>();
        for (int i = 0; i <= maxLayer; i++) {
            layers.add(new ArrayList<>());
        }
        for (int v = 0; v < n; v++) {
            layers.get(layer[v]).add(v);
        }
        // 3. barycenter sweeps, stable on declaration index
        List<List<Integer>> up = new ArrayList<>(); // predecessors
        for (int i = 0; i < n; i++) {
            up.add(new ArrayList<>());
        }
        for (int v = 0; v < n; v++) {
            for (int w : out.get(v)) {
                up.get(w).add(v);
            }
        }
        double[] pos = new double[n];
        for (List<Integer> l : layers) {
            for (int k = 0; k < l.size(); k++) {
                pos[l.get(k)] = k;
            }
        }
        for (int pass = 0; pass < 4; pass++) {
            for (int li = 1; li < layers.size(); li++) {
                reorder(layers.get(li), up, pos);
            }
            for (int li = layers.size() - 2; li >= 0; li--) {
                reorder(layers.get(li), out, pos);
            }
        }
        return layers;
    }

    private static void reorder(List<Integer> layer, List<List<Integer>> neighbours, double[] pos) {
        Integer[] arr = layer.toArray(new Integer[0]);
        double[] key = new double[pos.length];
        for (int v : arr) {
            List<Integer> nb = neighbours.get(v);
            if (nb.isEmpty()) {
                key[v] = pos[v];
            } else {
                double s = 0;
                for (int w : nb) {
                    s += pos[w];
                }
                key[v] = s / nb.size();
            }
        }
        Arrays.sort(arr, (a, b) -> {
            int c = Double.compare(key[a], key[b]);
            return c != 0 ? c : Integer.compare(a, b);
        });
        layer.clear();
        for (int k = 0; k < arr.length; k++) {
            layer.add(arr[k]);
            pos[arr[k]] = k;
        }
    }

    private static void markBack(int v, int[] from, int[] to, int[] state, boolean[] reversed) {
        state[v] = 1;
        for (int e = 0; e < from.length; e++) {
            if (from[e] != v || from[e] == to[e]) {
                continue;
            }
            int w = to[e];
            if (state[w] == 1) {
                reversed[e] = true;
            } else if (state[w] == 0) {
                markBack(w, from, to, state, reversed);
            }
        }
        state[v] = 2;
    }
}
