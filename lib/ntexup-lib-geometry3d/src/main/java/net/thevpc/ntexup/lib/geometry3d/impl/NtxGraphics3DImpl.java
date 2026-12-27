package net.thevpc.ntexup.lib.geometry3d.impl;

import net.thevpc.ntexup.api.document.elem2d.NTxPoint2D;
import net.thevpc.ntexup.api.document.elem2d.NTxSize;
import net.thevpc.ntexup.api.document.elem2d.primitives.NtxElement2DLine;
import net.thevpc.ntexup.api.eval.NTxValueByName;
import net.thevpc.ntexup.api.renderer.NTxGraphics;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.renderer.text.NTxTextOptions;
import net.thevpc.ntexup.api.util.NTxColors;

import net.thevpc.ntexup.lib.geometry3d.*;
import net.thevpc.ntexup.lib.geometry3d.impl.primitives.*;
import net.thevpc.nuts.util.NUtils;

import java.awt.*;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;

public class NtxGraphics3DImpl implements NtxGraphics3D {
    private final NTxGraphics graphics;
    private final NTxRendererContext rendererContext;
    private NTxMatrix3D transform3D = NTxMatrix3D.identity();
    private NTxLight3D light3D = new NTxLight3DImpl();
    private boolean raster;
    private final RasterPass.Options rasterOptions = new RasterPass.Options();
    private NTxCamera3D camera = NTxCamera3DImpl.defaultCamera();
    private NTx3DMesh mesh = new DefaultNTx3DMesh();
    private double viewportWidth = -1;
    private double viewportHeight = -1;
    private double projectionScale = 1.0;
    private double projectionCenterX = 0;
    private double projectionCenterY = 0;
    private final boolean meshEnabled = false;
    private final boolean frontFacingEnabled = false;
    private final boolean frontFacingColouringEnabled = false;
    private final NTxRenderState3D state = new NTxRenderState3D() {
        @Override
        public NTxVector3D lightOrientation() {
            return light3D.orientation();
        }

        @Override
        public NtxElement3DPrimitive[] toPrimitives(NtxElement3D e) {
            return getElement3DUIFactory().toPrimitives(e, this);
        }
    };

    public NtxGraphics3DImpl(NTxGraphics graphics, NTxRendererContext rendererContext) {
        this.graphics = graphics;
        this.rendererContext = rendererContext;
    }

    public NTxCamera3D getCamera() {
        return camera;
    }

    public NtxGraphics3DImpl setCamera(NTxCamera3D camera) {
        this.camera = camera == null ? NTxCamera3DImpl.defaultCamera() : camera;
        return this;
    }

    public NTx3DMesh getMesh() {
        return mesh;
    }

    public NtxGraphics3DImpl setMesh(NTx3DMesh mesh) {
        this.mesh = mesh == null ? new DefaultNTx3DMesh() : mesh;
        return this;
    }

    /**
     * Declares the size of the area the 3D scene is drawn into. When set, the
     * projected geometry is uniformly scaled about {@code screenOrigin} so that
     * it fits that area. Without this, world units are mapped 1:1 to canvas
     * units, which renders millimetre-scale scenes as sub-pixel dots.
     */
    public NtxGraphics3DImpl setViewportSize(double width, double height) {
        this.viewportWidth = width;
        this.viewportHeight = height;
        return this;
    }

    /**
     * Projects world points to canvas coordinates, centring and uniformly
     * scaling the scene so that it fits the declared viewport.
     */
    private NTxPoint2D[] project(NTxPoint3D[] pts3d, NTxPoint2D origin) {
        NTxPoint2D[] ret = new NTxPoint2D[pts3d.length];
        NTxMatrix3D viewMatrix = camera.getViewMatrix();
        double ox = origin == null ? 0 : origin.x;
        double oy = origin == null ? 0 : origin.y;
        for (int i = 0; i < pts3d.length; i++) {
            NTxPoint3D pCam = viewMatrix.multiplyPoint(pts3d[i]);
            ret[i] = new NTxPoint2D(
                    ox + (pCam.x - projectionCenterX) * projectionScale,
                    oy - (pCam.y - projectionCenterY) * projectionScale
            );
        }
        return ret;
    }

    /**
     * Computes the uniform scale and camera-space centre that fit the given
     * camera-space extent into the declared viewport. Without a declared
     * viewport size the identity mapping is used, which maps world units 1:1 to
     * canvas units.
     */
    private void computeProjection(double minX, double maxX, double minY, double maxY) {
        projectionScale = 1.0;
        projectionCenterX = 0;
        projectionCenterY = 0;
        if (viewportWidth <= 0 || viewportHeight <= 0 || minX > maxX || minY > maxY) {
            return;
        }
        double w = maxX - minX;
        double h = maxY - minY;
        double s = Double.MAX_VALUE;
        if (w > 0) {
            s = Math.min(s, viewportWidth / w);
        }
        if (h > 0) {
            s = Math.min(s, viewportHeight / h);
        }
        if (s > 0 && Double.isFinite(s)) {
            projectionScale = s;
        }
        projectionCenterX = (minX + maxX) / 2;
        projectionCenterY = (minY + maxY) / 2;
    }

