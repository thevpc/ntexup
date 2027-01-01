package net.thevpc.ntexup.extension.antennas;

import net.thevpc.ntexup.api.document.NTxSizeRequirements;
import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.renderer.NTxGraphics;
import net.thevpc.ntexup.api.renderer.NTxRenderDump;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.extension.antennas.phys.PatchAntennaMath;
import net.thevpc.ntexup.extension.antennas.phys.PatchGeometry;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NObjectElementBuilder;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * {@code patch-antenna}: a rectangular microstrip patch, drawn from above ({@code view:"2d"}, the default) or as
 * a solid ({@code view:"3d"}).
 *
 * <pre>
 *   patch-antenna(freq:2.4e9 er:4.4 h:1.6mm)
 *   patch-antenna(freq:2.4e9 feed:"inset" inset:11mm inset-w:6mm feed-w:3mm view:"3d")
 *   patch-antenna(freq:5.8e9 feed:"transformer" trim:2mm slot-w:1mm slot-l:9mm)
 *   patch-antenna(w:38mm l:29mm h:1.6mm er:4.4 feed:"probe" probe-x:0 probe-y:8mm)
 * </pre>
 *
 * Lengths are metres, or carry a unit ({@code 38mm}, {@code 35um}). Anything not given is computed from the
 * first-order design formulas for {@code freq}, {@code er} and {@code h}.
 */
public class PatchAntennaBuilder implements NTxNodeBuilder {

    private static final String[] PARAMS = {
            "freq", "er", "h", "tand", "t", "w", "l",
            "feed", "feed-w", "feed-l", "inset", "inset-w", "gap", "tr-w", "tr-l",
            "probe-x", "probe-y", "probe-d", "trim", "slot-w", "slot-l", "gnd-w", "gnd-l",
            "view", "yaw", "pitch", "z-scale",
            "title", "show-labels", "show-dimensions",
            "substrate-color", "ground-color", "patch-color", "feed-color",
            "text-color", "font-size", "theme", "lang", "locale"
    };

    @Override
    public void build(NTxNodeBuilderContext c) {
        c.id("patch-antenna")
                .parseParam()
                .matchesNamedPair(PARAMS)
                .end()
                .sizeRequirements(rc -> new NTxSizeRequirements(100, 2000, 460, 100, 2000, 360))
                .renderComponent(this::render);
    }

    private void render(NTxRendererContext rc) {
        NTxBounds2D b = rc.selfBounds2D();
        if (b.widthX() <= 40 || b.widthY() <= 30) {
            return;
        }
        rc.withinClip(b, rc2 -> renderBody(rc2, b));
    }

    /** The geometry the properties ask for. */
    static PatchGeometry geometry(NTxRendererContext rc) {
        double freq = Props.dbl(rc, "freq", 2.4e9);
        double er = Props.dbl(rc, "er", 4.4);
        double h = Props.length(rc, "h", 1.6e-3);
        PatchGeometry.Builder g = PatchGeometry.builder().design(freq, er, h)
                .substrate(er, h, Props.dbl(rc, "tand", 0.02))
                .copper(Props.length(rc, "t", 35e-6))
                .feed(PatchGeometry.Feed.parse(Props.string(rc, "feed", "inset")));
        double w = Props.length(rc, "w", Double.NaN);
        double l = Props.length(rc, "l", Double.NaN);
        if (!Double.isNaN(w)) {
            g.width(w);
            // a given width changes the length that resonates, unless the length is given too
            g.length(Double.isNaN(l) ? PatchAntennaMath.length(freq, er, h, w) : l);
        } else if (!Double.isNaN(l)) {
            g.length(l);
        }
        g.feedLine(Props.length(rc, "feed-w", 0), Props.length(rc, "feed-l", 0));
        g.inset(Props.length(rc, "inset", 0), Props.length(rc, "inset-w", 0), Props.length(rc, "gap", 0));
        g.transformer(Props.length(rc, "tr-w", 0), Props.length(rc, "tr-l", 0));
        g.probe(Props.length(rc, "probe-x", 0), Props.length(rc, "probe-y", 0), Props.length(rc, "probe-d", 0));
        g.trim(Props.length(rc, "trim", 0));
        g.slot(Props.length(rc, "slot-w", 0), Props.length(rc, "slot-l", 0));
        g.ground(Props.length(rc, "gnd-w", 0), Props.length(rc, "gnd-l", 0));
        return g.build();
    }

