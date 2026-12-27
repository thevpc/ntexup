package net.thevpc.ntexup.extension.shapes3d.impl.builders;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.util.NTxColorMaps;
import net.thevpc.ntexup.extension.shapes3d.impl.NtxElement3DNodeParser;
import net.thevpc.ntexup.extension.shapes3d.impl.NtxShapes3dUtils;
import net.thevpc.ntexup.extension.shapes3d.impl.RealToRelativeMapper;
import net.thevpc.ntexup.lib.geometry3d.NTxElement3DFactory;
import net.thevpc.ntexup.lib.geometry3d.NTxPoint3D;
import net.thevpc.ntexup.lib.geometry3d.NtxElement3D;
import net.thevpc.ntexup.lib.geometry3d.impl.composite.NtxElement3DGroup;
import net.thevpc.ntexup.lib.geometry3d.impl.mesh.TriMesh;
import net.thevpc.ntexup.lib.geometry3d.impl.primitives.NtxElement3DLine;
import net.thevpc.ntexup.lib.geometry3d.impl.primitives.NtxElement3DLineLabel;
import net.thevpc.ntexup.lib.geometry3d.impl.primitives.NtxElement3DTriangle;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.expr.NExprContextBuilder;
import net.thevpc.nuts.expr.NExprMutableContext;
import net.thevpc.nuts.expr.NExprNode;
import net.thevpc.nuts.expr.NExprVar;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.nuts.util.NOptional;

import java.awt.Color;
import java.awt.Paint;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * 3D charts inside {@code scene3d}: {@code axisbox} (the box with grids, ticks and labels), {@code surfaceplot}
 * ({@code f: "sin(x) * cos(z)"} over a range, coloured by height) and {@code scatter3d} (points inside the same box).
 * All three share {@code position} (centre), {@code size}, {@code x-range}, {@code y-range} and {@code z-range}, so they fit together.
 */
public abstract class Element3DPlotsBuilder implements NtxElement3DNodeParser, NTxNodeBuilder {
    private final String id;