    @Override
    public void transform3D(NTxMatrix3D transform3D) {
        if (transform3D != null) {
            this.transform3D = this.transform3D.multiply(transform3D);
        }
    }

    public static class DrawCommand {
        NTxMatrix3D transform;
        NtxElement3DPrimitive primitive;
        /**
         * centroid depth in camera space (larger is nearer the camera)
         */
        double depth;
        /**
         * camera-space points
         */
        NTxPoint3D[] cam;
        double minX, maxX, minY, maxY;
        /**
         * camera-space plane (unit normal oriented toward the camera, +z), only
         * for filled surfaces that are not seen edge-on
         */
        boolean hasPlane;
        double nx, ny, nz, nd;

        void initDepth(NTxPoint3D[] cam) {
            this.cam = cam;
            minX = minY = Double.MAX_VALUE;
            maxX = maxY = -Double.MAX_VALUE;
            double sz = 0;
            for (NTxPoint3D p : cam) {
                minX = Math.min(minX, p.x);
                maxX = Math.max(maxX, p.x);
                minY = Math.min(minY, p.y);
                maxY = Math.max(maxY, p.y);
                sz += p.z;
            }
            depth = cam.length == 0 ? 0 : sz / cam.length;
            NTxElement3DPrimitiveType ty = primitive.type();
            if (cam.length >= 3 && (ty == NTxElement3DPrimitiveType.POLYGON || ty == NTxElement3DPrimitiveType.TRIANGLE)) {
                // Newell normal: robust for any planar polygon
                double x = 0, y = 0, z = 0;
                for (int i = 0; i < cam.length; i++) {
                    NTxPoint3D a = cam[i];
                    NTxPoint3D b = cam[(i + 1) % cam.length];
                    x += (a.y - b.y) * (a.z + b.z);
                    y += (a.z - b.z) * (a.x + b.x);
                    z += (a.x - b.x) * (a.y + b.y);
                }
                double len = Math.sqrt(x * x + y * y + z * z);
                if (len > 1e-12) {
                    x /= len;
                    y /= len;
                    z /= len;
                    if (z < 0) {
                        x = -x;
                        y = -y;
                        z = -z;
                    }
                    if (z > 1e-6) {
                        hasPlane = true;
                        nx = x;
                        ny = y;
                        nz = z;
                        nd = -(x * cam[0].x + y * cam[0].y + z * cam[0].z);
                    }
                }
            }
        }

        double side(NTxPoint3D p) {
            return nx * p.x + ny * p.y + nz * p.z + nd;
        }
    }

    /**
     * A polyline (helix, curve...) spans a wide depth range: sorting it as a
     * single item puts it entirely in front of or behind every other shape.
     * Each segment is sorted on its own instead, so a helix wraps around a
     * pillar.
     */
    private static java.util.List<NtxElement3DPrimitive> splitForDepth(NtxElement3DPrimitive p) {
        if (p.type() == NTxElement3DPrimitiveType.POLYLINE) {
            NTxPoint3D[] pts = p.points();
            if (pts != null && pts.length > 2) {
                java.util.List<NtxElement3DPrimitive> r = new ArrayList<>(pts.length - 1);
                for (int i = 0; i < pts.length - 1; i++) {
                    NtxElement3DPolyline s = new NtxElement3DPolyline(new NTxPoint3D[]{pts[i], pts[i + 1]});
                    s.copyStyle(p);
                    r.add(s);
                }
                return r;
            }
        }
        return java.util.Collections.singletonList(p);
    }

    /**
     * Painter's ordering. Items are first sorted far-to-near by centroid depth,
     * then every pair whose screen bounds overlap is ordered by plane tests
     * (an item entirely on the camera side of a face's plane is drawn after
     * that face), and a stable topological sort applies those constraints.
     * Sorting by a single depth value alone draws the hidden faces of a
     * pyramid over its visible ones.
     */
    static final class DepthSorter {
        private static final int MAX_PAIRWISE = 6000;

