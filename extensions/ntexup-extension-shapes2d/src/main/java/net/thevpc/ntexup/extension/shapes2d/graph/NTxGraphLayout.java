package net.thevpc.ntexup.extension.shapes2d.graph;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.PriorityQueue;
import java.util.TreeSet;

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
        /** Per zone, {x, y, width, height} in the same coordinate space as x/y, or null when not computed. */
        public double[][] zoneRects;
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
            if (zoneRects != null) {
                for (double[] zr : zoneRects) {
                    if (zr != null) {
                        zr[0] = offX + zr[0] * s;
                        zr[1] = offY + zr[1] * s;
                        zr[2] *= s;
                        zr[3] *= s;
                    }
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

    private static final class ZBlock {
        final double w, h;
        final int[] verts;
        final double[] xs, ys;
        final int[] zoneIds;
        final double[][] zoneRects;

        ZBlock(double w, double h, int[] verts, double[] xs, double[] ys) {
            this(w, h, verts, xs, ys, new int[0], new double[0][]);
        }

        ZBlock(double w, double h, int[] verts, double[] xs, double[] ys, int[] zoneIds, double[][] zoneRects) {
            this.w = w;
            this.h = h;
            this.verts = verts;
            this.xs = xs;
            this.ys = ys;
            this.zoneIds = zoneIds;
            this.zoneRects = zoneRects;
        }
    }

    /**
     * Nested zones layout. Top-level zones are compound blocks ranked along the flow axis by edges between their
     * descendants, with zones of the same rank stacked across the flow. Inside a zone, child zones are stacked
     * vertically and the direct vertices (or leaf zone members) are laid out in a horizontal chain/columns by
     * their internal edges. The result uses the same coordinate space as {@link #layout}.
     */
    public static Result layoutNested(int n, int[] from, int[] to, Mode mode, Direction dir,
                                      double nodeW, double nodeH, double gapX, double gapY,
                                      int[] vertexZone, int zoneCount, int[] zoneParent,
                                      boolean[] zoneRow, boolean[] zoneMachine, int[] zoneWrap) {
        Result r = new Result(n, from.length, nodeW, nodeH);
        if (n == 0) {
            return r;
        }
        @SuppressWarnings("unchecked")
        List<Integer>[] direct = new List[zoneCount];
        @SuppressWarnings("unchecked")
        List<Integer>[] children = new List[zoneCount];
        for (int z = 0; z < zoneCount; z++) {
            direct[z] = new ArrayList<>();
            children[z] = new ArrayList<>();
        }
        for (int v = 0; v < n; v++) {
            int z = vertexZone[v];
            if (z >= 0 && z < zoneCount) {
                direct[z].add(v);
            }
        }
        for (int z = 0; z < zoneCount; z++) {
            int p = zoneParent[z];
            if (p >= 0 && p < zoneCount && p != z) {
                children[p].add(z);
            }
        }
        List<Integer> roots = new ArrayList<>();
        for (int z = 0; z < zoneCount; z++) {
            int p = zoneParent[z];
            if (p < 0 || p >= zoneCount || p == z) {
                roots.add(z);
            }
        }
        // root zone containing each vertex
        int[] rootOf = new int[n];
        for (int v = 0; v < n; v++) {
            int z = vertexZone[v];
            int guard = 0;
            while (z >= 0 && z < zoneCount && zoneParent[z] >= 0 && zoneParent[z] < zoneCount && zoneParent[z] != z && guard++ < 64) {
                z = zoneParent[z];
            }
            rootOf[v] = z;
        }
        ZBlock[] blocks = new ZBlock[zoneCount];
        for (int z : roots) {
            blocks[z] = layoutZoneBlock(z, direct, children, from, to, nodeW, nodeH, gapX, gapY, zoneRow, zoneMachine, zoneWrap);
        }
        int rootCount = roots.size();
        int[] rank = new int[zoneCount];
        for (int pass = 0; pass < rootCount; pass++) {
            boolean changed = false;
            for (int e = 0; e < from.length; e++) {
                int a = rootOf[from[e]], b = rootOf[to[e]];
                if (a != b && a >= 0 && b >= 0 && rank[b] < rank[a] + 1 && rank[a] + 1 < rootCount) {
                    rank[b] = rank[a] + 1;
                    changed = true;
                }
            }
            if (!changed) {
                break;
            }
        }
        int maxRank = 0;
        for (int z : roots) {
            maxRank = Math.max(maxRank, rank[z]);
        }
        List<List<Integer>> rankZones = new ArrayList<>();
        for (int i = 0; i <= maxRank; i++) {
            rankZones.add(new ArrayList<>());
        }
        for (int z : roots) {
            rankZones.get(rank[z]).add(z);
        }
        double stackGap = nodeH * 0.20;
        double rankGap = nodeW * 0.24;
        double[] rankW = new double[maxRank + 1];
        double[] rankH = new double[maxRank + 1];
        int nonEmptyRanks = 0;
        for (int i = 0; i <= maxRank; i++) {
            List<Integer> rz = rankZones.get(i);
            if (rz.isEmpty()) {
                continue;
            }
            nonEmptyRanks++;
            double sumH = 0;
            for (int z : rz) {
                ZBlock b = blocks[z];
                rankW[i] = Math.max(rankW[i], b.w);
                sumH += b.h;
            }
            rankH[i] = sumH + stackGap * (rz.size() - 1);
        }
        double totalW = 0;
        double totalH = 0;
        for (int i = 0; i <= maxRank; i++) {
            if (!rankZones.get(i).isEmpty()) {
                totalW += rankW[i];
                totalH = Math.max(totalH, rankH[i]);
            }
        }
        if (nonEmptyRanks > 1) {
            totalW += rankGap * (nonEmptyRanks - 1);
        }
        double[] gx = new double[n];
        double[] gy = new double[n];
        double[][] zoneRects = new double[zoneCount][];
        double xCursor = 0;
        for (int i = 0; i <= maxRank; i++) {
            List<Integer> rz = rankZones.get(i);
            if (rz.isEmpty()) {
                continue;
            }
            double yCursor = (totalH - rankH[i]) / 2;
            for (int z : rz) {
                ZBlock b = blocks[z];
                double ox = xCursor + (rankW[i] - b.w) / 2;
                double oy = yCursor;
                for (int k = 0; k < b.verts.length; k++) {
                    int v = b.verts[k];
                    gx[v] = ox + b.xs[k];
                    gy[v] = oy + b.ys[k];
                }
                for (int k = 0; k < b.zoneIds.length; k++) {
                    double[] zr = b.zoneRects[k];
                    zoneRects[b.zoneIds[k]] = new double[]{ox + zr[0], oy + zr[1], zr[2], zr[3]};
                }
                yCursor += b.h + stackGap;
            }
            xCursor += rankW[i] + rankGap;
        }
        boolean horizontal = dir == Direction.RIGHT || dir == Direction.LEFT;
        if (horizontal) {
            boolean left = dir == Direction.LEFT;
            for (int v = 0; v < n; v++) {
                r.x[v] = left ? totalW - gx[v] : gx[v];
                r.y[v] = gy[v];
            }
            r.width = totalW;
            r.height = totalH;
            for (int z = 0; z < zoneCount; z++) {
                double[] zr = zoneRects[z];
                if (zr != null && left) {
                    zr[0] = totalW - (zr[0] + zr[2]);
                }
            }
            r.zoneRects = zoneRects;
        } else {
            for (int v = 0; v < n; v++) {
                r.x[v] = gy[v];
                r.y[v] = dir == Direction.UP ? totalH - gx[v] : gx[v];
            }
            r.width = totalH;
            r.height = totalW;
        }
        if (mode == Mode.ORTHOGONAL) {
            for (int e = 0; e < from.length; e++) {
                r.waypoints[e] = routeOrthogonal(r, from[e], to[e], nodeW, nodeH, gapX, gapY);
            }
        }
        return r;
    }

    private static final class RouteNode implements Comparable<RouteNode> {
        final int state;
        final double cost;

        RouteNode(int state, double cost) {
            this.state = state;
            this.cost = cost;
        }

        @Override
        public int compareTo(RouteNode o) {
            int c = Double.compare(cost, o.cost);
            return c != 0 ? c : Integer.compare(state, o.state);
        }
    }

    private static boolean inside(double x, double y, double[] rects) {
        for (int i = 0; i < rects.length; i += 4) {
            if (x > rects[i] + 1e-6 && x < rects[i + 2] - 1e-6
                    && y > rects[i + 1] + 1e-6 && y < rects[i + 3] - 1e-6) {
                return true;
            }
        }
        return false;
    }

    private static boolean hBlocked(double x1, double x2, double y, double[] rects) {
        double lo = Math.min(x1, x2), hi = Math.max(x1, x2);
        for (int i = 0; i < rects.length; i += 4) {
            if (y > rects[i + 1] + 1e-6 && y < rects[i + 3] - 1e-6
                    && hi > rects[i] + 1e-6 && lo < rects[i + 2] - 1e-6) {
                return true;
            }
        }
        return false;
    }

    private static boolean vBlocked(double x, double y1, double y2, double[] rects) {
        double lo = Math.min(y1, y2), hi = Math.max(y1, y2);
        for (int i = 0; i < rects.length; i += 4) {
            if (x > rects[i] + 1e-6 && x < rects[i + 2] - 1e-6
                    && hi > rects[i + 1] + 1e-6 && lo < rects[i + 3] - 1e-6) {
                return true;
            }
        }
        return false;
    }

    private static double[] routeOrthogonal(Result r, int a, int b, double nodeW, double nodeH, double gapX, double gapY) {
        if (a == b || a < 0 || b < 0) {
            return new double[0];
        }
        double ax = r.x[a], ay = r.y[a], bx = r.x[b], by = r.y[b];
        double clear = Math.max(0.8, Math.min(gapX, gapY) * 0.30);
        List<double[]> obstaclesList = new ArrayList<>();
        for (int v = 0; v < r.x.length; v++) {
            if (v == a || v == b) {
                continue;
            }
            obstaclesList.add(new double[]{
                    r.x[v] - nodeW / 2 - clear, r.y[v] - nodeH / 2 - clear,
                    r.x[v] + nodeW / 2 + clear, r.y[v] + nodeH / 2 + clear
            });
        }
        double[] rects = new double[obstaclesList.size() * 4];
        for (int i = 0; i < obstaclesList.size(); i++) {
            System.arraycopy(obstaclesList.get(i), 0, rects, i * 4, 4);
        }
        if (Math.abs(ay - by) < 1e-6 && !hBlocked(ax, bx, ay, rects)) {
            return new double[0];
        }
        if (Math.abs(ax - bx) < 1e-6 && !vBlocked(ax, ay, by, rects)) {
            return new double[0];
        }
        TreeSet<Double> xs = new TreeSet<>();
        TreeSet<Double> ys = new TreeSet<>();
        xs.add(ax);
        xs.add(bx);
        ys.add(ay);
        ys.add(by);
        for (int i = 0; i < rects.length; i += 4) {
            xs.add(rects[i]);
            xs.add(rects[i + 2]);
            ys.add(rects[i + 1]);
            ys.add(rects[i + 3]);
        }
        double[] xa = new double[xs.size()];
        double[] ya = new double[ys.size()];
        int xi = 0;
        for (double d : xs) {
            xa[xi++] = d;
        }
        xi = 0;
        for (double d : ys) {
            ya[xi++] = d;
        }
        int nx = xa.length;
        int ny = ya.length;
        int sxi = 0, syi = 0, txi = 0, tyi = 0;
        for (int i = 0; i < nx; i++) {
            if (Math.abs(xa[i] - ax) < 1e-9) sxi = i;
            if (Math.abs(xa[i] - bx) < 1e-9) txi = i;
        }
        for (int i = 0; i < ny; i++) {
            if (Math.abs(ya[i] - ay) < 1e-9) syi = i;
            if (Math.abs(ya[i] - by) < 1e-9) tyi = i;
        }
        int grid = nx * ny;
        int states = grid * 3;
        double[] dist = new double[states];
        int[] prev = new int[states];
        Arrays.fill(dist, Double.POSITIVE_INFINITY);
        Arrays.fill(prev, -1);
        int startState = (syi * nx + sxi) * 3;
        int targetCell = tyi * nx + txi;
        PriorityQueue<RouteNode> pq = new PriorityQueue<>();
        dist[startState] = 0;
        pq.add(new RouteNode(startState, 0));
        int endState = -1;
        boolean[] done = new boolean[states];
        while (!pq.isEmpty()) {
            RouteNode cur = pq.poll();
            int st = cur.state;
            if (done[st] || cur.cost > dist[st] + 1e-9) {
                continue;
            }
            done[st] = true;
            int cell = st / 3;
            int dir = st % 3;
            if (cell == targetCell) {
                endState = st;
                break;
            }
            int cy = cell / nx;
            int cx = cell % nx;
            for (int k = 0; k < 4; k++) {
                int jx = cx + (k == 0 ? -1 : k == 1 ? 1 : 0);
                int jy = cy + (k == 2 ? -1 : k == 3 ? 1 : 0);
                if (jx < 0 || jx >= nx || jy < 0 || jy >= ny) {
                    continue;
                }
                double x1 = xa[cx], y1 = ya[cy], x2 = xa[jx], y2 = ya[jy];
                if (inside(x2, y2, rects)) {
                    continue;
                }
                int ndir = k < 2 ? 1 : 2;
                if (ndir == 1 && hBlocked(x1, x2, y1, rects)) {
                    continue;
                }
                if (ndir == 2 && vBlocked(x1, y1, y2, rects)) {
                    continue;
                }
                double step = Math.abs(x2 - x1) + Math.abs(y2 - y1);
                double cost = cur.cost + step + (dir != 0 && dir != ndir ? Math.max(nodeW, nodeH) * 0.35 : 0);
                int nstate = (jy * nx + jx) * 3 + ndir;
                if (cost < dist[nstate] - 1e-9) {
                    dist[nstate] = cost;
                    prev[nstate] = st;
                    pq.add(new RouteNode(nstate, cost));
                }
            }
        }
        if (endState < 0) {
            return new double[0];
        }
        List<double[]> path = new ArrayList<>();
        for (int st = endState; st >= 0; st = prev[st]) {
            int cell = st / 3;
            path.add(new double[]{xa[cell % nx], ya[cell / nx]});
            if (st == startState) {
                break;
            }
        }
        Collections.reverse(path);
        List<double[]> simplified = new ArrayList<>();
        for (double[] p : path) {
            while (simplified.size() >= 2) {
                double[] p0 = simplified.get(simplified.size() - 2);
                double[] p1 = simplified.get(simplified.size() - 1);
                boolean sameX = Math.abs(p0[0] - p1[0]) < 1e-6 && Math.abs(p1[0] - p[0]) < 1e-6;
                boolean sameY = Math.abs(p0[1] - p1[1]) < 1e-6 && Math.abs(p1[1] - p[1]) < 1e-6;
                if (sameX || sameY) {
                    simplified.remove(simplified.size() - 1);
                } else {
                    break;
                }
            }
            simplified.add(p);
        }
        int fromIdx = 0;
        int toIdx = simplified.size() - 1;
        while (fromIdx <= toIdx && Math.abs(simplified.get(fromIdx)[0] - ax) < 1e-6
                && Math.abs(simplified.get(fromIdx)[1] - ay) < 1e-6) {
            fromIdx++;
        }
        while (toIdx >= fromIdx && Math.abs(simplified.get(toIdx)[0] - bx) < 1e-6
                && Math.abs(simplified.get(toIdx)[1] - by) < 1e-6) {
            toIdx--;
        }
        int count = Math.max(0, toIdx - fromIdx + 1);
        double[] out = new double[count * 2];
        for (int i = 0; i < count; i++) {
            double[] p = simplified.get(fromIdx + i);
            out[i * 2] = p[0];
            out[i * 2 + 1] = p[1];
        }
        return out;
    }

    private static ZBlock layoutZoneBlock(int z, List<Integer>[] direct, List<Integer>[] children,
                                          int[] from, int[] to,
                                          double nodeW, double nodeH, double gapX, double gapY,
                                          boolean[] zoneRow, boolean[] zoneMachine, int[] zoneWrap) {
        List<ZBlock> parts = new ArrayList<>();
        if (!direct[z].isEmpty()) {
            int wrap = zoneWrap != null && z < zoneWrap.length ? zoneWrap[z] : 0;
            parts.add(layoutVertexSet(direct[z], from, to, nodeW, nodeH, gapX, gapY, wrap));
        }
        for (int c : children[z]) {
            parts.add(layoutZoneBlock(c, direct, children, from, to, nodeW, nodeH, gapX, gapY, zoneRow, zoneMachine, zoneWrap));
        }
        ZBlock content;
        if (parts.isEmpty()) {
            content = new ZBlock(0, 0, new int[0], new double[0], new double[0]);
        } else if (parts.size() == 1) {
            content = parts.get(0);
        } else if (zoneRow != null && z < zoneRow.length && zoneRow[z]) {
            double partGap = nodeW * 0.22;
            int totalV = 0;
            int totalZ = 0;
            double totalW = 0;
            double maxH = 0;
            for (ZBlock p : parts) {
                totalW += p.w;
                maxH = Math.max(maxH, p.h);
                totalV += p.verts.length;
                totalZ += p.zoneIds.length;
            }
            totalW += partGap * (parts.size() - 1);
            int[] vs = new int[totalV];
            double[] xs = new double[totalV];
            double[] ys = new double[totalV];
            int[] zids = new int[totalZ];
            double[][] zrs = new double[totalZ][];
            int at = 0;
            int zat = 0;
            double x = 0;
            for (ZBlock p : parts) {
                double oy = (maxH - p.h) / 2;
                for (int k = 0; k < p.verts.length; k++) {
                    vs[at] = p.verts[k];
                    xs[at] = x + p.xs[k];
                    ys[at] = oy + p.ys[k];
                    at++;
                }
                for (int k = 0; k < p.zoneIds.length; k++) {
                    zids[zat] = p.zoneIds[k];
                    double[] r = p.zoneRects[k];
                    zrs[zat] = new double[]{x + r[0], oy + r[1], r[2], r[3]};
                    zat++;
                }
                x += p.w + partGap;
            }
            content = new ZBlock(totalW, maxH, vs, xs, ys, zids, zrs);
        } else {
            double stackGap = nodeH * 0.22;
            double maxW = 0;
            double totalH = 0;
            int totalV = 0;
            int totalZ = 0;
            for (ZBlock p : parts) {
                maxW = Math.max(maxW, p.w);
                totalH += p.h;
                totalV += p.verts.length;
                totalZ += p.zoneIds.length;
            }
            totalH += stackGap * (parts.size() - 1);
            int[] vs = new int[totalV];
            double[] xs = new double[totalV];
            double[] ys = new double[totalV];
            int[] zids = new int[totalZ];
            double[][] zrs = new double[totalZ][];
            int at = 0;
            int zat = 0;
            double y = 0;
            for (ZBlock p : parts) {
                double ox = (maxW - p.w) / 2;
                for (int k = 0; k < p.verts.length; k++) {
                    vs[at] = p.verts[k];
                    xs[at] = ox + p.xs[k];
                    ys[at] = y + p.ys[k];
                    at++;
                }
                for (int k = 0; k < p.zoneIds.length; k++) {
                    zids[zat] = p.zoneIds[k];
                    double[] r = p.zoneRects[k];
                    zrs[zat] = new double[]{ox + r[0], y + r[1], r[2], r[3]};
                    zat++;
                }
                y += p.h + stackGap;
            }
            content = new ZBlock(maxW, totalH, vs, xs, ys, zids, zrs);
        }
        boolean machine = zoneMachine != null && z < zoneMachine.length && zoneMachine[z];
        boolean machineChild = false;
        if (zoneMachine != null) {
            for (int c : children[z]) {
                if (c < zoneMachine.length && zoneMachine[c]) {
                    machineChild = true;
                    break;
                }
            }
        }
        ZBlock marg = withZoneMargin(content, nodeW, nodeH, machine, machineChild);
        int[] zids = Arrays.copyOf(marg.zoneIds, marg.zoneIds.length + 1);
        double[][] zrs = Arrays.copyOf(marg.zoneRects, marg.zoneRects.length + 1);
        zids[zids.length - 1] = z;
        zrs[zrs.length - 1] = new double[]{0, 0, marg.w, marg.h};
        return new ZBlock(marg.w, marg.h, marg.verts, marg.xs, marg.ys, zids, zrs);
    }

    private static ZBlock withZoneMargin(ZBlock content, double nodeW, double nodeH, boolean machine, boolean machineChild) {
        double px = nodeW * (machine || machineChild ? 0.18 : 0.16);
        double pt = nodeH * (machine ? 0.55 : machineChild ? 0.36 : 0.32);
        double pb = nodeH * 0.10;
        if (content.verts.length == 0) {
            return new ZBlock(0, 0, content.verts, content.xs, content.ys);
        }
        double minW = machine ? nodeW * 1.50 : 0;
        double width = Math.max(content.w + 2 * px, minW);
        double xShift = (width - content.w) / 2;
        double[] xs = new double[content.xs.length];
        double[] ys = new double[content.ys.length];
        for (int i = 0; i < xs.length; i++) {
            xs[i] = content.xs[i] + xShift;
            ys[i] = content.ys[i] + pt;
        }
        double[][] zrs = new double[content.zoneRects.length][];
        for (int i = 0; i < zrs.length; i++) {
            double[] r = content.zoneRects[i];
            zrs[i] = new double[]{r[0] + xShift, r[1] + pt, r[2], r[3]};
        }
        return new ZBlock(width, content.h + pt + pb, content.verts, xs, ys,
                content.zoneIds.clone(), zrs);
    }

    private static ZBlock layoutVertexSet(List<Integer> verts, int[] from, int[] to,
                                          double nodeW, double nodeH, double gapX, double gapY, int wrap) {
        int m = verts.size();
        int cols = wrap > 0 ? Math.min(wrap, m) : m;
        int rows = (m + cols - 1) / cols;
        int[] vs = new int[m];
        double[] xs = new double[m];
        double[] ys = new double[m];
        for (int i = 0; i < m; i++) {
            int col = i % cols;
            int row = i / cols;
            int inRow = Math.min(cols, m - row * cols);
            double rowW = inRow * nodeW + (inRow - 1) * gapX;
            double fullW = cols * nodeW + (cols - 1) * gapX;
            double xOff = (fullW - rowW) / 2;
            vs[i] = verts.get(i);
            xs[i] = xOff + col * (nodeW + gapX) + nodeW / 2;
            ys[i] = row * (nodeH + gapY) + nodeH / 2;
        }
        double w = cols * nodeW + (cols - 1) * gapX;
        double h = rows * nodeH + (rows - 1) * gapY;
        return new ZBlock(w, h, vs, xs, ys);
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