    private void renderBody(NTxRendererContext rc, NTxBounds2D b) {
        PatchGeometry geo = geometry(rc);
        boolean threeD = "3d".equalsIgnoreCase(Props.string(rc, "view", "2d"));
        boolean labels = Props.bool(rc, "show-labels", true);
        boolean dims = Props.bool(rc, "show-dimensions", true);
        String title = Props.string(rc, "title", Props.msg(rc, "antennas.patch-antenna.title." + geo.feed.name().toLowerCase()));
        Colors col = new Colors(
                Props.color(rc, "substrate-color", new Color(0x90CAF9), new Color(0xE3F2FD)),
                Props.color(rc, "ground-color", new Color(0x78909C), new Color(0xB0BEC5)),
                Props.color(rc, "patch-color", new Color(0xFFD700), new Color(0xD32F2F)),
                Props.color(rc, "feed-color", new Color(0xFFD700), new Color(0xB71C1C)),
                Props.color(rc, "text-color", Color.WHITE, new Color(0x263238)));
        int fs = (int) Math.max(8, Props.fontSize(rc, 10));
        NTxGraphics g = rc.graphics();
        if (title != null && !title.isEmpty()) {
            g.setFont(new Font("SansSerif", Font.BOLD, fs));
            g.setPaint(col.text);
            g.drawString(title, b.minX() + 6, b.minY() + fs + 2);
        }
        double top = b.minY() + fs * 2.0;
        double bottom = b.maxY() - fs * (threeD ? 2.2 : 1.5);
        NTxBounds2D area = NTxBounds2D.ofWidth(b.minX() + 6, top, b.widthX() - 12, Math.max(10, bottom - top));
        if (threeD) {
            double zs = Props.dbl(rc, "z-scale", Math.max(1.0, Math.min(12.0, 0.06 * geo.w / geo.h)));
            paint3d(g, geo, col, area, Props.dbl(rc, "yaw", 32), Props.dbl(rc, "pitch", 38), zs);
            if (labels) {
                g.setPaint(col.text);
                g.setFont(new Font("SansSerif", Font.PLAIN, Math.max(7, fs - 2)));
                g.drawString("W=" + mm(geo.w) + "  L=" + mm(geo.l) + "  h=" + mm(geo.h) + "  εr=" + fmt(geo.er)
                        + "  z×" + fmt(zs), b.minX() + 8, b.maxY() - fs * 0.7);
            }
        } else {
            paint2d(g, geo, col, area, fs, labels, dims);
        }
        NTxRenderDump dump = rc.renderDump().orNull();
        if (dump != null) {
            NObjectElementBuilder ob = NElement.ofObjectBuilder();
            ob.add("kind", NElement.of("patch-antenna"));
            ob.add("view", NElement.of(threeD ? "3d" : "2d"));
            ob.add("feed", NElement.of(geo.feed.name().toLowerCase()));
            ob.add("w", NElement.of(geo.w));
            ob.add("l", NElement.of(geo.l));
            ob.add("inset", NElement.of(geo.insetDepth));
            ob.add("inset-w", NElement.of(geo.insetW));
            ob.add("feed-w", NElement.of(geo.feedW));
            dump.dump(rc, "patch-antenna", ob.build());
        }
    }

    private static final class Colors {
        final Color substrate, ground, patch, feed, text;