        static DrawCommand[] sort(java.util.List<DrawCommand> items) {
            items.sort(Comparator.comparingDouble(c -> c.depth));
            int n = items.size();
            DrawCommand[] init = items.toArray(new DrawCommand[0]);
            if (n < 2 || n > MAX_PAIRWISE) {
                return init;
            }
            double sx = 0;
            for (DrawCommand c : init) {
                sx = Math.max(sx, Math.max(c.maxX - c.minX, c.maxY - c.minY));
            }
            double eps = Math.max(1e-9, sx * 1e-6);
            // fast overlap search: items sorted by minX
            Integer[] byX = new Integer[n];
            for (int i = 0; i < n; i++) {
                byX[i] = i;
            }
            Arrays.sort(byX, Comparator.comparingDouble(i -> init[i].minX));
            java.util.List<java.util.List<Integer>> after = new ArrayList<>(n);
            for (int i = 0; i < n; i++) {
                after.add(null);
            }
            int[] inDegree = new int[n];
            for (int ii = 0; ii < n; ii++) {
                int a = byX[ii];
                DrawCommand ca = init[a];
                for (int jj = ii + 1; jj < n; jj++) {
                    int b = byX[jj];
                    DrawCommand cb = init[b];
                    if (cb.minX >= ca.maxX - eps) {
                        break;
                    }
                    if (cb.minY >= ca.maxY - eps || ca.minY >= cb.maxY - eps) {
                        continue;
                    }
                    if (!ca.hasPlane && !cb.hasPlane) {
                        continue;
                    }
                    if (!overlap2D(ca.cam, cb.cam, eps)) {
                        continue;
                    }
                    int r = order(ca, cb, eps);
                    if (r < 0) {
                        addEdge(after, inDegree, a, b);
                    } else if (r > 0) {
                        addEdge(after, inDegree, b, a);
                    }
                }
            }
            // Kahn's algorithm, preferring the centroid order; cycles are broken
            // by emitting the farthest remaining item.
            java.util.PriorityQueue<Integer> ready = new java.util.PriorityQueue<>();
            for (int i = 0; i < n; i++) {
                if (inDegree[i] == 0) {
                    ready.add(i);
                }
            }
            boolean[] done = new boolean[n];
            DrawCommand[] out = new DrawCommand[n];
            int k = 0;
            int scan = 0;
            while (k < n) {
                int cur;
                if (!ready.isEmpty()) {
                    cur = ready.poll();
                    if (done[cur]) {
                        continue;
                    }
                } else {
                    while (done[scan]) {
                        scan++;
                    }
                    cur = scan;
                }
                done[cur] = true;
                out[k++] = init[cur];
                java.util.List<Integer> next = after.get(cur);
                if (next != null) {
                    for (int m : next) {
                        if (!done[m] && --inDegree[m] == 0) {
                            ready.add(m);
                        }
                    }
                }
            }
            return out;
        }

        /**
         * Separating-axis test on the screen projection (camera x/y); items are
         * convex (segments, triangles, quads). Touching does not count, so
         * neighbouring faces that only share an edge get no constraint.
         */
        static boolean overlap2D(NTxPoint3D[] a, NTxPoint3D[] b, double eps) {
            return !separatedByEdgeOf(a, a, b, eps) && !separatedByEdgeOf(b, a, b, eps);
        }

        private static boolean separatedByEdgeOf(NTxPoint3D[] e, NTxPoint3D[] a, NTxPoint3D[] b, double eps) {
            int n = e.length;
            int edges = n == 2 ? 1 : n;
            for (int i = 0; i < edges; i++) {
                NTxPoint3D p = e[i];
                NTxPoint3D q = e[(i + 1) % n];
                double ax = -(q.y - p.y);
                double ay = q.x - p.x;
                double len = Math.sqrt(ax * ax + ay * ay);
                if (len < 1e-12) {
                    continue;
                }
                ax /= len;
                ay /= len;
                double amin = Double.MAX_VALUE, amax = -Double.MAX_VALUE;
                for (NTxPoint3D t : a) {
                    double d = t.x * ax + t.y * ay;
                    amin = Math.min(amin, d);
                    amax = Math.max(amax, d);
                }
                double bmin = Double.MAX_VALUE, bmax = -Double.MAX_VALUE;
                for (NTxPoint3D t : b) {
                    double d = t.x * ax + t.y * ay;
                    bmin = Math.min(bmin, d);
                    bmax = Math.max(bmax, d);
                }
                if (amax <= bmin + eps || bmax <= amin + eps) {
                    return true;
                }
            }
            return false;
        }

        private static void addEdge(java.util.List<java.util.List<Integer>> after, int[] inDegree, int from, int to) {
            java.util.List<Integer> l = after.get(from);
            if (l == null) {
                l = new ArrayList<>(4);
                after.set(from, l);
            }
            l.add(to);
            inDegree[to]++;
        }

        /**
         * @return -1 when a must be drawn before b, 1 when after, 0 when unknown
         */
        private static int order(DrawCommand a, DrawCommand b, double eps) {
            int ra = a.hasPlane ? faceVs(a, b, eps) : 0;
            int rb = b.hasPlane ? -faceVs(b, a, eps) : 0;
            if (ra == 0) {
                return rb;
            }
            if (rb == 0 || rb == ra) {
                return ra;
            }
            // Contradicting planes: typically two neighbouring faces of a convex
            // surface, each lying behind the other's plane. They do not really
            // overlap on screen, and constraining them would only create cycles.
            return 0;
        }

        /**
         * @return -1 when x lies on the camera side of (or on) f's plane, so f is
         * drawn first; 1 when x lies behind it; 0 when x straddles the plane
         */
        private static int faceVs(DrawCommand f, DrawCommand x, double eps) {
            boolean front = true;
            boolean back = true;
            for (NTxPoint3D p : x.cam) {
                double s = f.side(p);
                if (s < -eps) {
                    front = false;
                }
                if (s > eps) {
                    back = false;
                }
                if (!front && !back) {
                    return 0;
                }
            }
            if (front) {
                return -1;
            }
            return 1;
        }
    }


    private NTxPoint3D[] applyTransform(NTxPoint3D[] points, DrawCommand c) {
        NTxPoint3D[] r = new NTxPoint3D[points.length];
        NTxMatrix3D nt = c.transform == null ? transform3D : transform3D.multiply(c.transform);
        for (int i = 0; i < r.length; i++) {
            r[i] = nt.multiplyPoint(points[i]);
        }
        return r;
    }

