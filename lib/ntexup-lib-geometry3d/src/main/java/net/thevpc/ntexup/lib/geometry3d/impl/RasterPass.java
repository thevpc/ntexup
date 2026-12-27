package net.thevpc.ntexup.lib.geometry3d.impl;

import net.thevpc.ntexup.api.document.elem2d.NTxPoint2D;
import net.thevpc.ntexup.api.renderer.NTxGraphics;
import net.thevpc.ntexup.lib.geometry3d.NTxCamera3D;
import net.thevpc.ntexup.lib.geometry3d.NTxMatrix3D;
import net.thevpc.ntexup.lib.geometry3d.NTxPoint3D;
import net.thevpc.ntexup.lib.geometry3d.NTxVector3D;
import net.thevpc.ntexup.lib.geometry3d.NtxElement3DPrimitive;
import net.thevpc.ntexup.lib.geometry3d.impl.primitives.NtxElement3DLine;
import net.thevpc.ntexup.lib.geometry3d.impl.primitives.NtxElement3DPolygon;
import net.thevpc.ntexup.lib.geometry3d.impl.primitives.NtxElement3DPolyline;
import net.thevpc.ntexup.lib.geometry3d.impl.primitives.NtxElement3DTriangle;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Composite;
import java.awt.Graphics2D;
import java.awt.Paint;
import java.awt.Stroke;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * Renders a scene's draw list through {@link SoftRaster}: per-pixel depth, shading with ambient, directional and
 * point lights and optional smooth (interpolated) normals, perspective, translucency, and depth-tested edges. Used
 * by {@link NtxGraphics3DImpl} when the scene asks for {@code renderer: raster}.
 */
final class RasterPass {
    /** Options read from the scene node. */
    static final class Options {
        int quality = 2;
        double ambient = 0.42;
        /** faces meeting at a vertex blend their normals only below this angle */
        double creaseDegrees = 40;
        /** outline the faces whose element asks for a contour */
        boolean edges = true;
        boolean smooth;
        double fovDegrees;
        NTxVector3D lightWorld;
        NTxPoint3D pointLight;
        double pointIntensity = 0.6;
        double specular = 0.25;
        double shininess = 32;
    }

    private final Options opt;
    private final NTxCamera3D camera;
    private final BiFunction<NtxGraphics3DImpl.DrawCommand, NTxPoint3D[], NTxPoint3D[]> toWorld;

    RasterPass(Options opt, NTxCamera3D camera, BiFunction<NtxGraphics3DImpl.DrawCommand, NTxPoint3D[], NTxPoint3D[]> toWorld) {
        this.opt = opt;
        this.camera = camera;
        this.toWorld = toWorld;
    }

    private static final class Tri {
        SoftRaster.Vertex a = new SoftRaster.Vertex(), b = new SoftRaster.Vertex(), c = new SoftRaster.Vertex();
        double[] camA, camB, camC;
        String keyA, keyB, keyC;
        int rgb;
        int alpha;
        double depth;
    }

    private static final class Seg {
        double[] p, q; // camera-space x, y, z (projected)
        int argb;
        double width;
    }

    /** Result of the pass: the picture and its placement. */
    record Output(BufferedImage image, double x, double y, double w, double h, List<Label> labels) {
    }

    /** Text of a labelled line, at a position in user units relative to the viewport's top left. */
    record Label(String text, double x, double y, Color color) {
    }

