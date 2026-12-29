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
        HIERARCHICAL, ORTHOGONAL, CIRCULAR, STAR;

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
                case "star":
                case "hub":
                case "hub-and-spoke":
                    return STAR;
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
        return layout(n, from, to, mode, dir, nodeW, nodeH, gapX, gapY, null);
    }

    /**
     * @param group per vertex a group id (members of a group end up side by side in their layer) or -1; may be null
     */
    public static Result layout(int n, int[] from, int[] to, Mode mode, Direction dir,
                                double nodeW, double nodeH, double gapX, double gapY, int[] group) {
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
        if (mode == Mode.STAR) {
            star(r, n, from, to, nodeW, nodeH, Math.max(gapX, gapY));
            return r;
        }
        List<List<Integer>> layers = layers(n, from, to);
        if (group != null) {
            for (List<Integer> layer : layers) {
                clusterByGroup(layer, group);
            }
        }
        double maxCount = 0;
        for (List<Integer> l : layers) {
            maxCount = Math.max(maxCount, l.size());
        }
        double rowWidth = maxCount * w + (maxCount - 1) * gx;
        double[] px = new double[n];
        double[] py = new double[n];
        boolean banded = false;
        if (group != null) {
            for (int gv : group) {
                banded |= gv >= 0;
            }
        }
        double zonedHeight = -1;
        if (banded) {
            double[] tot = placeZoned(n, from, to, group, w, h, gx, gy, px, py);
            rowWidth = tot[0];
            zonedHeight = tot[1];
        } else {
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
        }
        double totalW = rowWidth;
        double totalH = zonedHeight >= 0 ? zonedHeight : layers.size() * h + (layers.size() - 1) * gy;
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

    /**
     * Zone-major placement. Each zone is a block; zones are ranked along the flow axis by the longest path in the
     * graph of zones, and the vertices inside a zone are ranked the same way by their own edges, so a chain that
     * crosses zones reads as one straight sequence. Zones of the same rank are stacked across the flow, and every
     * rank is centred. Cycles between zones are cut by capping the rank. Returns {width, height}; px is the position
     * across the flow, py along it.
     */
    private static double[] placeZoned(int n, int[] from, int[] to, int[] group, double w, double h, double gx, double gy,
                                       double[] px, double[] py) {
        int[] zoneOf = new int[n];
        java.util.Map<Integer, Integer> ids = new java.util.LinkedHashMap<>();
        for (int v = 0; v < n; v++) {
            int key = group[v] >= 0 ? group[v] : 1_000_000 + v; // a vertex without zone is a zone of its own
            zoneOf[v] = ids.computeIfAbsent(key, k -> ids.size());
        }
        int z = ids.size();
        int[] zr = new int[z];
        for (int pass = 0; pass < z; pass++) {
            boolean changed = false;
            for (int e = 0; e < from.length; e++) {
                int a = zoneOf[from[e]], b = zoneOf[to[e]];
                if (a != b && zr[b] < zr[a] + 1 && zr[a] + 1 < z) {
                    zr[b] = zr[a] + 1;
                    changed = true;
                }
            }
            if (!changed) {
                break;
            }
        }
        int[] sub = new int[n];
        for (int pass = 0; pass < n; pass++) {
            boolean changed = false;
            for (int e = 0; e < from.length; e++) {
                int a = from[e], b = to[e];
                if (a != b && zoneOf[a] == zoneOf[b] && sub[b] < sub[a] + 1 && sub[a] + 1 < n) {
                    sub[b] = sub[a] + 1;
                    changed = true;
                }
            }
            if (!changed) {
                break;
            }
        }
        int maxRank = 0;
        for (int r : zr) {
            maxRank = Math.max(maxRank, r);
        }
        int[] span = new int[maxRank + 1];
        for (int v = 0; v < n; v++) {
            span[zr[zoneOf[v]]] = Math.max(span[zr[zoneOf[v]]], sub[v] + 1);
        }
        int[] offset = new int[maxRank + 2];
        for (int r = 0; r <= maxRank; r++) {
            offset[r + 1] = offset[r] + Math.max(1, span[r]);
        }
        int flowCount = offset[maxRank + 1];
        // rows per zone and subrank
        int[] rows = new int[z];
        int[][] cnt = new int[z][];
        for (int zi = 0; zi < z; zi++) {
            cnt[zi] = new int[n + 1];
        }
        for (int v = 0; v < n; v++) {
            cnt[zoneOf[v]][sub[v]]++;
        }
        for (int zi = 0; zi < z; zi++) {
            for (int c : cnt[zi]) {
                rows[zi] = Math.max(rows[zi], c);
            }
        }
        final double zoneGap = 0.45;
        double[] cross = new double[n];
        double[] rankSize = new double[maxRank + 1];
        double[][] zoneStart = new double[maxRank + 1][];
        java.util.List<java.util.List<Integer>> zonesOfRank = new java.util.ArrayList<>();
        for (int r = 0; r <= maxRank; r++) {
            zonesOfRank.add(new java.util.ArrayList<>());
        }
        for (int zi = 0; zi < z; zi++) {
            zonesOfRank.get(zr[zi]).add(zi);
        }
        double[] zStart = new double[z];
        for (int r = 0; r <= maxRank; r++) {
            double x = 0;
            for (int zi : zonesOfRank.get(r)) {
                zStart[zi] = x;
                x += Math.max(1, rows[zi]) + zoneGap;
            }
            rankSize[r] = Math.max(1, x - zoneGap);
        }
        double maxCross = 1;
        for (double rs : rankSize) {
            maxCross = Math.max(maxCross, rs);
        }
        // place vertices rank by rank so that predecessors are known: order by the mean cross position of the
        // predecessors already placed, ties by declaration order
        double[] pos = new double[n];
        boolean[] placed = new boolean[n];
        for (int fi = 0; fi < flowCount; fi++) {
            int rankHere = 0;
            while (rankHere < maxRank && offset[rankHere + 1] <= fi) {
                rankHere++;
            }
            for (int zi : zonesOfRank.get(rankHere)) {
                java.util.List<Integer> members = new java.util.ArrayList<>();
                for (int v = 0; v < n; v++) {
                    if (zoneOf[v] == zi && offset[rankHere] + sub[v] == fi) {
                        members.add(v);
                    }
                }
                final double[] bary = new double[n];
                for (int v : members) {
                    double sum = 0;
                    int c = 0;
                    for (int e = 0; e < from.length; e++) {
                        if (to[e] == v && placed[from[e]] && from[e] != v) {
                            sum += pos[from[e]];
                            c++;
                        }
                    }
                    bary[v] = c == 0 ? 1e9 : sum / c;
                }
                members.sort((a, b) -> bary[a] != bary[b] ? Double.compare(bary[a], bary[b]) : Integer.compare(a, b));
                double shift = (rankSize[rankHere] < maxCross ? (maxCross - rankSize[rankHere]) / 2 : 0);
                double block = Math.max(1, rows[zi]);
                double inner = (block - members.size()) / 2;
                for (int k = 0; k < members.size(); k++) {
                    int v = members.get(k);
                    pos[v] = shift + zStart[zi] + inner + k + 0.5;
                    placed[v] = true;
                }
            }
        }
        for (int v = 0; v < n; v++) {
            px[v] = pos[v] * (w + gx) - gx / 2 - (w + gx) / 2 + w / 2 + (w + gx) / 2 - w / 2;
            py[v] = (offset[zr[zoneOf[v]]] + sub[v]) * (h + gy) + h / 2;
        }
        return new double[]{Math.max(w, maxCross * (w + gx) - gx), flowCount * h + (flowCount - 1) * gy};
    }

    /**
     * Gives every zone its own band across the layers, so a zone box never covers a vertex of another zone. Bands are
     * ordered by the average position of their members; the vertices without a zone share one band. Returns the width.
     */
    private static double placeInBands(List<List<Integer>> layers, int[] group, double w, double gx, double[] px) {
        int bandCount = 0;
        for (int gv : group) {
            bandCount = Math.max(bandCount, gv + 1);
        }
        int none = bandCount;
        bandCount++;
        double[] sum = new double[bandCount];
        int[] cnt = new int[bandCount];
        int[] width = new int[bandCount];
        for (List<Integer> layer : layers) {
            int[] inLayer = new int[bandCount];
            for (int k = 0; k < layer.size(); k++) {
                int v = layer.get(k);
                int b = group[v] >= 0 ? group[v] : none;
                sum[b] += (double) k / Math.max(1, layer.size() - 1);
                cnt[b]++;
                inLayer[b]++;
            }
            for (int b = 0; b < bandCount; b++) {
                width[b] = Math.max(width[b], inLayer[b]);
            }
        }
        Integer[] order = new Integer[bandCount];
        for (int b = 0; b < bandCount; b++) {
            order[b] = b;
        }
        java.util.Arrays.sort(order, (a, b) -> Double.compare(cnt[a] == 0 ? 1e9 : sum[a] / cnt[a], cnt[b] == 0 ? 1e9 : sum[b] / cnt[b]));
        double[] start = new double[bandCount];
        double x = 0;
        for (int b : order) {
            if (width[b] == 0) {
                continue;
            }
            start[b] = x;
            x += width[b] * (w + gx);
        }
        for (List<Integer> layer : layers) {
            int[] used = new int[bandCount];
            for (int v : layer) {
                int b = group[v] >= 0 ? group[v] : none;
                px[v] = start[b] + used[b] * (w + gx) + w / 2;
                used[b]++;
            }
        }
        return Math.max(w, x - gx);
    }

    /** Hub (the vertex with most edges, first on ties) in the middle, the others on a circle in declaration order. */
    private static void star(Result r, int n, int[] from, int[] to, double nodeW, double nodeH, double gap) {
        int[] degree = new int[n];
        for (int e = 0; e < from.length; e++) {
            degree[from[e]]++;
            degree[to[e]]++;
        }
        int hub = 0;
        for (int v = 1; v < n; v++) {
            if (degree[v] > degree[hub]) {
                hub = v;
            }
        }
        int others = n - 1;
        double chord = Math.hypot(nodeW, nodeH) + gap;
        double radius = others == 0 ? 0 : Math.max(chord / (2 * Math.sin(Math.PI / Math.max(3, others))), Math.max(nodeW, nodeH) * 1.4);
        double cx = radius + nodeW / 2;
        double cy = radius + nodeH / 2;
        r.x[hub] = cx;
        r.y[hub] = cy;
        int k = 0;
        for (int v = 0; v < n; v++) {
            if (v == hub) {
                continue;
            }
            double angle = -Math.PI / 2 + 2 * Math.PI * k / Math.max(1, others);
            r.x[v] = cx + radius * Math.cos(angle);
            r.y[v] = cy + radius * Math.sin(angle);
            k++;
        }
        r.width = 2 * radius + nodeW;
        r.height = 2 * radius + nodeH;
    }

    /** Makes the members of each group contiguous in the layer, keeping the order of first appearance. */
    private static void clusterByGroup(List<Integer> layer, int[] group) {
        List<Integer> out = new ArrayList<>();
        boolean[] taken = new boolean[layer.size()];
        for (int i = 0; i < layer.size(); i++) {
            if (taken[i]) {
                continue;
            }
            int g = group[layer.get(i)];
            out.add(layer.get(i));
            taken[i] = true;
            if (g < 0) {
                continue;
            }
            for (int j = i + 1; j < layer.size(); j++) {
                if (!taken[j] && group[layer.get(j)] == g) {
                    out.add(layer.get(j));
                    taken[j] = true;
                }
            }
        }
        layer.clear();
        layer.addAll(out);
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