        Colors(Color substrate, Color ground, Color patch, Color feed, Color text) {
            this.substrate = substrate;
            this.ground = ground;
            this.patch = patch;
            this.feed = feed;
            this.text = text;
        }
    }

    // ------------------------------------------------------------------------------------------------ 2D

    private void paint2d(NTxGraphics g, PatchGeometry geo, Colors col, NTxBounds2D area, int fs, boolean labels, boolean dims) {
        PatchGeometry.Rect sub = geo.substrate;
        double s = Math.min((area.widthX() - 70) / sub.width(), (area.widthY() - 14) / sub.height());
        double ox = area.minX() + (area.widthX() - sub.width() * s) / 2.0;
        double oy = area.minY() + (area.widthY() - sub.height() * s) / 2.0;
        // (x, y) in metres to the page: y grows upwards, the feed edge is at the bottom
        java.util.function.DoubleUnaryOperator px = x -> ox + (x - sub.x0) * s;
        java.util.function.DoubleUnaryOperator py = y -> oy + (sub.y1 - y) * s;

        g.setStroke(new BasicStroke(1.0f));
        // ground outline (a ground plane smaller than the substrate shows as a dashed edge)
        fillRect(g, px, py, sub, col.substrate, col.substrate.darker());
        if (geo.ground.width() < sub.width() - 1e-9 || geo.ground.height() < sub.height() - 1e-9) {
            g.setPaint(col.ground);
            g.setStroke(new BasicStroke(1.2f, BasicStroke.CAP_BUTT, BasicStroke.JOIN_MITER, 10f, new float[]{4, 3}, 0f));
            g.drawRect((float) px.applyAsDouble(geo.ground.x0), (float) py.applyAsDouble(geo.ground.y1),
                    (float) (geo.ground.width() * s), (float) (geo.ground.height() * s));
            g.setStroke(new BasicStroke(1.0f));
        }
        // copper
        g.setPaint(col.patch);
        poly(g, geo.outline, px, py);
        g.setPaint(col.feed);
        for (PatchGeometry.Rect r : geo.feedLines) {
            g.fillRect(px.applyAsDouble(r.x0), py.applyAsDouble(r.y1), r.width() * s, r.height() * s);
        }
        if (geo.slot != null) {
            g.setPaint(col.substrate);
            g.fillRect(px.applyAsDouble(geo.slot.x0), py.applyAsDouble(geo.slot.y1), geo.slot.width() * s, geo.slot.height() * s);
        }
        if (geo.feed == PatchGeometry.Feed.PROBE) {
            double cx = px.applyAsDouble(geo.w / 2 + geo.probeX), cy = py.applyAsDouble(geo.probeY), r = Math.max(2.5, geo.probeD * s / 2);
            g.setPaint(col.text);
            g.fillOval(cx - r - 1.5, cy - r - 1.5, 2 * r + 3, 2 * r + 3);
            g.setPaint(col.substrate);
            g.fillOval(cx - r, cy - r, 2 * r, 2 * r);
            g.setPaint(col.text);
            g.fillOval(cx - r * 0.45, cy - r * 0.45, r * 0.9, r * 0.9);
        }
        // labels
        g.setPaint(col.text);
        g.setFont(new Font("SansSerif", Font.PLAIN, Math.max(7, fs - 2)));
        double pxL = px.applyAsDouble(0), pxR = px.applyAsDouble(geo.w), pyT = py.applyAsDouble(geo.l), pyB = py.applyAsDouble(0);
        if (labels) {
            g.drawString("W=" + mm(geo.w), (pxL + pxR) / 2 - 20, pyT - 4);
            g.drawString("L=" + mm(geo.l), pxR + 6, (pyT + pyB) / 2);
            double lx = (pxL + pxR) / 2 + 6;
            switch (geo.feed) {
                case INSET:
                    // beside the feed line, below the copper
                    String l1 = "y0=" + mm(geo.insetDepth) + "  g=" + mm(geo.gap);
                    String l2 = "wf=" + mm(geo.feedW) + "  wi=" + mm(geo.insetW);
                    double right = (pxL + pxR) / 2 - 0.5 * (pxR - pxL) * (geo.insetW + geo.feedW) / geo.w - 8;
                    java.awt.FontMetrics fm = g.getFontMetrics();
                    g.drawString(l1, (float) (right - fm.stringWidth(l1)), (float) (pyB + fs + 4));
                    g.drawString(l2, (float) (right - fm.stringWidth(l2)), (float) (pyB + 2 * fs + 6));
                    break;
                case TRANSFORMER:
                    g.drawString("wt=" + mm(geo.trW) + "  lt=" + mm(geo.trL), lx + 10, py.applyAsDouble(-geo.trL / 2) + 4);
                    g.drawString("wf=" + mm(geo.feedW), lx + 10, py.applyAsDouble(-geo.feedL * 0.85));
                    break;
                case EDGE:
                    g.drawString("wf=" + mm(geo.feedW), lx + 10, py.applyAsDouble(-geo.feedL * 0.5));
                    break;
                default:
                    g.drawString("(" + mm(geo.probeX) + ", " + mm(geo.probeY) + ")  ⌀" + mm(geo.probeD),
                            px.applyAsDouble(geo.w / 2 + geo.probeX) + 8, py.applyAsDouble(geo.probeY) + 4);
                    break;
            }
            if (geo.trim > 0) {
                g.drawString("c=" + mm(geo.trim), pxR - 36, pyT + fs + 2);
            }
            String foot = "εr=" + fmt(geo.er) + "  h=" + mm(geo.h)
                    + (geo.slot != null ? "  slot " + mm(geo.slot.width()) + "×" + mm(geo.slot.height()) : "");
            g.drawString(foot, px.applyAsDouble(sub.x0) + 4, py.applyAsDouble(sub.y0) - 4);
        }
        if (dims) {
            g.setPaint(col.text);
            g.setStroke(new BasicStroke(0.8f));
            arrow(g, pxL, pyT - 8, pxR, pyT - 8);
            arrow(g, pxR + 10, pyT, pxR + 10, pyB);
        }
    }