    Output render(List<NtxGraphics3DImpl.DrawCommand> commands, NTxPoint2D origin, double viewW, double viewH, double devScale, NTxGraphics graphics) {
        // ---- gather camera space geometry
        double zmin = Double.POSITIVE_INFINITY, zmax = Double.NEGATIVE_INFINITY, xmin = Double.POSITIVE_INFINITY, xmax = Double.NEGATIVE_INFINITY;
        double ymin = Double.POSITIVE_INFINITY, ymax = Double.NEGATIVE_INFINITY;
        for (NtxGraphics3DImpl.DrawCommand c : commands) {
            for (NTxPoint3D p : c.cam) {
                zmin = Math.min(zmin, p.z);
                zmax = Math.max(zmax, p.z);
                xmin = Math.min(xmin, p.x);
                xmax = Math.max(xmax, p.x);
                ymin = Math.min(ymin, p.y);
                ymax = Math.max(ymax, p.y);
            }
        }
        if (commands.isEmpty() || !(xmax >= xmin)) {
            return null;
        }
        double radius = Math.max(Math.max(xmax - xmin, ymax - ymin), zmax - zmin) / 2;
        double zc = (zmin + zmax) / 2;
        double zEye = 0, dist = 1;
        boolean persp = opt.fovDegrees > 1 && opt.fovDegrees < 170;
        if (persp) {
            double d = radius / Math.tan(Math.toRadians(opt.fovDegrees) / 2);
            zEye = zc + d + radius;
            dist = zEye - zc;
        }
        // ---- projected extents
        double px0 = Double.POSITIVE_INFINITY, px1 = Double.NEGATIVE_INFINITY, py0 = Double.POSITIVE_INFINITY, py1 = Double.NEGATIVE_INFINITY;
        for (NtxGraphics3DImpl.DrawCommand c : commands) {
            for (NTxPoint3D p : c.cam) {
                double w = persp ? Math.max(0.05, (zEye - p.z) / dist) : 1;
                px0 = Math.min(px0, p.x / w);
                px1 = Math.max(px1, p.x / w);
                py0 = Math.min(py0, p.y / w);
                py1 = Math.max(py1, p.y / w);
            }
        }
        double sw = px1 - px0, sh = py1 - py0;
        double scale = Double.MAX_VALUE;
        if (sw > 0) {
            scale = Math.min(scale, viewW / sw);
        }
        if (sh > 0) {
            scale = Math.min(scale, viewH / sh);
        }
        if (!(scale > 0) || !Double.isFinite(scale)) {
            scale = 1;
        }
        double cx = (px0 + px1) / 2, cy = (py0 + py1) / 2;
        int ss = Math.max(1, Math.min(4, opt.quality));
        int pxW = (int) Math.max(1, Math.round(viewW * devScale));
        int pxH = (int) Math.max(1, Math.round(viewH * devScale));
        while ((long) pxW * pxH * ss * ss > 24_000_000L && ss > 1) {
            ss--;
        }
        double pxPerUnit = pxW / viewW * ss;
        SoftRaster raster = new SoftRaster(pxW, pxH, ss);

        // ---- light directions in camera space
        NTxVector3D lightCam = lightCamera();
        NTxPoint3D pointCam = opt.pointLight == null ? null : camera.getViewMatrix().multiplyPoint(opt.pointLight);

        // ---- triangles and segments
        List<Tri> opaque = new ArrayList<>();
        List<Tri> glass = new ArrayList<>();
        List<Seg> segs = new ArrayList<>();
        List<Label> labels = new ArrayList<>();
        Map<String, List<double[]>> normalSum = new HashMap<>();
        double keyScale = radius > 0 ? 1e4 / radius : 1e4;
        for (NtxGraphics3DImpl.DrawCommand cmd : commands) {
            NtxElement3DPrimitive pr = cmd.primitive;
            NTxPoint3D[] world = toWorld.apply(cmd, pr.points());
            switch (pr.type()) {
                case POLYGON, TRIANGLE -> {
                    boolean fill, contour;
                    Paint bg, contourPaint, linePaint;
                    Composite comp;
                    Stroke contourStroke;
                    if (pr instanceof NtxElement3DPolygon pp) {
                        fill = pp.isFill();
                        contour = pp.isContour();
                        bg = pp.getBackgroundPaint();
                        contourPaint = pp.getContourPaint();
                        linePaint = pp.getLinePaint();
                        comp = pp.getComposite();
                        contourStroke = pp.getContourStroke();
                    } else {
                        NtxElement3DTriangle tt = (NtxElement3DTriangle) pr;
                        fill = tt.isFill();
                        contour = tt.isContour();
                        bg = tt.getBackgroundPaint();
                        contourPaint = tt.getContourPaint();
                        linePaint = tt.getLinePaint();
                        comp = tt.getComposite();
                        contourStroke = tt.getContourStroke();
                    }
                    if (!fill && !contour) {
                        contour = true;
                    }
                    NTxPoint3D[] cam = cmd.cam;
                    if (cam.length < 3) {
                        break;
                    }
                    if (fill) {
                        Color base = bg instanceof Color c ? c : new Color(0x9ca3af);
                        int alpha = base.getAlpha();
                        if (comp instanceof AlphaComposite ac && ac.getAlpha() < 1f) {
                            alpha = (int) Math.round(alpha * ac.getAlpha());
                        }
                        for (int i = 1; i + 1 < cam.length; i++) {
                            Tri t = new Tri();
                            t.camA = xyz(cam[0]);
                            t.camB = xyz(cam[i]);
                            t.camC = xyz(cam[i + 1]);
                            t.keyA = key(world[0], keyScale);
                            t.keyB = key(world[i], keyScale);
                            t.keyC = key(world[i + 1], keyScale);
                            t.rgb = base.getRGB() & 0xFFFFFF;
                            t.alpha = alpha;
                            t.depth = (cam[0].z + cam[i].z + cam[i + 1].z) / 3;
                            (alpha >= 255 ? opaque : glass).add(t);
                            if (opt.smooth) {
                                double[] n = faceNormal(t.camA, t.camB, t.camC);
                                for (String k : new String[]{t.keyA, t.keyB, t.keyC}) {
                                    normalSum.computeIfAbsent(k, kk -> new ArrayList<>()).add(n);
                                }
                            }
                        }
                    }
                    Paint edge = contourPaint != null ? contourPaint : linePaint;
                    if (contour && opt.edges && edge instanceof Color ec) {
                        float lw = contourStroke instanceof BasicStroke bs ? bs.getLineWidth() : 1f;
                        for (int i = 0; i < cam.length; i++) {
                            Seg s = new Seg();
                            s.p = xyz(cam[i]);
                            s.q = xyz(cam[(i + 1) % cam.length]);
                            s.argb = ec.getRGB();
                            s.width = lw;
                            segs.add(s);
                        }
                    }
                }
                case LINE -> {
                    NtxElement3DLine l = (NtxElement3DLine) pr;
                    Seg s = new Seg();
                    s.p = xyz(cmd.cam[0]);
                    s.q = xyz(cmd.cam[1]);
                    Paint p = l.getLinePaint() != null ? l.getLinePaint() : Color.BLACK;
                    s.argb = (p instanceof Color c ? c : Color.BLACK).getRGB();
                    s.width = l.getLineStroke() instanceof BasicStroke bs ? bs.getLineWidth() : 1.5;
                    segs.add(s);
                    if (l.getLabel() != null && l.getLabel().getText() != null && !l.getLabel().getText().isBlank()) {
                        double[] mid = {(s.p[0] + s.q[0]) / 2, (s.p[1] + s.q[1]) / 2, (s.p[2] + s.q[2]) / 2};
                        double[] sc = screen(mid, persp, zEye, dist, cx, cy, scale, 1, viewW, viewH);
                        if (sc != null) {
                            labels.add(new Label(l.getLabel().getText(), sc[0], sc[1], (p instanceof Color c ? c : Color.BLACK)));
                        }
                    }
                }
                case POLYLINE -> {
                    NtxElement3DPolyline pl = (NtxElement3DPolyline) pr;
                    Paint p = pl.getLinePaint() != null ? pl.getLinePaint() : Color.BLACK;
                    int argb = (p instanceof Color c ? c : Color.BLACK).getRGB();
                    double lw = pl.getLineStroke() instanceof BasicStroke bs ? bs.getLineWidth() : 1.5;
                    for (int i = 0; i + 1 < cmd.cam.length; i++) {
                        Seg s = new Seg();
                        s.p = xyz(cmd.cam[i]);
                        s.q = xyz(cmd.cam[i + 1]);
                        s.argb = argb;
                        s.width = lw;
                        segs.add(s);
                    }
                }
                default -> {
                }
            }
        }
        Map<String, List<double[]>> smooth = normalSum;
        // ---- draw
        double biasDepth = Math.max(1e-6, (zmax - zmin) * 2e-3);
        for (Tri t : opaque) {
            fill(raster, t, smooth, persp, zEye, dist, cx, cy, scale, pxPerUnit, viewW, viewH, lightCam, pointCam, true);
        }
        for (Seg s : segs) {
            double[] a = screen(s.p, persp, zEye, dist, cx, cy, scale, pxPerUnit, viewW, viewH);
            double[] b = screen(s.q, persp, zEye, dist, cx, cy, scale, pxPerUnit, viewW, viewH);
            if (a == null || b == null) {
                continue;
            }
            raster.line(a[0], a[1], a[2], b[0], b[1], b[2], s.width * pxPerUnit / Math.max(1, devScale) * 0.5 + 0.5 * ss, s.argb, biasDepth);
        }
        glass.sort((x, y) -> Double.compare(x.depth, y.depth));
        for (Tri t : glass) {
            fill(raster, t, smooth, persp, zEye, dist, cx, cy, scale, pxPerUnit, viewW, viewH, lightCam, pointCam, false);
        }
        return new Output(raster.resolve(), origin.x - viewW / 2, origin.y - viewH / 2, viewW, viewH, labels);
    }

