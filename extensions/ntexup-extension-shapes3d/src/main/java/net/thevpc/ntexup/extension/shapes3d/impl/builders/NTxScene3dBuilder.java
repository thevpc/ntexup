package net.thevpc.ntexup.extension.shapes3d.impl.builders;

import net.thevpc.ntexup.api.document.elem2d.*;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.eval.NTxResolutionContext;
import net.thevpc.ntexup.api.parser.NTxItemParser;
import net.thevpc.ntexup.api.parser.NTxNodeParser;
import net.thevpc.ntexup.api.util.NTxNumberUtils;
import net.thevpc.ntexup.engine.ext.NTxNodeBuilderContextImpl;
import net.thevpc.ntexup.engine.parser.NTxNodeParserDumb;
import net.thevpc.ntexup.extension.shapes3d.impl.NtxElement3DNodeParser;
import net.thevpc.ntexup.extension.shapes3d.impl.NtxShapes3dUtils;
import net.thevpc.ntexup.extension.shapes3d.impl.RealToRelativeMapper;
import net.thevpc.ntexup.lib.geometry3d.NTxNumberElement3;
import net.thevpc.ntexup.lib.geometry3d.NTxPoint3D;
import net.thevpc.ntexup.lib.geometry3d.NTxVector3D;
import net.thevpc.ntexup.lib.geometry3d.NtxElement3D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.renderer.NTxReveal;
import net.thevpc.ntexup.lib.geometry3d.NTxMatrix3D;
import net.thevpc.ntexup.lib.geometry3d.impl.DefaultNTx3DMesh;
import net.thevpc.ntexup.lib.geometry3d.impl.NTx3DUtils;
import net.thevpc.ntexup.lib.geometry3d.impl.NTxCamera3DImpl;
import net.thevpc.ntexup.lib.geometry3d.impl.NtxGraphics3DImpl;
import net.thevpc.ntexup.lib.geometry3d.impl.composite.*;
import net.thevpc.nuts.elem.*;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.nuts.util.NOptional;

/**
 *
 */
