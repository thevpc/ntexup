package net.thevpc.ntexup.extension.shapes3d.impl.builders;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.extension.shapes3d.impl.NtxElement3DNodeParser;
import net.thevpc.ntexup.extension.shapes3d.impl.NtxShapes3dUtils;
import net.thevpc.ntexup.extension.shapes3d.impl.RealToRelativeMapper;
import net.thevpc.ntexup.lib.geometry3d.NTxElement3DFactory;
import net.thevpc.ntexup.lib.geometry3d.NTxMatrix3D;
import net.thevpc.ntexup.lib.geometry3d.NTxPoint3D;
import net.thevpc.ntexup.lib.geometry3d.NtxElement3D;
import net.thevpc.ntexup.lib.geometry3d.impl.composite.NtxElement3DGroup;
import net.thevpc.ntexup.lib.geometry3d.impl.mesh.Csg;
import net.thevpc.ntexup.lib.geometry3d.impl.mesh.MeshIO;
import net.thevpc.ntexup.lib.geometry3d.impl.mesh.TriMesh;
import net.thevpc.ntexup.lib.geometry3d.impl.primitives.NtxElement3DTriangle;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.text.NMsg;

import java.awt.Color;
import java.awt.Paint;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * More solids for {@code scene3d}: {@code cylinder cone torus plane icosphere capsule ring extrude lathe mesh},
 * the boolean containers {@code union subtract intersect} and the helpers {@code axes grid}. All of them become
 * triangle groups, so they are drawn by both the vector and the raster renderer. y is up; {@code position} is the
 * centre of the solid (for {@code box} and {@code sphere} inside a boolean container it keeps its own meaning).
 */
public abstract class Element3DSolidsBuilder implements NtxElement3DNodeParser, net.thevpc.ntexup.api.extension.NTxNodeBuilder {
    private final String[] ids;

    protected Element3DSolidsBuilder(String... ids) {
        this.ids = ids;
    }

    @Override
    public void build(net.thevpc.ntexup.api.engine.NTxNodeBuilderContext builderContext) {
        // NTxNodeBuilderContext.ids(...) drops its last alias, so the aliases are added one by one
        builderContext.id(ids[0]);
        for (int i = 1; i < ids.length; i++) {
            builderContext.alias(ids[i]);
        }
        builderContext.parseParam().matchesAny().end().renderComponent(c -> {
            // nothing to draw in 2D
        });
    }

    @Override
    public List<String> getId3d() {
        return Arrays.asList(ids);
    }

    // One registered builder per node name: the engine reports the first id of a builder as the node's type, so
    // each solid needs its own. Names that already mean a 2D node (cylinder, grid, union...) carry a 3d suffix.
    public static final class Cylinder extends Element3DSolidsBuilder { public Cylinder() { super("cylinder3d"); } }
    public static final class Cone extends Element3DSolidsBuilder { public Cone() { super("cone", "cone3d"); } }
    public static final class Torus extends Element3DSolidsBuilder { public Torus() { super("torus", "torus3d"); } }
    public static final class Plane extends Element3DSolidsBuilder { public Plane() { super("plane3d"); } }
    public static final class Icosphere extends Element3DSolidsBuilder { public Icosphere() { super("icosphere", "icosphere3d"); } }
    public static final class Capsule extends Element3DSolidsBuilder { public Capsule() { super("capsule", "capsule3d"); } }
    public static final class Ring extends Element3DSolidsBuilder { public Ring() { super("ring3d"); } }
    public static final class Extrude extends Element3DSolidsBuilder { public Extrude() { super("extrude", "extrude3d"); } }
    public static final class Lathe extends Element3DSolidsBuilder { public Lathe() { super("lathe", "lathe3d"); } }
    public static final class MeshImport extends Element3DSolidsBuilder { public MeshImport() { super("mesh", "mesh3d"); } }
    public static final class Union extends Element3DSolidsBuilder { public Union() { super("union3d"); } }
    public static final class Subtract extends Element3DSolidsBuilder { public Subtract() { super("subtract3d"); } }
    public static final class Intersect extends Element3DSolidsBuilder { public Intersect() { super("intersect3d"); } }
    public static final class Axes extends Element3DSolidsBuilder { public Axes() { super("axes", "axes3d"); } }
    public static final class Grid extends Element3DSolidsBuilder { public Grid() { super("grid3d"); } }