    private NTxPoint3D applyTransform(NTxPoint3D point, DrawCommand c) {
        NTxMatrix3D nt = c.transform == null ? transform3D : transform3D.multiply(c.transform);
        return nt.multiplyPoint(point);
    }

    private NtxElement3DPrimitive[] toPrimitives(NtxElement3D element3D) {
        NTx3DMesh m = mesh.configureElement(element3D);
        java.util.List<NtxElement3DPrimitive> result = new ArrayList<>();
        for (NtxElement3DPrimitive p : getElement3DUIFactory().toPrimitives(element3D, state)) {
            switch (p.type()) {
                case ARC:
                case POLYLINE:
                case LINE: {
                    result.add(p);
                    break;
                }
                case POLYGON: {
                    NtxElement3DPolygon pp = (NtxElement3DPolygon) p;
                    if (meshEnabled) {
                        if (pp.isFill()) {
                            NtxElement3DPolygon pp3 = new NtxElement3DPolygon(pp.getNodes(), true, false);
                            pp3.copyStyle(pp);
                            pp3.setLinePaint(null);
                            pp3.setContourPaint(null);
                            m.triangulatePolygon(pp3, result);
                            if (pp.isContour()) {
                                java.util.List<NTxPoint3D> d = new ArrayList<>(Arrays.asList(pp.getNodes()));
                                d.add(pp.getNodes()[0]);// close the loop
                                NtxElement3DPolyline p4 = new NtxElement3DPolyline(d.toArray(new NTxPoint3D[0]));
                                p4.copyStyle(pp);
                                result.add(p4);
                            }
                        } else {
                            result.add(pp);
                        }
                    } else {
                        result.add(pp);
                    }
                    break;
                }
                case TRIANGLE: {
                    NtxElement3DTriangle pp = (NtxElement3DTriangle) p;
                    if (meshEnabled) {
                        if (pp.isFill()) {
                            NtxElement3DTriangle pp3 = new NtxElement3DTriangle(pp.getP1(), pp.getP2(), pp.getP3(), true, false);
                            pp3.copyStyle(pp);
                            m.refineTriangle(pp3, result);
                            if (pp.isContour()) {
                                NtxElement3DTriangle p4 = new NtxElement3DTriangle(pp.getP1(), pp.getP2(), pp.getP3(), false, true);
                                pp3.copyStyle(pp);
                                result.add(p4);
                            }
                        } else {
                            if (pp.isContour()) {
                                result.add(pp);
                            } else {
                                NtxElement3DTriangle p4 = new NtxElement3DTriangle(pp.getP1(), pp.getP2(), pp.getP3(), false, true);
                                p4.copyStyle(pp);
                                result.add(p4);
                            }
                        }
                    } else {
                        result.add(pp);
                    }
                    break;
                }
                default: {
                    result.add(p);
                }
            }
        }
        return result.toArray(new NtxElement3DPrimitive[0]);
    }

    @Override
    public void draw3D(NtxElement3D element3D, NTxPoint2D origin) {
        NTx3DMesh oldMesh = mesh;
        NtxElement3DPrimitive[] primitives = toPrimitives(element3D);
        double oldScale = projectionScale;
        double oldCenterX = projectionCenterX;
        double oldCenterY = projectionCenterY;
        //NTxMatrix3D old = getTransform3D() == null ? NTxMatrix3D.identity() : getTransform3D();
        final double[] ext = {Double.MAX_VALUE, -Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE};
        NTxMatrix3D viewMatrix = camera.getViewMatrix();
        java.util.List<DrawCommand> list = new ArrayList<>();
        for (NtxElement3DPrimitive primitive : primitives) {
            for (NtxElement3DPrimitive part : splitForDepth(primitive)) {
                DrawCommand c = new DrawCommand();
                c.primitive = part;
                c.transform = primitive.getTransform();
                NTxMatrix3D t = c.transform == null ? transform3D : transform3D.multiply(c.transform);
                NTxPoint3D[] pts = part.points();
                NTxPoint3D[] cam = new NTxPoint3D[pts.length];
                for (int i = 0; i < pts.length; i++) {
                    cam[i] = viewMatrix.multiplyPoint(t.multiplyPoint(pts[i]));
                    ext[0] = Math.min(ext[0], cam[i].x);
                    ext[1] = Math.max(ext[1], cam[i].x);
                    ext[2] = Math.min(ext[2], cam[i].y);
                    ext[3] = Math.max(ext[3], cam[i].y);
                }
                c.initDepth(cam);
                list.add(c);
            }
        }
        if (raster && viewportWidth > 0 && viewportHeight > 0) {
            drawRaster(list, origin);
            setMesh(oldMesh);
            return;
        }
        DrawCommand[] commands = DepthSorter.sort(list);
        computeProjection(ext[0], ext[1], ext[2], ext[3]);
        for (DrawCommand cmd : commands) {
            switch (cmd.primitive.type()) {
                case LINE: {
                    draw3DElement3DLine((NtxElement3DLine) cmd.primitive, origin, cmd);
                    break;
                }
                case ARC: {
                    draw3DElement3DArc((NtxElement3DArc) cmd.primitive, origin, cmd);
                    break;
                }
                case POLYGON: {
                    draw3DElement3DPolygon((NtxElement3DPolygon) cmd.primitive, origin, cmd);
                    break;
                }

                case POLYLINE: {
                    draw3DElement3DPolyline((NtxElement3DPolyline) cmd.primitive, origin, cmd);
                    break;
                }
                case TRIANGLE: {
                    draw3DElement3DTriangle((NtxElement3DTriangle) cmd.primitive, origin, cmd);
                    break;
                }
            }
        }
        setMesh(oldMesh);
        projectionScale = oldScale;
        projectionCenterX = oldCenterX;
        projectionCenterY = oldCenterY;
    }