    /** Average of the face normals around a vertex that lie within the crease angle of this face: edges stay sharp. */
    private double[] creased(List<double[]> around, double[] face) {
        if (around == null) {
            return face;
        }
        double cos = Math.cos(Math.toRadians(opt.creaseDegrees));
        double x = 0, y = 0, z = 0;
        for (double[] n : around) {
            if (n[0] * face[0] + n[1] * face[1] + n[2] * face[2] >= cos) {
                x += n[0];
                y += n[1];
                z += n[2];
            }
        }
        double len = Math.sqrt(x * x + y * y + z * z);
        return len < 1e-12 ? face : new double[]{x / len, y / len, z / len};
    }

    private static double[] xyz(NTxPoint3D p) {
        return new double[]{p.x, p.y, p.z};
    }

    private static String key(NTxPoint3D p, double k) {
        return Math.round(p.x * k) + "," + Math.round(p.y * k) + "," + Math.round(p.z * k);
    }

    /** Unit normal of the triangle in camera space, turned toward the viewer (+z). */
    private static double[] faceNormal(double[] a, double[] b, double[] c) {
        double ux = b[0] - a[0], uy = b[1] - a[1], uz = b[2] - a[2];
        double vx = c[0] - a[0], vy = c[1] - a[1], vz = c[2] - a[2];
        double nx = uy * vz - uz * vy, ny = uz * vx - ux * vz, nz = ux * vy - uy * vx;
        double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
        if (len < 1e-14) {
            return new double[]{0, 0, 1};
        }
        nx /= len;
        ny /= len;
        nz /= len;
        if (nz < 0) {
            nx = -nx;
            ny = -ny;
            nz = -nz;
        }
        return new double[]{nx, ny, nz};
    }