    private static String kindOf(NTxNode node) {
        String t = node.type().toLowerCase(Locale.ROOT);
        return t.endsWith("3d") && !t.equals("3d") ? t.substring(0, t.length() - 2) : t;
    }

    @Override
    public NtxElement3D createElement3D(NTxRendererContext ctx, NTxBounds2D b, RealToRelativeMapper mapper, NtxElement3DNodeParserFactory parserFactory) {
        NTxNode node = ctx.node();
        String type = kindOf(node);
        NtxElement3D result;
        switch (type) {
            case "axes" -> {
                double size = scalar(ctx, node, "size", b, 30);
                NTxPoint3D pos = NtxShapes3dUtils.resolvePosition3D(node, NTxPropName.POSITION, ctx, b).orElse(NTxPoint3D.ofZero());
                return NTxElement3DFactory.axis(pos, size);
            }
            case "grid" -> {
                return grid(ctx, node, b);
            }
            default -> {
                TriMesh mesh = mesh(ctx, b, parserFactory, true);
                NtxElement3DGroup g = toGroup(mesh);
                NtxShapes3dUtils.apply3dProps(node, g, ctx, b, true);
                return g;
            }
        }
    }

    // ---------------------------------------------------------------- meshes

    /** Mesh of the current node; {@code top} false means "as a child of a boolean": styled transform is baked in. */
    private TriMesh mesh(NTxRendererContext ctx, NTxBounds2D b, NtxElement3DNodeParserFactory parserFactory, boolean top) {
        NTxNode node = ctx.node();
        String type = kindOf(node);
        NTxPoint3D c = NtxShapes3dUtils.resolvePosition3D(node, NTxPropName.POSITION, ctx, b).orElse(NTxPoint3D.ofZero());
        TriMesh m;
        switch (type) {
            case "cylinder" -> {
                double r = scalar(ctx, node, "radius", b, 10);
                double rt = scalar(ctx, node, "radius-top", b, r);
                m = TriMesh.cylinder(c.x, c.y, c.z, r, rt, scalar(ctx, node, "height", b, 30), segments(ctx, "segments", 48), flag(ctx, "capped", true));
            }
            case "cone" -> m = TriMesh.cone(c.x, c.y, c.z, scalar(ctx, node, "radius", b, 10), scalar(ctx, node, "height", b, 30), segments(ctx, "segments", 48));
            case "torus" -> m = TriMesh.torus(c.x, c.y, c.z, scalar(ctx, node, "radius", b, 20), scalar(ctx, node, "tube", b, 5),
                    segments(ctx, "segments", 48), segments(ctx, "tube-segments", 24));
            case "plane" -> {
                NTxPoint3D size = NtxShapes3dUtils.resolveDistance(node, "size", ctx, b).orElse(new NTxPoint3D(40, 0, 40));
                m = TriMesh.plane(c.x, c.y, c.z, size.x, size.z == 0 ? size.y : size.z, segments(ctx, "divisions", 1));
            }
            case "icosphere" -> m = TriMesh.icosphere(c.x, c.y, c.z, scalar(ctx, node, "radius", b, 15), segments(ctx, "subdivisions", 2));
            case "capsule" -> m = TriMesh.capsule(c.x, c.y, c.z, scalar(ctx, node, "radius", b, 8), scalar(ctx, node, "height", b, 20), segments(ctx, "segments", 32));
            case "ring" -> m = TriMesh.ring(c.x, c.y, c.z, scalar(ctx, node, "inner", b, 8), scalar(ctx, node, "outer", b, 15), segments(ctx, "segments", 64));
            case "extrude" -> {
                // outline: (x, z) pairs; the solid stands on y = position.y
                NElement pe = ctx.computePropertyValue("outline").orNull();
                double u = unit(ctx, b);
                double[][] poly = pairs(ctx, pe);
                for (double[] p : poly) {
                    p[0] = p[0] * u + c.x;
                    p[1] = p[1] * u + c.z;
                }
                m = TriMesh.extrude(poly, c.y, scalar(ctx, node, "depth", b, scalar(ctx, node, "height", b, 10)));
            }
            case "lathe" -> {
                NElement pe = ctx.computePropertyValue("profile").orNull();
                double u = unit(ctx, b);
                double[][] prof = pairs(ctx, pe);
                for (double[] p : prof) {
                    p[0] *= u;
                    p[1] *= u;
                }
                m = TriMesh.lathe(c.x, c.z, Arrays.asList(prof), segments(ctx, "segments", 48));
                m.translate(0, c.y, 0);
            }
            case "mesh" -> m = importMesh(ctx, node, b, c);
            case "union", "subtract", "intersect" -> m = csg(ctx, type, b, parserFactory);
            case "box" -> {
                NTxPoint3D size = NtxShapes3dUtils.resolveDistance(node, "size", ctx, b).orElse(NTxPoint3D.ofOne());
                m = TriMesh.box(c.x + size.x / 2, c.y + size.y / 2, c.z + size.z / 2, size.x, size.y, size.z);
            }
            case "sphere", "uvsphere" -> {
                NTxPoint3D r = NtxShapes3dUtils.resolveDistance(node, "radius", ctx, b).orElse(NTxPoint3D.ofOne());
                m = TriMesh.icosphere(0, 0, 0, 1, 3).scale(r.x, r.y, r.z).translate(c.x, c.y, c.z);
            }
            default -> {
                ctx.log(NMsg.ofC("boolean solids: '%s' cannot take part (use box, sphere, cylinder, cone, torus, icosphere, capsule, extrude, lathe or mesh)", type).asWarning(), ctx.source());
                m = new TriMesh();
            }
        }
        Paint tag = bg(ctx);
        if (tag != null) {
            m.setTag(tag);
        }
        if (!top) {
            NTxMatrix3D t = NtxShapes3dUtils.resolveStyledTransform(ctx, b);
            if (t != null) {
                bake(m, t);
            }
        }
        return m;
    }