    private void drawRaster(java.util.List<DrawCommand> list, NTxPoint2D origin) {
        Graphics2D g2 = graphics.graphics2D();
        java.awt.geom.AffineTransform at = g2.getTransform();
        double devScale = Math.sqrt(Math.abs(at.getDeterminant()));
        if (!(devScale > 0) || !Double.isFinite(devScale)) {
            devScale = 1;
        }
        RasterPass pass = new RasterPass(rasterOptions, camera, (cmd, pts) -> applyTransform(pts, cmd));
        RasterPass.Output out = pass.render(list, origin, viewportWidth, viewportHeight, devScale, graphics);
        if (out == null) {
            return;
        }
        java.awt.geom.AffineTransform place = new java.awt.geom.AffineTransform();
        place.translate(out.x(), out.y());
        place.scale(out.w() / out.image().getWidth(), out.h() / out.image().getHeight());
        Object oldInterp = g2.getRenderingHint(RenderingHints.KEY_INTERPOLATION);
        g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
        g2.drawImage(out.image(), place, null);
        if (oldInterp != null) {
            g2.setRenderingHint(RenderingHints.KEY_INTERPOLATION, oldInterp);
        }
        if (!out.labels().isEmpty()) {
            Font old = g2.getFont();
            g2.setFont(old.deriveFont(Font.PLAIN, (float) Math.max(7, viewportHeight * 0.04)));
            FontMetrics fm = g2.getFontMetrics();
            for (RasterPass.Label l : out.labels()) {
                g2.setColor(l.color());
                g2.drawString(l.text(), (float) (out.x() + l.x() - fm.stringWidth(l.text()) / 2.0), (float) (out.y() + l.y() + fm.getAscent() / 2.0));
            }
            g2.setFont(old);
        }
    }

    public NTxMatrix3D getTransform3D() {
        return transform3D;
    }

    public NtxGraphics3DImpl setTransform3D(NTxMatrix3D transform3D) {
        this.transform3D = transform3D;
        return this;
    }

    /// ////////////////////////////////////////////////////


    private void draw3DElement3DLine(NtxElement3DLine pr, NTxPoint2D origin, DrawCommand cmd) {
        NTxPoint3D[] pts3d = applyTransform(new NTxPoint3D[]{pr.getFrom(), pr.getTo()}, cmd);
        NTxPoint2D[] pts2d = project(pts3d, origin);
        Paint lp = NUtils.firstNonNull(pr.getLinePaint(), pr.getForegroundPaint(), Color.BLACK);
        graphics.draw2D(
                new NtxElement2DLine(pts2d[0], pts2d[1])
                        .setStartArrow(pr.getStartArrow())
                        .setEndArrow(pr.getEndArrow())
                        .setComposite(pr.getComposite())
                        .setBackgroundPaint(pr.getBackgroundPaint())
                        .setLinePaint(lp)
                        .setLineStroke(pr.getLineStroke())
        );
        NtxElement3DLineLabel lbl = pr.getLabel();
        if (lbl != null && lbl.getText() != null && !lbl.getText().trim().isEmpty()) {
            draw3DLineLabel(lbl, pts3d[0], pts3d[1], pts2d[0], pts2d[1], origin, cmd, lp);
        }
    }