    private static void fillRect(NTxGraphics g, java.util.function.DoubleUnaryOperator px, java.util.function.DoubleUnaryOperator py,
                                 PatchGeometry.Rect r, Color fill, Color line) {
        double x = px.applyAsDouble(r.x0), y = py.applyAsDouble(r.y1);
        double w = px.applyAsDouble(r.x1) - x, h = py.applyAsDouble(r.y0) - y;
        g.setPaint(fill);
        g.fillRect(x, y, w, h);
        g.setPaint(line);
        g.drawRect((float) x, (float) y, (float) w, (float) h);
    }

    private static void poly(NTxGraphics g, List<double[]> pts, java.util.function.DoubleUnaryOperator px, java.util.function.DoubleUnaryOperator py) {
        double[] xs = new double[pts.size()], ys = new double[pts.size()];
        for (int i = 0; i < xs.length; i++) {
            xs[i] = px.applyAsDouble(pts.get(i)[0]);
            ys[i] = py.applyAsDouble(pts.get(i)[1]);
        }
        g.fillPolygon(xs, ys, xs.length);
    }

    // ------------------------------------------------------------------------------------------------ 3D

    /** One flat piece of a solid, already in world space. */
    private static final class Face {
        final double[][] p; // 3 coordinates per vertex
        final double nx, ny, nz;
        final Color color;
        Face(double[][] p, double nx, double ny, double nz, Color color) {
            this.p = p;
            this.nx = nx;
            this.ny = ny;
            this.nz = nz;
            this.color = color;
        }
    }