    private NTxVector3D lightCamera() {
        NTxVector3D dir = opt.lightWorld;
        if (dir == null) {
            return normalize(-0.35, 0.55, 0.75);
        }
        NTxMatrix3D view = camera.getViewMatrix();
        NTxPoint3D o = view.multiplyPoint(new NTxPoint3D(0, 0, 0));
        NTxPoint3D t = view.multiplyPoint(new NTxPoint3D(dir.x, dir.y, dir.z));
        return normalize(t.x - o.x, t.y - o.y, t.z - o.z);
    }

    private static NTxVector3D normalize(double x, double y, double z) {
        double l = Math.sqrt(x * x + y * y + z * z);
        return l < 1e-12 ? new NTxVector3D(0, 0, 1) : new NTxVector3D(x / l, y / l, z / l);
    }

    /** Buffer coordinates and depth of a camera-space point, or null behind the eye. */
    private static double[] screen(double[] p, boolean persp, double zEye, double dist, double cx, double cy, double scale, double pxPerUnit, double viewW, double viewH) {
        double w = 1;
        if (persp) {
            w = (zEye - p[2]) / dist;
            if (w < 0.05) {
                return null;
            }
        }
        double x = p[0] / w, y = p[1] / w;
        double ux = viewW / 2 + (x - cx) * scale;
        double uy = viewH / 2 - (y - cy) * scale;
        return new double[]{ux * pxPerUnit, uy * pxPerUnit, p[2], 1 / w};
    }