    private void draw3DLineLabel(NtxElement3DLineLabel lbl, NTxPoint3D p1_3d, NTxPoint3D p2_3d, NTxPoint2D p1, NTxPoint2D p2, NTxPoint2D origin, DrawCommand cmd, Paint linePaint) {
        double pos = lbl.getPosition();
        double t = (pos <= 0 ? 50.0 : pos) / 100.0;

        double lx;
        double ly;

        if (lbl.getOffset3d() != null) {
            double bx3d = p1_3d.x + (p2_3d.x - p1_3d.x) * t + lbl.getOffset3d().x;
            double by3d = p1_3d.y + (p2_3d.y - p1_3d.y) * t + lbl.getOffset3d().y;
            double bz3d = p1_3d.z + (p2_3d.z - p1_3d.z) * t + lbl.getOffset3d().z;
            NTxPoint2D[] proj = project(new NTxPoint3D[]{new NTxPoint3D(bx3d, by3d, bz3d)}, origin);
            lx = proj[0].x;
            ly = proj[0].y;
        } else {
            lx = p1.x + (p2.x - p1.x) * t;
            ly = p1.y + (p2.y - p1.y) * t;
        }

        NTxTextOptions textOptions = new NTxTextOptions();
        if (rendererContext != null) {
            textOptions.defaultFont = NTxValueByName.getFontInfo(rendererContext);
            textOptions.sr = rendererContext.sizeRef();
        }
        if (lbl.getFontSize() != null) {
            textOptions.fontSize = lbl.getFontSize();
        } else if (textOptions.defaultFont != null && textOptions.defaultFont.size != null) {
            textOptions.fontSize = textOptions.defaultFont.size;
        } else {
            textOptions.fontSize = NTxSize.ofPage(2.0);
        }
        textOptions.bold = !Boolean.FALSE.equals(lbl.getFontBold());
        if (Boolean.TRUE.equals(lbl.getFontItalic())) {
            textOptions.italic = true;
        }
        if (lbl.getFontFamily() != null && !lbl.getFontFamily().isEmpty()) {
            textOptions.fontFamily = lbl.getFontFamily();
        }
        Paint fg = lbl.getForegroundColor() != null ? lbl.getForegroundColor() : linePaint;
        if (fg != null) {
            textOptions.foregroundColor = fg;
        }
        if (lbl.getBackgroundColor() != null) {
            textOptions.backgroundColor = lbl.getBackgroundColor();
        }

        Font f = textOptions.resolveFont(graphics, true);
        if (f == null) {
            f = new Font("SansSerif", Font.BOLD, 22);
        }
        graphics.setFont(f);
        float fontSize = f.getSize2D();

        double dx = p2.x - p1.x;
        double dy = p2.y - p1.y;
        double len = Math.sqrt(dx * dx + dy * dy);
        double tx_dir = 1.0;
        double ty_dir = 0.0;
        double nx = 0;
        double ny = -1;
        if (len > 1e-4) {
            tx_dir = dx / len;
            ty_dir = dy / len;
            if (Math.abs(dx) < 1e-3) {
                nx = -1.0;
                ny = 0.0;
            } else if (Math.abs(dy) < 1e-3) {
                nx = 0.0;
                ny = -1.0;
            } else {
                nx = -dy / len;
                ny = dx / len;
                if (ny > 0) {
                    nx = -nx;
                    ny = -ny;
                }
            }
        }

        double dPerp = 0;
        boolean hasOffsetPerp = false;
        NTxSize perpSize = lbl.getOffsetPerpSize();
        if (perpSize != null) {
            hasOffsetPerp = true;
            switch (perpSize.type()) {
                case PARENT: {
                    dPerp = (perpSize.value() / 100.0) * len;
                    break;
                }
                case PAGE: {
                    double pageSize = rendererContext != null ? rendererContext.globalBounds2D().widthX() : 800;
                    dPerp = (perpSize.value() / 100.0) * pageSize;
                    break;
                }
                case PX:
                case REM: {
                    dPerp = perpSize.size();
                    break;
                }
                case BOUNDS: {
                    dPerp = perpSize.width();
                    break;
                }
            }
        } else if (lbl.getOffsetPerp() != null) {
            hasOffsetPerp = true;
            dPerp = (lbl.getOffsetPerp() / 100.0) * len;
        }

        double dParallel = 0;
        boolean hasOffsetParallel = false;
        NTxSize parSize = lbl.getOffsetParallelSize();
        if (parSize != null) {
            hasOffsetParallel = true;
            switch (parSize.type()) {
                case PARENT: {
                    dParallel = (parSize.value() / 100.0) * len;
                    break;
                }
                case PAGE: {
                    double pageSize = rendererContext != null ? rendererContext.globalBounds2D().widthX() : 800;
                    dParallel = (parSize.value() / 100.0) * pageSize;
                    break;
                }
                case PX:
                case REM: {
                    dParallel = parSize.size();
                    break;
                }
                case BOUNDS: {
                    dParallel = parSize.width();
                    break;
                }
            }
        } else if (lbl.getOffsetParallel() != null) {
            hasOffsetParallel = true;
            dParallel = (lbl.getOffsetParallel() / 100.0) * len;
        }

        double dUp = 0;
        boolean hasOffsetUp = false;
        NTxSize upSize = lbl.getOffsetUpSize();
        if (upSize != null) {
            hasOffsetUp = true;
            switch (upSize.type()) {
                case PARENT: {
                    dUp = (upSize.value() / 100.0) * len;
                    break;
                }
                case PAGE: {
                    double pageSize = rendererContext != null ? rendererContext.globalBounds2D().widthY() : 600;
                    dUp = (upSize.value() / 100.0) * pageSize;
                    break;
                }
                case PX:
                case REM: {
                    dUp = upSize.size();
                    break;
                }
                case BOUNDS: {
                    dUp = upSize.height();
                    break;
                }
            }
        }

        if (hasOffsetPerp) {
            lx += nx * dPerp;
            ly += ny * dPerp;
        }
        if (hasOffsetParallel) {
            lx += tx_dir * dParallel;
            ly += ty_dir * dParallel;
        }
        if (hasOffsetUp) {
            ly -= dUp;
        }
        if (lbl.getOffset2d() != null) {
            lx += lbl.getOffset2d().x;
            ly += lbl.getOffset2d().y;
        }
        if (lbl.getOffset3d() == null && lbl.getOffset2d() == null && !hasOffsetPerp && !hasOffsetParallel && !hasOffsetUp) {
            // Default perp offset so label doesn't overlap the line
            lx += nx * (fontSize * 0.7);
            ly += ny * (fontSize * 0.7);
        }

        FontMetrics fm = graphics.getFontMetrics(f);
        String text = lbl.getText();
        java.awt.geom.Rectangle2D bounds = fm.getStringBounds(text, graphics.graphics2D());
        double sw = bounds.getWidth();
        double sh = bounds.getHeight();
        double tx = lx - sw / 2.0;
        double ty = ly + fm.getAscent() - sh / 2.0;

        graphics.drawString(text, tx, ty, textOptions);
    }