    /** A polygon extruded from z0 to z1: top, and the side walls (the bottom is never seen from above). */
    private static List<Face> slab(List<double[]> outline, double z0, double z1, Color color) {
        List<Face> faces = new ArrayList<>();
        int n = outline.size();
        double[][] top = new double[n][];
        for (int i = 0; i < n; i++) {
            top[i] = new double[]{outline.get(i)[0], outline.get(i)[1], z1};
        }
        faces.add(new Face(top, 0, 0, 1, color));
        for (int i = 0; i < n; i++) {
            double[] a = outline.get(i), c = outline.get((i + 1) % n);
            double dx = c[0] - a[0], dy = c[1] - a[1];
            double len = Math.hypot(dx, dy);
            if (len < 1e-12) {
                continue;
            }
            // counter-clockwise outline: the outward normal is (dy, -dx)
            faces.add(new Face(new double[][]{{a[0], a[1], z0}, {c[0], c[1], z0}, {c[0], c[1], z1}, {a[0], a[1], z1}},
                    dy / len, -dx / len, 0, color));
        }
        return faces;
    }

    private static List<double[]> rect(PatchGeometry.Rect r) {
        return List.of(new double[]{r.x0, r.y0}, new double[]{r.x1, r.y0}, new double[]{r.x1, r.y1}, new double[]{r.x0, r.y1});
    }

    private void paint3d(NTxGraphics g, PatchGeometry geo, Colors col, NTxBounds2D area, double yawDeg, double pitchDeg, double zs) {
        double hz = geo.h * zs;
        double tz = Math.max(geo.t * zs, hz * 0.12);
        double zg0 = 0, zg1 = tz, zs0 = zg1, zs1 = zs0 + hz, zc1 = zs1 + tz;
        List<List<Face>> layers = new ArrayList<>();
        layers.add(slab(rect(geo.ground), zg0, zg1, col.ground));
        layers.add(slab(rect(geo.substrate), zs0, zs1, col.substrate));
        layers.add(slab(geo.outline, zs1, zc1, col.patch));
        for (PatchGeometry.Rect r : geo.feedLines) {
            layers.add(slab(rect(r), zs1, zc1, col.feed));
        }
        if (geo.slot != null) {
            // the slot shows the substrate again: a thin plate above the copper
            layers.add(slab(rect(geo.slot), zc1, zc1 + tz * 0.05, col.substrate));
        }
        if (geo.feed == PatchGeometry.Feed.PROBE) {
            List<double[]> disc = new ArrayList<>();
            double cx = geo.w / 2 + geo.probeX, cy = geo.probeY, r = geo.probeD / 2;
            for (int i = 0; i < 12; i++) {
                double a = 2 * Math.PI * i / 12;
                disc.add(new double[]{cx + r * Math.cos(a), cy + r * Math.sin(a)});
            }
            layers.add(slab(disc, zg0 - tz, zc1 + tz * 0.1, new Color(0x37474F)));
        }
        // view: yaw about z, then elevation; orthographic, depth towards the viewer
        double yaw = Math.toRadians(yawDeg), el = Math.toRadians(Math.max(5, Math.min(89, pitchDeg)));
        double cy = Math.cos(yaw), sy = Math.sin(yaw), ce = Math.cos(el), se = Math.sin(el);
        double mx = (geo.substrate.x0 + geo.substrate.x1) / 2, my = (geo.substrate.y0 + geo.substrate.y1) / 2, mz = (zg0 + zc1) / 2;
        double minX = Double.POSITIVE_INFINITY, maxX = Double.NEGATIVE_INFINITY, minY = Double.POSITIVE_INFINITY, maxY = Double.NEGATIVE_INFINITY;
        for (List<Face> layer : layers) {
            for (Face f : layer) {
                for (double[] v : f.p) {
                    double[] q = project(v, mx, my, mz, cy, sy, ce, se);
                    minX = Math.min(minX, q[0]);
                    maxX = Math.max(maxX, q[0]);
                    minY = Math.min(minY, q[1]);
                    maxY = Math.max(maxY, q[1]);
                }
            }
        }
        double scale = Math.min(area.widthX() / Math.max(1e-12, maxX - minX), area.widthY() / Math.max(1e-12, maxY - minY)) * 0.96;
        double ox = area.minX() + area.widthX() / 2 - (minX + maxX) / 2 * scale;
        double oy = area.minY() + area.widthY() / 2 + (minY + maxY) / 2 * scale;
        double[] light = norm(-0.3, -0.45, 0.85);
        g.setStroke(new BasicStroke(0.8f));
        for (List<Face> layer : layers) {
            List<Face> visible = new ArrayList<>();
            for (Face f : layer) {
                // normal in view space: facing the viewer when its depth component is positive
                double rx = f.nx * cy - f.ny * sy, ry = f.nx * sy + f.ny * cy;
                double facing = f.nz * se - ry * ce;
                if (facing > 1e-9) {
                    visible.add(f);
                }
            }
            visible.sort(Comparator.comparingDouble(f -> depth(f, mx, my, mz, cy, sy, ce, se)));
            for (Face f : visible) {
                double[] xs = new double[f.p.length], ys = new double[f.p.length];
                for (int i = 0; i < xs.length; i++) {
                    double[] q = project(f.p[i], mx, my, mz, cy, sy, ce, se);
                    xs[i] = ox + q[0] * scale;
                    ys[i] = oy - q[1] * scale;
                }
                double lambert = Math.max(0, f.nx * light[0] + f.ny * light[1] + f.nz * light[2]);
                g.setPaint(shade(f.color, 0.62 + 0.38 * lambert));
                g.fillPolygon(xs, ys, xs.length);
                g.setPaint(shade(f.color, 0.45));
                g.drawPolygon(xs, ys, xs.length);
            }
        }
    }