    private static void bake(TriMesh m, NTxMatrix3D t) {
        for (double[] tri : m.tris) {
            for (int i = 0; i < 9; i += 3) {
                NTxPoint3D q = t.multiplyPoint(new NTxPoint3D(tri[i], tri[i + 1], tri[i + 2]));
                tri[i] = q.x;
                tri[i + 1] = q.y;
                tri[i + 2] = q.z;
            }
        }
    }

    private TriMesh csg(NTxRendererContext ctx, String op, NTxBounds2D b, NtxElement3DNodeParserFactory parserFactory) {
        List<TriMesh> parts = new ArrayList<>();
        for (NTxNode child : ctx.node().children()) {
            ctx.doWithChild(child, rc -> parts.add(mesh((NTxRendererContext) rc, b, parserFactory, false)));
        }
        if (parts.isEmpty()) {
            return new TriMesh();
        }
        TriMesh acc = parts.get(0);
        try {
            for (int i = 1; i < parts.size(); i++) {
                acc = switch (op) {
                    case "union" -> Csg.union(acc, parts.get(i));
                    case "subtract" -> Csg.subtract(acc, parts.get(i));
                    default -> Csg.intersect(acc, parts.get(i));
                };
            }
        } catch (StackOverflowError e) {
            ctx.log(NMsg.ofC("%s: the operands have too many triangles for a boolean operation", op).asWarning(), ctx.source());
        }
        return acc;
    }

    private TriMesh importMesh(NTxRendererContext ctx, NTxNode node, NTxBounds2D b, NTxPoint3D c) {
        NElement f = ctx.computePropertyValue("file").orNull();
        if (f == null) {
            ctx.log(NMsg.ofC("mesh needs file: \"model.obj\" or \"model.stl\"").asWarning(), ctx.source());
            return new TriMesh();
        }
        try {
            var path = ctx.resolvePath(ctx.evalExpression(f).orElse(f));
            TriMesh m = MeshIO.read(path.readBytes(), path.name());
            double size = scalar(ctx, node, "size", b, 0);
            if (size > 0) {
                m.fit(size);
            }
            double sc = scalar(ctx, node, "scale", b, 1);
            if (sc != 1) {
                m.scale(sc, sc, sc);
            }
            return m.translate(c.x, c.y, c.z);
        } catch (Exception e) {
            ctx.log(NMsg.ofC("mesh: cannot read %s: %s", f, e.getMessage()).asWarning(), ctx.source());
            return new TriMesh();
        }
    }

    // ---------------------------------------------------------------- helpers