    private void draw3DElement3DArc(NtxElement3DArc pr, NTxPoint2D origin, DrawCommand cmd) {
        double x = origin.x;
        double y = origin.y;
        NTxPoint3D[] pts3d = applyTransform(new NTxPoint3D[]{pr.getFrom(), pr.getTo()}, cmd);
        NTxPoint2D[] pts2d = project(pts3d, origin);

        NTxPoint2D point1 = pts2d[0];
        NTxPoint2D point2 = pts2d[1];
        double xmin = Math.min(point1.x, point2.x);
        double w = Math.abs(point1.x - point2.x);
        double ymin = Math.min(point1.y, point2.y);
        double h = Math.abs(point1.y - point2.y);
        Paint oldPaint = graphics.graphics2D().getPaint();
        Graphics2D g = graphics.graphics2D();
        Stroke oldStroke = g.getStroke();
        if (pr.getLinePaint() != null) {
            graphics.setPaint(pr.getLinePaint());
        }
        if (pr.getLineStroke() != null) {
            graphics.setStroke(pr.getLineStroke());
        }
        graphics.drawArc(
                xmin, ymin,
                w,
                h,
                pr.getStartAngle(),
                pr.getEndAngle()
        );
        graphics.setPaint(oldPaint);
        graphics.setStroke(oldStroke);
    }

    private void draw3DElement3DPolygon(NtxElement3DPolygon pr, NTxPoint2D origin, DrawCommand cmd) {
        NTx3DMesh oldMesh = mesh;
        setMesh(oldMesh.configureElement(pr));
        NTxPoint3D[] pts3d = applyTransform(pr.points(), cmd);
        NTxPoint2D[] pts2d = project(pts3d, origin);
        double[] xx = new double[pts2d.length];
        double[] yy = new double[pts2d.length];
        for (int i = 0; i < xx.length; i++) {
            xx[i] = pts2d[i].x;
            yy[i] = pts2d[i].y;
        }
        NTxVector3D worldNormal = NTx3DUtils.surfaceNormal(pts3d[0], pts3d[1], pts3d[2]);
        NTxPoint3D centroid = NTx3DUtils.computeCentroid(pts3d);
        NTxVector3D viewDir = camera.getPosition().asVector().minus(centroid.asVector()).normalize();

        // Dot product: > 0 means face points toward camera
        boolean isFrontFacing = worldNormal.dot(viewDir) > 0;
        if (!frontFacingEnabled) {
            isFrontFacing = true;
        }
        double d = worldNormal.dot(getLight3D().orientation());
        Graphics2D g = graphics.graphics2D();
        boolean fill = pr.isFill();
        boolean contour = pr.isContour();
        if (!fill && !contour) {
            contour = true;
        }
        if (fill && isFrontFacing) {
            Paint oldPaint = g.getPaint();
            Composite oldComposite = g.getComposite();
            Paint bg = pr.getBackgroundPaint();
            _graphicsSetPaint(bg,d);
            if (pr.getComposite() != null) {
                graphics.setComposite(pr.getComposite());
            }
            graphics.fillPolygon(xx, yy, xx.length);
            graphics.setPaint(oldPaint);
            graphics.setComposite(oldComposite);
        }
        if (contour) {
            Paint oldPaint = g.getPaint();
            Composite oldComposite = g.getComposite();
            Stroke oldStroke = g.getStroke();
            Paint cc = NUtils.firstNonNull(pr.getLinePaint(), pr.getContourPaint(), Color.BLACK);
            _graphicsSetPaint(cc);
            if (pr.getComposite() != null) {
                graphics.setComposite(pr.getComposite());
            }
            if (pr.getContourStroke() != null) {
                graphics.setStroke(pr.getContourStroke());
            }
            graphics.drawPolygon(xx, yy, xx.length);
            graphics.setPaint(oldPaint);
            graphics.setComposite(oldComposite);
            graphics.setStroke(oldStroke);
        }
        mesh = oldMesh;
    }

    private void _graphicsSetPaint(Paint bg) {
        if (bg == null) {
            return;
        }
        if (bg instanceof Color) {
            graphics.setColor((Color) bg);
        } else {
            graphics.setPaint(bg);
        }
    }

    private void _graphicsSetPaint(Paint bg, double d) {
        if (bg instanceof Color) {
            if(frontFacingColouringEnabled){
                graphics.setColor(NTxColors.withB((Color) bg, Math.abs((float) d)));
            }else{
                graphics.setColor((Color) bg);
            }
        } else {
            graphics.setPaint(bg);
        }
    }