public class NTxScene3dBuilder implements NTxNodeBuilder {
    public NTxScene3dBuilder() {
    }

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext
                .id(NTxNodeType.SCENE3D)
                .parseParam().matchesNamedPair(
                        "camera",
                        "light-orientation",
                        "renderer",
                        "quality",
                        "ambient",
                        "shading",
                        "fov",
                        "light-point",
                        "light-point-intensity",
                        "specular",
                        "shininess",
                        "edges",
                        "spin",
                        "spin-axis",
                        "transform",
                        "rotate",
                        "translate",
                        "scale",
                        "rotate-vector",
                        "rotate-line",
                        "real-size",
                        "real-position"
                ).end()
                .compileNode(this::compileNode)
                .renderComponent((rendererContext) -> render(rendererContext))
        ;
    }

    private static final java.util.Set<String> CONTROL_FLOW = java.util.Set.of(
            "if", "for", "assign", "defaultassign", "expr", "ctrlname", "call", "fragment");

    public void compileNode(NTxNode node, NTxResolutionContext context) {
        NtxElement3DNodeParserFactory parserFactory = new NtxElement3DNodeParserFactory(context.engine());
        NTxResolutionContext newContext = context.pushContext().withItemParser(new NTxItemParser() {
            @Override
            public NOptional<NTxNodeParser> nodeTypeParser(String id) {
                NtxElement3DNodeParser t = parserFactory.resolve(id).orNull();
                if (t != null) {
                    if (t instanceof NTxNodeBuilder) {
                        NTxNodeBuilder h = (NTxNodeBuilder) t;
                        NTxNodeBuilderContextImpl b = new NTxNodeBuilderContextImpl(h, context.engine());
                        h.build(b);
                        b.compile();
                        NTxNodeParser p = b.createParser();
                        if (p != null) {
                            return NOptional.of(p);
                        }
                    }
                    return NOptional.of(new NTxNodeParserDumb(true, id));
                }
                // control flow is not a 3D node: `if`, `for`, assignments and calls are parsed by the
                // enclosing document's parsers, and their children are parsed as 3D nodes again. This
                // is what lets a custom component such as a recursive gasket build a scene.
                if (CONTROL_FLOW.contains(id) && context.itemParser() != null) {
                    return context.itemParser().nodeTypeParser(id);
                }
                return NOptional.ofNamedEmpty(NMsg.ofC("parser for %s", id));
            }
        });
        NTxEngine engine = context.engine();
        engine.defaultCompileNodeProperties(node, newContext);
        engine.defaultCompileNodeChildren(node, newContext);
    }

    public void render(NTxRendererContext rendererContext) {
        NTxNode node = rendererContext.node();
        NTxBounds2D bounds2D = rendererContext.selfBounds2D();
        NTxNumberElement3 realSize = NTx3DUtils.asNumberElement3(NTxValue.of(rendererContext.computePropertyValue("real-size")),rendererContext).orNull();
        NTxNumberElement3 realPosition = NTx3DUtils.asNumberElement3(NTxValue.of(rendererContext.computePropertyValue("real-position")),rendererContext).orNull();
        if (realPosition == null) {
            realPosition = NTxNumberElement3.ofZero();
        }
        if (realSize == null) {
            realSize = NTxNumberElement3.ofOne();
        }

        NTxBounds3D realBounds = NTxBounds3D.ofWidth(
                NTxNumberUtils.toMeter(realPosition.x).orElse(0.0),
                NTxNumberUtils.toMeter(realPosition.y).orElse(0.0),
                NTxNumberUtils.toMeter(realPosition.z).orElse(0.0),
                NTxNumberUtils.toMeter(realSize.x).orElse(1.0),
                NTxNumberUtils.toMeter(realSize.y).orElse(1.0),
                NTxNumberUtils.toMeter(realSize.z).orElse(1.0)
        );
        rendererContext = rendererContext
                .withRealGlobalBounds3D(realBounds)
                .withRealBounds3D(realBounds)
        ;
        NElement c = rendererContext.computePropertyValue("camera").orNull();
        NTxCamera3DImpl camera = null;
        NtxElement3DNodeParserFactory nodeParsersMap = new NtxElement3DNodeParserFactory(rendererContext.engine());
        if (c != null) {
            if (c.isAnyString()) {
                switch (c.asStringValue().get()) {
                    case "isometric": {
                        camera = NTxCamera3DImpl.isometric();
                        break;
                    }
                    case "isometric-z": {
                        camera = NTxCamera3DImpl.isometricZ();
                        break;
                    }
                }
            } else if (c.isAnyObject()) {
                NObjectElement o = c.asObject().get();
                Double azimuth = null;
                Double elevation = null;
                Double distance = null;
                NTxPoint3D position = null;
                NTxPoint3D target = null;
                NTxVector3D upVector = null;
                boolean zUp = false;
                for (NElement child : o.children()) {
                    if (child.isNamedPair()) {
                        NPairElement p = child.asPair().get();
                        switch (p.asStringValue().get()) {
                            case "azimuth": {
                                azimuth = p.value().asDoubleValue().get();
                                break;
                            }
                            case "elevation": {
                                elevation = p.value().asDoubleValue().get();
                                break;
                            }
                            case "distance": {
                                NOptional<Double> t = NtxShapes3dUtils.resolveDistanceZAny(p.value(), rendererContext, bounds2D);
                                if (t.isPresent()) {
                                    distance = t.get();
                                }
                                break;
                            }
                            case "position": {
                                NOptional<NTxPoint3D> t = NtxShapes3dUtils.resolvePosition3DAny(p.value(), rendererContext, bounds2D);
                                if (t.isPresent()) {
                                    position = t.get();
                                }
                                break;
                            }
                            case "target": {
                                NOptional<NTxPoint3D> t = NtxShapes3dUtils.resolvePosition3DAny(p.value(), rendererContext, bounds2D);
                                if (t.isPresent()) {
                                    target = t.get();
                                }
                                break;
                            }
                            case "up": {
                                if (p.value().isAnyString()) {
                                    String u = p.value().asStringValue().get().trim().toLowerCase();
                                    if ("z".equals(u)) {
                                        zUp = true;
                                        upVector = new NTxVector3D(0, 0, 1);
                                    } else if ("y".equals(u)) {
                                        upVector = new NTxVector3D(0, 1, 0);
                                    } else if ("x".equals(u)) {
                                        upVector = new NTxVector3D(1, 0, 0);
                                    }
                                }
                                break;
                            }
                        }
                    }
                }
                if (azimuth != null || elevation != null || distance != null || zUp) {
                    if (zUp) {
                        camera = NTxCamera3DImpl.fromSphericalZ(azimuth == null ? -60 : azimuth, elevation == null ? 35.264 : elevation, distance == null ? 1000 : distance);
                    } else {
                        camera = NTxCamera3DImpl.fromSpherical(azimuth == null ? -45 : azimuth, elevation == null ? 35.264 : elevation, distance == null ? 1000 : distance, upVector);
                    }
                } else if (position != null || target != null) {
                    camera = new NTxCamera3DImpl(position == null ? new NTxPoint3D(0, 0, 1000) : position, target == null ? NTxPoint3D.ofZero() : target);
                    if (upVector != null) {
                        camera.setUp(upVector);
                    }
                }
            }
        }
        if (camera == null) {
            camera = NTxCamera3DImpl.isometric();
        }
        NtxElement3DGroup g = new NtxElement3DGroup();
        for (NTxNode child : node.children()) {
            rendererContext.doWithChild(child, rc -> {
                NtxElement3D cc = toNtxElement3D((NTxRendererContext) rc, bounds2D,
                        //fix me later!!
                        // should transform from real to relative (tow view) position
                        x -> x,
                        nodeParsersMap
                );
                if (cc != null) {
                    g.add(cc);
                }
            });
        }
        NTxMatrix3D sceneTransform = NtxShapes3dUtils.resolveStyledTransform(rendererContext, bounds2D);
        double spin = NTxValue.of(rendererContext.computePropertyValue("spin").orNull()).asDoubleOrNumber().orElse(0.0);
        if (spin != 0 && rendererContext.isAnimate() && NTxReveal.motion(rendererContext) == NTxReveal.Motion.FULL) {
            // degrees per second around the vertical axis (or spin-axis), turning the centred scene
            double angle = Math.toRadians(spin * rendererContext.pageElapsedSeconds());
            String axis = NTxValue.of(rendererContext.computePropertyValue("spin-axis").orNull()).asStringOrName().orElse("y").toLowerCase();
            NTxMatrix3D rot = switch (axis) {
                case "x" -> NTxMatrix3D.identity().rotateX(angle);
                case "z" -> NTxMatrix3D.identity().rotateZ(angle);
                default -> NTxMatrix3D.identity().rotateY(angle);
            };
            sceneTransform = rot.multiply(sceneTransform);
            rendererContext.requestAnimationFrame(true);
        }
        g.setTransform(sceneTransform);
        NtxGraphics3DImpl g3 = new NtxGraphics3DImpl(rendererContext.graphics(), rendererContext);
        g3.setMesh(new DefaultNTx3DMesh().configureScene(node, rendererContext));
        g3.setCamera(camera);
        double originX = bounds2D.centerX() != null ? bounds2D.centerX() : bounds2D.minX();
        double originY = bounds2D.centerY() != null ? bounds2D.centerY() : bounds2D.minY();
        if (bounds2D != null && bounds2D.minX() != null && bounds2D.minY() != null
                && bounds2D.maxX() != null && bounds2D.maxY() != null) {
            g3.setViewportSize(bounds2D.maxX() - bounds2D.minX(), bounds2D.maxY() - bounds2D.minY());
        }
        configureRaster(rendererContext, g3, bounds2D);
        g3.draw3D(g, new NTxPoint2D(originX, originY));
    }

    /** {@code renderer: raster} and its options: quality, ambient, shading, fov, light-orientation, light-point, specular, shininess. */
    private void configureRaster(NTxRendererContext ctx, NtxGraphics3DImpl g3, NTxBounds2D bounds2D) {
        String renderer = NTxValue.of(ctx.computePropertyValue("renderer").orNull()).asStringOrName().orElse("vector");
        if (!"raster".equalsIgnoreCase(renderer)) {
            return;
        }
        NElement q = ctx.computePropertyValue("quality").orNull();
        int quality = 2;
        if (q != null) {
            String qs = NTxValue.of(q).asStringOrName().orNull();
            if ("draft".equalsIgnoreCase(qs)) {
                quality = 1;
            } else if ("high".equalsIgnoreCase(qs)) {
                quality = 3;
            } else if (!"normal".equalsIgnoreCase(qs)) {
                quality = (int) (double) NTxValue.of(q).asDoubleOrNumber().orElse(2.0);
            }
        }
        double ambient = NTxValue.of(ctx.computePropertyValue("ambient").orNull()).asDoubleOrNumber().orElse(0.42);
        boolean edges = NTxValue.of(ctx.computePropertyValue("edges").orNull()).asBoolean().orElse(NTxValue.of(ctx.computePropertyValue("draw-contour").orNull()).asBoolean().orElse(false));
        boolean smooth = "smooth".equalsIgnoreCase(NTxValue.of(ctx.computePropertyValue("shading").orNull()).asStringOrName().orElse("flat"));
        double fov = NTxValue.of(ctx.computePropertyValue("fov").orNull()).asDoubleOrNumber().orElse(0.0);
        NTxVector3D lightWorld = null;
        NElement lo = ctx.computePropertyValue("light-orientation").orNull();
        if (lo != null) {
            NTxNumberElement3 v = NTx3DUtils.asNumberElement3(NTxValue.of(lo), ctx).orNull();
            if (v != null) {
                lightWorld = new NTxVector3D(num(v.x), num(v.y), num(v.z));
            }
        }
        NTxPoint3D pointLight = null;
        NElement lp = ctx.computePropertyValue("light-point").orNull();
        if (lp != null) {
            // a position like any other in the scene, so it is converted with the same units as the solids
            pointLight = NtxShapes3dUtils.resolvePosition3DAny(NTxValue.of(lp), ctx, bounds2D).orNull();
        }
        double pointIntensity = NTxValue.of(ctx.computePropertyValue("light-point-intensity").orNull()).asDoubleOrNumber().orElse(0.6);
        double specular = NTxValue.of(ctx.computePropertyValue("specular").orNull()).asDoubleOrNumber().orElse(0.25);
        double shininess = NTxValue.of(ctx.computePropertyValue("shininess").orNull()).asDoubleOrNumber().orElse(32.0);
        g3.setRaster(true).configureRaster(quality, ambient, smooth, fov, lightWorld, pointLight, pointIntensity, specular, shininess, edges);
    }

    private static double num(NElement e) {
        return NTxValue.of(e).asDoubleOrNumber().orElse(0.0);
    }

    private NtxElement3D toNtxElement3D(NTxRendererContext rendererContext, NTxBounds2D b, RealToRelativeMapper mapper, NtxElement3DNodeParserFactory parserFactory) {
        NtxElement3DNodeParser p = parserFactory.resolve(rendererContext.node().type()).orNull();
        if (p == null) {
            // not a 3D element: a custom component (its expanded body is the children) or a control
            // block. It is transparent: whatever 3D elements it holds are drawn in its place.
            if (rendererContext.node().children().isEmpty()) {
                return null;
            }
            NtxElement3DGroup group = new NtxElement3DGroup();
            for (NTxNode child : rendererContext.node().children()) {
                rendererContext.doWithChild(child, rc -> {
                    NtxElement3D inner = toNtxElement3D((NTxRendererContext) rc, b, mapper, parserFactory);
                    if (inner != null) {
                        group.add(inner);
                    }
                });
            }
            return group;
        }
        return p.createElement3D(rendererContext, b, mapper, parserFactory);
    }


}