    private static NtxElement3DGroup toGroup(TriMesh m) {
        NtxElement3DGroup g = new NtxElement3DGroup();
        for (int i = 0; i < m.size(); i++) {
            double[] t = m.tris.get(i);
            NtxElement3DTriangle tri = new NtxElement3DTriangle(new NTxPoint3D(t[0], t[1], t[2]), new NTxPoint3D(t[3], t[4], t[5]), new NTxPoint3D(t[6], t[7], t[8]), true, false);
            Object tag = m.tags.get(i);
            if (tag instanceof Paint p) {
                tri.setBackgroundPaint(p);
            }
            g.add(tri);
        }
        return g;
    }

    private static Paint bg(NTxRendererContext ctx) {
        return net.thevpc.ntexup.api.eval.NTxValueByType.getPaint(ctx, NTxPropName.BACKGROUND_COLOR, "background", "bg", "color").orNull();
    }

    private static NtxElement3D grid(NTxRendererContext ctx, NTxNode node, NTxBounds2D b) {
        NTxPoint3D c = NtxShapes3dUtils.resolvePosition3D(node, NTxPropName.POSITION, ctx, b).orElse(NTxPoint3D.ofZero());
        NTxPoint3D size = NtxShapes3dUtils.resolveDistance(node, "size", ctx, b).orElse(new NTxPoint3D(40, 0, 40));
        int n = segments(ctx, "divisions", 8);
        NtxElement3DGroup g = new NtxElement3DGroup();
        Color color = net.thevpc.ntexup.api.eval.NTxValueByType.getColor(ctx, "line-color", "color").orElse(new Color(0, 0, 0, 70));
        double w = size.x, d = size.z == 0 ? size.y : size.z;
        for (int i = 0; i <= n; i++) {
            double x = c.x - w / 2 + w * i / n, z = c.z - d / 2 + d * i / n;
            g.add(NTxElement3DFactory.line(new NTxPoint3D(x, c.y, c.z - d / 2), new NTxPoint3D(x, c.y, c.z + d / 2)).setLinePaint(color));
            g.add(NTxElement3DFactory.line(new NTxPoint3D(c.x - w / 2, c.y, z), new NTxPoint3D(c.x + w / 2, c.y, z)).setLinePaint(color));
        }
        return g;
    }

    /** What one unit of a distance written in the scene is worth after the scene's own conversion. */
    private static double unit(NTxRendererContext ctx, NTxBounds2D b) {
        var one = NtxShapes3dUtils.resolveDistance3DAny(NElement.ofDouble(1), ctx, b).orNull();
        return one == null || one.x == 0 ? 1 : one.x;
    }

    private static double scalar(NTxRendererContext ctx, NTxNode node, String name, NTxBounds2D b, double def) {
        if (ctx.computePropertyValue(name).isEmpty()) {
            return def;
        }
        var p = NtxShapes3dUtils.resolveDistance(node, name, ctx, b).orNull();
        if (p != null) {
            return p.x;
        }
        return NTxValue.of(ctx.computePropertyValue(name).orNull()).asDoubleOrNumber().orElse(def);
    }

    private static int segments(NTxRendererContext ctx, String name, int def) {
        return (int) (double) NTxValue.of(ctx.computePropertyValue(name).orNull()).asDoubleOrNumber().orElse((double) def);
    }

    private static boolean flag(NTxRendererContext ctx, String name, boolean def) {
        NElement e = ctx.computePropertyValue(name).orNull();
        return e == null ? def : NTxValue.of(e).asBoolean().orElse(true);
    }

    /** {@code [(x, z), ...]} as pairs. */
    private static double[][] pairs(NTxRendererContext ctx, NElement e) {
        if (e == null) {
            return new double[0][];
        }
        e = ctx.evalExpression(e).orElse(e);
        List<double[]> out = new ArrayList<>();
        if (e.isAnyArray()) {
            for (NElement item : e.asArray().get().children()) {
                List<NElement> xy = item.isAnyTuple() ? item.asTuple().get().params() : item.isAnyArray() ? item.asArray().get().children() : List.of();
                if (xy.size() >= 2) {
                    out.add(new double[]{NTxValue.of(xy.get(0)).asDoubleOrNumber().orElse(0.0), NTxValue.of(xy.get(1)).asDoubleOrNumber().orElse(0.0)});
                }
            }
        }
        return out.toArray(new double[0][]);
    }
}