    private void fill(SoftRaster r, Tri t, Map<String, List<double[]>> smooth, boolean persp, double zEye, double dist, double cx, double cy,
                      double scale, double pxPerUnit, double viewW, double viewH, NTxVector3D lightCam, NTxPoint3D pointCam, boolean opaque) {
        double[][] cams = {t.camA, t.camB, t.camC};
        String[] keys = {t.keyA, t.keyB, t.keyC};
        SoftRaster.Vertex[] vs = {t.a, t.b, t.c};
        double[] fn = faceNormal(t.camA, t.camB, t.camC);
        for (int i = 0; i < 3; i++) {
            double[] s = screen(cams[i], persp, zEye, dist, cx, cy, scale, pxPerUnit, viewW, viewH);
            if (s == null) {
                return;
            }
            SoftRaster.Vertex v = vs[i];
            v.x = s[0];
            v.y = s[1];
            v.z = s[2];
            v.invW = s[3];
            v.cx = cams[i][0];
            v.cy = cams[i][1];
            v.cz = cams[i][2];
            double[] n = opt.smooth ? creased(smooth.get(keys[i]), fn) : fn;
            v.nx = n[0];
            v.ny = n[1];
            v.nz = n[2];
        }
        final int rgb = t.rgb;
        final int alpha = t.alpha;
        final double amb = opt.ambient;
        r.triangle(t.a, t.b, t.c, (nx, ny, nz, px, py, pz) -> shade(rgb, alpha, nx, ny, nz, px, py, pz, lightCam, pointCam, persp, zEye), opaque);
    }

    private int shade(int rgb, int alpha, double nx, double ny, double nz, double px, double py, double pz,
                      NTxVector3D lightCam, NTxPoint3D pointCam, boolean persp, double zEye) {
        double diffuse = Math.max(0, nx * lightCam.x + ny * lightCam.y + nz * lightCam.z);
        double spec = 0;
        // view vector: straight down the axis (orthographic) or toward the eye (perspective)
        double vx = 0, vy = 0, vz = 1;
        if (persp) {
            double dx = -px, dy = -py, dz = zEye - pz;
            double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
            vx = dx / l;
            vy = dy / l;
            vz = dz / l;
        }
        if (diffuse > 0 && opt.specular > 0) {
            double hx = lightCam.x + vx, hy = lightCam.y + vy, hz = lightCam.z + vz;
            double hl = Math.sqrt(hx * hx + hy * hy + hz * hz);
            double nh = Math.max(0, (nx * hx + ny * hy + nz * hz) / (hl < 1e-12 ? 1 : hl));
            spec += opt.specular * Math.pow(nh, opt.shininess);
        }
        double total = (1 - opt.ambient) * diffuse;
        if (pointCam != null) {
            double dx = pointCam.x - px, dy = pointCam.y - py, dz = pointCam.z - pz;
            double l = Math.sqrt(dx * dx + dy * dy + dz * dz);
            if (l > 1e-12) {
                double nd = Math.max(0, (nx * dx + ny * dy + nz * dz) / l);
                total += opt.pointIntensity * nd;
                if (nd > 0 && opt.specular > 0) {
                    double hx = dx / l + vx, hy = dy / l + vy, hz = dz / l + vz;
                    double hl = Math.sqrt(hx * hx + hy * hy + hz * hz);
                    spec += opt.specular * opt.pointIntensity * Math.pow(Math.max(0, (nx * hx + ny * hy + nz * hz) / (hl < 1e-12 ? 1 : hl)), opt.shininess);
                }
            }
        }
        double b = Math.min(1.2, opt.ambient + total * 1.15);
        int rr = clamp(((rgb >> 16) & 255) * b + 255 * spec);
        int gg = clamp(((rgb >> 8) & 255) * b + 255 * spec);
        int bb = clamp((rgb & 255) * b + 255 * spec);
        return (alpha << 24) | (rr << 16) | (gg << 8) | bb;
    }

    private static int clamp(double v) {
        return (int) Math.max(0, Math.min(255, Math.round(v)));
    }

    static AffineTransform unused() {
        return null;
    }
}