    private void draw3DElement3DPolyline(NtxElement3DPolyline pr, NTxPoint2D origin, DrawCommand cmd) {
        NTxPoint3D[] pts3d = applyTransform(pr.points(), cmd);
        NTxPoint2D[] pts2d = project(pts3d, origin);
        double[] xx = new double[pts3d.length];
        double[] yy = new double[pts3d.length];
        for (int i = 0; i < xx.length; i++) {
            NTxPoint2D pp = pts2d[i];
            xx[i] = pp.x;
            yy[i] = pp.y;
        }
        Graphics2D g = graphics.graphics2D();
        Paint oldPaint = g.getPaint();
        Stroke oldStroke = g.getStroke();
        if (pr.getLinePaint() != null) {
            graphics.setPaint(pr.getLinePaint());
        }
        if (pr.getLineStroke() != null) {
            graphics.setStroke(pr.getLineStroke());
        }
        graphics.drawPolyline(xx, yy, xx.length);
        graphics.setPaint(oldPaint);
        graphics.setStroke(oldStroke);
    }

    private void draw3DElement3DTriangle(NtxElement3DTriangle pr, NTxPoint2D origin, DrawCommand cmd) {
        NTx3DMesh oldMesh = mesh;
        setMesh(oldMesh.configureElement(pr));
        NTxPoint3D[] pts3d = applyTransform(pr.points(), cmd);
        NTxPoint2D[] pts2d = project(pts3d, origin);
        double[] xx = new double[3];
        double[] yy = new double[3];

        NTxPoint2D pp1 = pts2d[0];
        xx[0] = pp1.x;
        yy[0] = pp1.y;

        NTxPoint2D pp2 = pts2d[1];
        xx[1] = pp2.x;
        yy[1] = pp2.y;

        NTxPoint2D pp3 = pts2d[2];
        xx[2] = pp3.x;
        yy[2] = pp3.y;

        // i would here test for faces that are visible or not

        NTxVector3D worldNormal = NTx3DUtils.surfaceNormal(pts3d[0], pts3d[1], pts3d[2]);
        NTxPoint3D centroid = NTx3DUtils.computeCentroid(pts3d);
        NTxVector3D viewDir = camera.getPosition().asVector().minus(centroid.asVector()).normalize();

        // Dot product: > 0 means face points toward camera
        double dotProduct = worldNormal.dot(viewDir);
        boolean isFrontFacing = dotProduct > 0;
        if (!frontFacingEnabled) {
            isFrontFacing = true;
        }
        if (!isFrontFacing) {
            return; // Don't draw at all
        }
        double d = 1;//worldNormal.dot(getLight3D().orientation());
        Graphics2D g = graphics.graphics2D();
        boolean contour = pr.isContour();
        boolean fill = pr.isFill();
        if (!contour && !fill) {
            contour = true;
        }
        if (fill && isFrontFacing) {
            Paint oldPaint = g.getPaint();
            Composite oldComposite = g.getComposite();
            _graphicsSetPaint(NUtils.firstNonNull(pr.getLinePaint(), pr.getContourPaint()));
            _graphicsSetPaint(pr.getBackgroundPaint(), d);
            if (pr.getComposite() != null) {
                graphics.setComposite(pr.getComposite());
            }
            graphics.fillPolygon(xx, yy, xx.length);
            graphics.setPaint(oldPaint);
            graphics.setComposite(oldComposite);
        }
        if (contour) {
            Paint oldPaint = g.getPaint();
            Stroke oldStroke = g.getStroke();
            _graphicsSetPaint(pr.getContourPaint());
            if (pr.getContourStroke() != null) {
                graphics.setStroke(pr.getContourStroke());
            }
            graphics.drawPolygon(xx, yy, xx.length);
            graphics.setPaint(oldPaint);
            graphics.setStroke(oldStroke);
        }
        mesh = oldMesh;
    }

    private Element3DUIFactory getElement3DUIFactory() {
        return rendererContext.engine().computeIfAbsent(Element3DUIFactory.class.getName(), key -> new Element3DUIFactory(rendererContext.engine())).get();
    }


    @Override
    public NTxLight3D getLight3D() {
        return light3D;
    }

    @Override
    public NTxLight3D setLight3D(NTxLight3D light3D) {
        this.light3D = light3D == null ? new NTxLight3DImpl() : light3D;
        return this.light3D;
    }

    /** Switches between the vector painter (default) and the z-buffer rasterizer. */
    public NtxGraphics3DImpl setRaster(boolean raster) {
        this.raster = raster;
        return this;
    }

    public boolean isRaster() {
        return raster;
    }

    /** Rasterizer options: quality (1 draft .. 3 high), ambient light, smooth shading, field of view, lights, highlights. */
    public NtxGraphics3DImpl configureRaster(int quality, double ambient, boolean smooth, double fovDegrees, NTxVector3D lightWorld,
                                             NTxPoint3D pointLight, double pointIntensity, double specular, double shininess, boolean edges) {
        if (lightWorld != null) {
            setLight3D(new NTxLight3DImpl().setOrientation(lightWorld));
        }
        rasterOptions.edges = edges;
        rasterOptions.quality = quality;
        rasterOptions.ambient = Math.max(0, Math.min(1, ambient));
        rasterOptions.smooth = smooth;
        rasterOptions.fovDegrees = fovDegrees;
        rasterOptions.lightWorld = lightWorld;
        rasterOptions.pointLight = pointLight;
        rasterOptions.pointIntensity = pointIntensity;
        rasterOptions.specular = specular;
        rasterOptions.shininess = Math.max(1, shininess);
        return this;
    }
}