    /** {screen x, screen y (up)} of a world point. */
    private static double[] project(double[] v, double mx, double my, double mz, double cy, double sy, double ce, double se) {
        double x = v[0] - mx, y = v[1] - my, z = v[2] - mz;
        double x1 = x * cy - y * sy, y1 = x * sy + y * cy;
        return new double[]{x1, z * ce + y1 * se};
    }

    private static double depth(Face f, double mx, double my, double mz, double cy, double sy, double ce, double se) {
        double d = 0;
        for (double[] v : f.p) {
            double x = v[0] - mx, y = v[1] - my, z = v[2] - mz;
            double y1 = x * sy + y * cy;
            d += z * se - y1 * ce;
        }
        return d / f.p.length;
    }

    private static double[] norm(double x, double y, double z) {
        double n = Math.sqrt(x * x + y * y + z * z);
        return new double[]{x / n, y / n, z / n};
    }

    private static Color shade(Color c, double k) {
        k = Math.max(0, Math.min(1.2, k));
        return new Color(Math.min(255, (int) (c.getRed() * k)), Math.min(255, (int) (c.getGreen() * k)), Math.min(255, (int) (c.getBlue() * k)), c.getAlpha());
    }

    private void arrow(NTxGraphics g, double x1, double y1, double x2, double y2) {
        g.drawLine(x1, y1, x2, y2);
        double a = Math.atan2(y2 - y1, x2 - x1);
        double s = 4;
        g.drawLine(x2, y2, x2 - s * Math.cos(a - 0.4), y2 - s * Math.sin(a - 0.4));
        g.drawLine(x2, y2, x2 - s * Math.cos(a + 0.4), y2 - s * Math.sin(a + 0.4));
        g.drawLine(x1, y1, x1 + s * Math.cos(a - 0.4), y1 + s * Math.sin(a - 0.4));
        g.drawLine(x1, y1, x1 + s * Math.cos(a + 0.4), y1 + s * Math.sin(a + 0.4));
    }

    private static String mm(double m) {
        return String.format(java.util.Locale.ROOT, "%.2f mm", m * 1000.0);
    }

    private static String fmt(double v) {
        return String.format(java.util.Locale.ROOT, "%.3g", v);
    }
}