    protected Element3DPlotsBuilder(String id) {
        this.id = id;
    }

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(id).parseParam().matchesAny().end().renderComponent(c -> {
        });
    }

    @Override
    public List<String> getId3d() {
        return List.of(id);
    }

    public static final class AxisBox extends Element3DPlotsBuilder {
        public AxisBox() {
            super("axisbox");
        }
    }

    public static final class SurfacePlot extends Element3DPlotsBuilder {
        public SurfacePlot() {
            super("surfaceplot");
        }
    }

    public static final class Scatter3d extends Element3DPlotsBuilder {
        public Scatter3d() {
            super("scatter3d");
        }
    }

    /** Where the plot sits and what its axes mean. */
    private record Frame(NTxPoint3D c, NTxPoint3D size, double[] xr, double[] yr, double[] zr) {
        double x(double v) {
            return c.x - size.x / 2 + size.x * (v - xr[0]) / (xr[1] - xr[0]);
        }

        double y(double v) {
            return c.y - size.y / 2 + size.y * (v - yr[0]) / (yr[1] - yr[0]);
        }

        double z(double v) {
            return c.z - size.z / 2 + size.z * (v - zr[0]) / (zr[1] - zr[0]);
        }
    }

    private static double[] range(NTxRendererContext ctx, String name, double lo, double hi) {
        NElement e = ctx.computePropertyValue(name).orNull();
        if (e == null) {
            return new double[]{lo, hi};
        }
        e = ctx.evalExpression(e).orElse(e);
        List<NElement> items = e.isAnyArray() ? e.asArray().get().children() : e.isAnyTuple() ? e.asTuple().get().params() : List.of();
        if (items.size() < 2) {
            return new double[]{lo, hi};
        }
        double a = NTxValue.of(items.get(0)).asDoubleOrNumber().orElse(lo), b = NTxValue.of(items.get(1)).asDoubleOrNumber().orElse(hi);
        return b > a ? new double[]{a, b} : new double[]{a, a + 1};
    }

    private Frame frame(NTxRendererContext ctx, NTxBounds2D b, double[] yDefault) {
        NTxNode node = ctx.node();
        NTxPoint3D c = NtxShapes3dUtils.resolvePosition3D(node, NTxPropName.POSITION, ctx, b).orElse(NTxPoint3D.ofZero());
        NTxPoint3D size = NtxShapes3dUtils.resolveDistance(node, "size", ctx, b).orElse(new NTxPoint3D(40, 40, 40));
        return new Frame(c, size, range(ctx, "x-range", 0, 1), range(ctx, "y-range", yDefault[0], yDefault[1]), range(ctx, "z-range", 0, 1));
    }

    @Override
    public NtxElement3D createElement3D(NTxRendererContext ctx, NTxBounds2D b, RealToRelativeMapper mapper, NtxElement3DNodeParserFactory parserFactory) {
        NtxElement3DGroup g;
        switch (id) {
            case "axisbox" -> g = axisBox(ctx, frame(ctx, b, new double[]{0, 1}));
            case "surfaceplot" -> g = surface(ctx, b);
            default -> g = scatter(ctx, b);
        }
        if (!id.equals("axisbox")) {
            NtxShapes3dUtils.apply3dProps(ctx.node(), g, ctx, b, true);
        }
        return g;
    }

    // ---------------------------------------------------------------- axis box

    private NtxElement3DLine line(NTxPoint3D a, NTxPoint3D b, Color c, double w) {
        NtxElement3DLine l = NTxElement3DFactory.line(a, b);
        l.setLinePaint(c);
        l.setLineStroke(new java.awt.BasicStroke((float) w));
        return l;
    }

    private NtxElement3DLine tick(NTxPoint3D from, NTxPoint3D to, String text, Color c) {
        NtxElement3DLine l = line(from, to, c, 1);
        l.setLabel(new NtxElement3DLineLabel().setText(text).setPosition(100));
        return l;
    }

    private static String num(double v) {
        return Math.abs(v - Math.rint(v)) < 1e-9 ? String.valueOf((long) Math.rint(v)) : String.format(Locale.ROOT, "%.2g", v);
    }

    private NtxElement3DGroup axisBox(NTxRendererContext ctx, Frame f) {
        NtxElement3DGroup g = new NtxElement3DGroup();
        Color edge = new Color(0, 0, 0, 160), grid = new Color(0, 0, 0, 45);
        double x0 = f.c.x - f.size.x / 2, x1 = f.c.x + f.size.x / 2, y0 = f.c.y - f.size.y / 2, y1 = f.c.y + f.size.y / 2, z0 = f.c.z - f.size.z / 2, z1 = f.c.z + f.size.z / 2;
        int n = (int) (double) NTxValue.of(ctx.computePropertyValue("divisions").orNull()).asDoubleOrNumber().orElse(4.0);
        n = Math.max(1, Math.min(20, n));
        // grids on the floor and the two back walls
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            double x = x0 + (x1 - x0) * t, y = y0 + (y1 - y0) * t, z = z0 + (z1 - z0) * t;
            g.add(line(new NTxPoint3D(x, y0, z0), new NTxPoint3D(x, y0, z1), grid, 1));
            g.add(line(new NTxPoint3D(x0, y0, z), new NTxPoint3D(x1, y0, z), grid, 1));
            g.add(line(new NTxPoint3D(x, y0, z0), new NTxPoint3D(x, y1, z0), grid, 1));
            g.add(line(new NTxPoint3D(x0, y, z0), new NTxPoint3D(x1, y, z0), grid, 1));
            g.add(line(new NTxPoint3D(x0, y0, z), new NTxPoint3D(x0, y1, z), grid, 1));
            g.add(line(new NTxPoint3D(x0, y, z0), new NTxPoint3D(x0, y, z1), grid, 1));
        }
        // the edges of the box
        double[][] corners = {{x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1}, {x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};
        int[][] edges = {{0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
        for (int[] e : edges) {
            g.add(line(new NTxPoint3D(corners[e[0]][0], corners[e[0]][1], corners[e[0]][2]), new NTxPoint3D(corners[e[1]][0], corners[e[1]][1], corners[e[1]][2]), edge, 1.4));
        }
        // ticks with their values on the three front edges
        double out = Math.max(f.size.x, Math.max(f.size.y, f.size.z)) * 0.07;
        for (int i = 0; i <= n; i++) {
            double t = (double) i / n;
            double x = x0 + (x1 - x0) * t, y = y0 + (y1 - y0) * t, z = z0 + (z1 - z0) * t;
            g.add(tick(new NTxPoint3D(x, y0, z1), new NTxPoint3D(x, y0 - out * 0.3, z1 + out), num(f.xr[0] + (f.xr[1] - f.xr[0]) * t), edge));
            g.add(tick(new NTxPoint3D(x1, y0, z), new NTxPoint3D(x1 + out, y0 - out * 0.3, z), num(f.zr[0] + (f.zr[1] - f.zr[0]) * t), edge));
            g.add(tick(new NTxPoint3D(x0, y, z1), new NTxPoint3D(x0 - out, y, z1 + out * 0.6), num(f.yr[0] + (f.yr[1] - f.yr[0]) * t), edge));
        }
        return g;
    }

    // ---------------------------------------------------------------- surface

    private NtxElement3DGroup surface(NTxRendererContext ctx, NTxBounds2D b) {
        Frame f = frame(ctx, b, new double[]{-1, 1});
        String expr = NTxValue.of(ctx.computePropertyValue("f").orNull()).asStringOrName().orElse("0");
        int n = (int) (double) NTxValue.of(ctx.computePropertyValue("samples").orNull()).asDoubleOrNumber().orElse(30.0);
        n = Math.max(2, Math.min(150, n));
        String map = NTxValue.of(ctx.computePropertyValue("color-map").orNull()).asStringOrName().orElse("viridis");
        NExprMutableContext ex = NExprContextBuilder.of().declareBuiltins().declareMathConstants().declareMathFunctions().buildMutable();
        NOptional<NExprNode> parsed = ex.parse(expr);
        NtxElement3DGroup g = new NtxElement3DGroup();
        if (!parsed.isPresent()) {
            ctx.log(NMsg.ofC("surfaceplot: cannot parse f: %s", expr).asWarning(), ctx.source());
            return g;
        }
        double[][] h = new double[n + 1][n + 1];
        double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
        for (int i = 0; i <= n; i++) {
            for (int j = 0; j <= n; j++) {
                double x = f.xr[0] + (f.xr[1] - f.xr[0]) * i / n, z = f.zr[0] + (f.zr[1] - f.zr[0]) * j / n;
                NOptional<Object> r = parsed.get().eval(ex.childContext().declareVar(NExprVar.ofVar("x", x)).declareVar(NExprVar.ofVar("z", z)).build());
                double v = NTxValue.of(r.orNull()).asDoubleOrNumber().orElse(0.0);
                h[i][j] = v;
                if (Double.isFinite(v)) {
                    lo = Math.min(lo, v);
                    hi = Math.max(hi, v);
                }
            }
        }
        boolean fixed = ctx.computePropertyValue("y-range").isPresent();
        double ylo = fixed ? f.yr[0] : lo, yhi = fixed ? f.yr[1] : hi;
        if (!(yhi > ylo)) {
            yhi = ylo + 1;
        }
        Frame ff = new Frame(f.c, f.size, f.xr, new double[]{ylo, yhi}, f.zr);
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                NTxPoint3D p00 = pt(ff, i, j, n, h), p10 = pt(ff, i + 1, j, n, h), p11 = pt(ff, i + 1, j + 1, n, h), p01 = pt(ff, i, j + 1, n, h);
                double avg = (h[i][j] + h[i + 1][j] + h[i + 1][j + 1] + h[i][j + 1]) / 4;
                Paint col = NTxColorMaps.at(map, (avg - ylo) / (yhi - ylo));
                for (NTxPoint3D[] t : new NTxPoint3D[][]{{p00, p01, p11}, {p00, p11, p10}}) {
                    NtxElement3DTriangle tri = new NtxElement3DTriangle(t[0], t[1], t[2], true, false);
                    tri.setBackgroundPaint(col);
                    g.add(tri);
                }
            }
        }
        return g;
    }

    private static NTxPoint3D pt(Frame f, int i, int j, int n, double[][] h) {
        double x = f.xr[0] + (f.xr[1] - f.xr[0]) * i / n, z = f.zr[0] + (f.zr[1] - f.zr[0]) * j / n;
        double y = Math.max(f.yr[0], Math.min(f.yr[1], h[i][j]));
        return new NTxPoint3D(f.x(x), f.y(y), f.z(z));
    }

    // ---------------------------------------------------------------- scatter

    private NtxElement3DGroup scatter(NTxRendererContext ctx, NTxBounds2D b) {
        Frame f = frame(ctx, b, new double[]{0, 1});
        NtxElement3DGroup g = new NtxElement3DGroup();
        NElement pe = ctx.computePropertyValue("data").orNull();
        if (pe == null) {
            return g;
        }
        pe = ctx.evalExpression(pe).orElse(pe);
        List<double[]> pts = new ArrayList<>();
        if (pe.isAnyString()) {
            // a file (relative to the document) or the text itself: one point per line, x y z separated by commas, semicolons, tabs or spaces
            String value = pe.asStringValue().orElse("");
            String text = value;
            if (value.indexOf('\n') < 0) {
                try {
                    text = ctx.resolvePath(pe).readString();
                } catch (Exception ex) {
                    ctx.log(NMsg.ofC("scatter3d: cannot read %s: %s", value, ex.getMessage()).asWarning(), ctx.source());
                    return g;
                }
            }
            for (String line : text.split("\\R")) {
                String[] t = line.strip().split("[,;\\s]+");
                if (t.length >= 3) {
                    try {
                        pts.add(new double[]{Double.parseDouble(t[0]), Double.parseDouble(t[1]), Double.parseDouble(t[2])});
                    } catch (NumberFormatException header) {
                        // a header line
                    }
                }
            }
        } else if (pe.isAnyArray()) {
            for (NElement item : pe.asArray().get().children()) {
                List<NElement> xyz = item.isAnyTuple() ? item.asTuple().get().params() : item.isAnyArray() ? item.asArray().get().children() : List.of();
                if (xyz.size() >= 3) {
                    pts.add(new double[]{NTxValue.of(xyz.get(0)).asDoubleOrNumber().orElse(0.0), NTxValue.of(xyz.get(1)).asDoubleOrNumber().orElse(0.0), NTxValue.of(xyz.get(2)).asDoubleOrNumber().orElse(0.0)});
                }
            }
        }
        String map = NTxValue.of(ctx.computePropertyValue("color-map").orNull()).asStringOrName().orElse("viridis");
        double radius = Math.max(f.size.x, Math.max(f.size.y, f.size.z)) * NTxValue.of(ctx.computePropertyValue("dot").orNull()).asDoubleOrNumber().orElse(0.025);
        boolean fixed = ctx.computePropertyValue("y-range").isPresent();
        double lo = f.yr[0], hi = f.yr[1];
        if (!fixed && !pts.isEmpty()) {
            lo = Double.POSITIVE_INFINITY;
            hi = Double.NEGATIVE_INFINITY;
            for (double[] p : pts) {
                lo = Math.min(lo, p[1]);
                hi = Math.max(hi, p[1]);
            }
            hi = hi > lo ? hi : lo + 1;
        }
        Frame ff = new Frame(f.c, f.size, f.xr, new double[]{lo, hi}, f.zr);
        for (double[] p : pts) {
            TriMesh m = TriMesh.icosphere(ff.x(p[0]), ff.y(p[1]), ff.z(p[2]), radius, 1);
            Paint col = NTxColorMaps.at(map, (p[1] - lo) / (hi - lo));
            for (int i = 0; i < m.size(); i++) {
                double[] t = m.tris.get(i);
                NtxElement3DTriangle tri = new NtxElement3DTriangle(new NTxPoint3D(t[0], t[1], t[2]), new NTxPoint3D(t[3], t[4], t[5]), new NTxPoint3D(t[6], t[7], t[8]), true, false);
                tri.setBackgroundPaint(col);
                g.add(tri);
            }
        }
        return g;
    }
}
