package net.thevpc.ntexup.extension.shapes3d.impl;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.elem2d.NTxBounds3D;
import net.thevpc.ntexup.api.document.elem2d.NTxPoint2D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.style.NTxProp;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.eval.NTxValueByType;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.util.NTxNumberUtils;
import net.thevpc.ntexup.api.util.NTxUtils;
import net.thevpc.ntexup.lib.geometry3d.*;
import net.thevpc.ntexup.lib.geometry3d.impl.NTx3DUtils;
import net.thevpc.ntexup.lib.geometry3d.impl.composite.NtxFaceImpl;
import net.thevpc.nuts.elem.*;
import net.thevpc.nuts.util.NOptional;
import net.thevpc.nuts.util.NStringUtils;
import net.thevpc.nuts.util.NUtils;

import java.awt.*;
import java.util.Arrays;
import java.util.List;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.stream.Collectors;

public class NtxShapes3dUtils {

    public static NTxPoint2D convertPosition2D(NTxNumberElement2 n, NTxBounds2D bounds2D, NTxBounds2D page, NTxBounds3D real3D) {
        NTxNumberElement3 t = new NTxNumberElement3(n.x, n.y, (NNumberElement) NElement.ofDouble(0.0));
        NTxPoint3D v = convertPosition3D(t, bounds2D, page, real3D);
        return new NTxPoint2D(v.x, v.y);
    }

    public static NTxPoint3D convertPosition3D(NTxNumberElement3 pos, NTxBounds2D bounds, NTxBounds2D page, NTxBounds3D real3D) {
        if (pos == null) return new NTxPoint3D(0, 0, 0);

        double centerX = real3D != null ? real3D.minX() + real3D.widthX() / 2.0 : 0.0;
        double centerY = real3D != null ? real3D.minY() + real3D.widthY() / 2.0 : 0.0;
        double centerZ = real3D != null ? real3D.minZ() + real3D.widthZ() / 2.0 : 0.0;

        double spanX = real3D != null && real3D.widthX() > 0 ? real3D.widthX() : 1.0;
        double spanY = real3D != null && real3D.widthY() > 0 ? real3D.widthY() : 1.0;
        double spanZ = real3D != null && real3D.widthZ() > 0 ? real3D.widthZ() : 1.0;

        double maxSpan = 1.0;
        if (real3D != null) {
            maxSpan = Math.max(real3D.widthX(), Math.max(real3D.widthY(), real3D.widthZ()));
            if (maxSpan <= 0) {
                maxSpan = 1.0;
            }
        }
        double ref2D = Math.min(bounds.widthX(), bounds.widthY()) * 0.75;
        if (ref2D <= 0) {
            ref2D = Math.max(bounds.widthX(), bounds.widthY());
        }
        if (ref2D <= 0) {
            ref2D = 300.0;
        }

        double sceneSpanX = (spanX / maxSpan) * ref2D;
        double sceneSpanY = (spanY / maxSpan) * ref2D;
        double sceneSpanZ = (spanZ / maxSpan) * ref2D;

        double nx = normalizePos(pos.x, centerX, maxSpan, ref2D, bounds.widthX(), sceneSpanX);
        double ny = normalizePos(pos.y, centerY, maxSpan, ref2D, bounds.widthY(), sceneSpanY);
        double nz = normalizePos(pos.z, centerZ, maxSpan, ref2D, ref2D, sceneSpanZ);

        return new NTxPoint3D(nx, ny, nz);
    }

    public static NTxPoint3D convertDistance3D(NTxNumberElement3 dist, NTxBounds2D bounds, NTxBounds2D page, NTxBounds3D real3D) {
        if (dist == null) return new NTxPoint3D(0, 0, 0);

        double spanX = real3D != null && real3D.widthX() > 0 ? real3D.widthX() : 1.0;
        double spanY = real3D != null && real3D.widthY() > 0 ? real3D.widthY() : 1.0;
        double spanZ = real3D != null && real3D.widthZ() > 0 ? real3D.widthZ() : 1.0;

        double maxSpan = 1.0;
        if (real3D != null) {
            maxSpan = Math.max(real3D.widthX(), Math.max(real3D.widthY(), real3D.widthZ()));
            if (maxSpan <= 0) {
                maxSpan = 1.0;
            }
        }
        double ref2D = Math.min(bounds.widthX(), bounds.widthY()) * 0.75;
        if (ref2D <= 0) {
            ref2D = Math.max(bounds.widthX(), bounds.widthY());
        }
        if (ref2D <= 0) {
            ref2D = 300.0;
        }

        double sceneSpanX = (spanX / maxSpan) * ref2D;
        double sceneSpanY = (spanY / maxSpan) * ref2D;
        double sceneSpanZ = (spanZ / maxSpan) * ref2D;

        double nx = normalizeDist(dist.x, maxSpan, ref2D, bounds.widthX(), sceneSpanX);
        double ny = normalizeDist(dist.y, maxSpan, ref2D, bounds.widthY(), sceneSpanY);
        double nz = normalizeDist(dist.z, maxSpan, ref2D, ref2D, sceneSpanZ);

        return new NTxPoint3D(nx, ny, nz);
    }

    /**
     * POSITION Logic: Physical coordinates are centered around (centerX, centerY, centerZ)
     * and scaled uniformly by ref2D / maxSpan.
     */
    private static double normalizePos(NNumberElement el, double centerPhy, double maxSpanPhy, double ref2D, double local2D, double page2D) {
        if (el == null) return 0.0;
        String s = NStringUtils.strip(el.numberSuffix()).toLowerCase();
        double val = el.asDoubleValue().orElse(0.0);

        if (s.equals("%p")) return ((val - 50.0) / 100.0) * page2D;
        if (s.equals("%")) return ((val - 50.0) / 100.0) * local2D;

        // Physical Unit Position: (meters - centerPhy) / maxSpanPhy * ref2D
        NOptional<Double> meterOpt = NTxNumberUtils.toMeter(el);
        if (meterOpt.isPresent() || s.isEmpty()) {
            double meters = meterOpt.orElse(val == 0.0 ? 0.0 : ((val - 50.0) / 100.0 * maxSpanPhy + centerPhy));
            return ((meters - centerPhy) / maxSpanPhy) * ref2D;
        }
        return ((val - 50.0) / 100.0) * local2D;
    }

    /**
     * DISTANCE Logic: Pure magnitude ratio scaled uniformly by ref2D / maxSpan.
     */
    private static double normalizeDist(NNumberElement el, double maxSpanPhy, double ref2D, double local2D, double page2D) {
        if (el == null) return 0.0;
        String s = NStringUtils.strip(el.numberSuffix()).toLowerCase();
        double val = el.asDoubleValue().orElse(0.0);

        if (s.equals("%p")) return (val / 100.0) * page2D;
        if (s.equals("%")) return (val / 100.0) * local2D;

        // Physical Unit Distance: Pure magnitude ratio
        NOptional<Double> meterOpt = NTxNumberUtils.toMeter(el);
        if (meterOpt.isPresent() || s.isEmpty()) {
            double meters = meterOpt.orElse(val == 0.0 ? 0.0 : (val / 100.0 * maxSpanPhy));
            return (meters / maxSpanPhy) * ref2D;
        }
        return (val / 100.0) * local2D;
    }


    public static NElement nodeToElement(NTxNode node) {
        NObjectElementBuilder b = NElement.ofObjectBuilder()
                .name(node.getName());
        for (NTxProp property : node.getProperties()) {
            b.addParam(property.getName(), property.getValue());
        }
        for (NTxNode child : node.children()) {
            b.add(nodeToElement(child));
        }
        return b.build();
    }

    public static NtxFace resolveFace(NElement element, NTxRendererContext rendererContext) {
        if (element == null) {
            return null;
        }
        if (rendererContext != null) {
            element = rendererContext.evalExpression(element).orElse(element);
        }
        NOptional<Paint> directPaint = NTxValue.of(element).asPaint();
        if (directPaint.isPresent()) {
            NtxFaceImpl f = new NtxFaceImpl();
            f.setBackground(directPaint.get());
            f.setVisible(true);
            f.setFillBackground(true);
            f.setDrawContour(true);
            return f;
        }
        if (!element.isAnyObject()) {
            return null;
        }
        boolean visible = true;
        boolean fillBackground = true;
        boolean drawContour = true;
        Paint background = null;
        Paint lineColor = null;
        Stroke stroke = null;
        boolean any = false;
        if (element.isAnyObject()) {
            NObjectElement o = element.asObject().get();
            for (NElement c : o) {
                if (c.isNamed("visible")) {
                    visible = true;
                    any = true;
                } else if (c.isNamedPair()) {
                    NPairElement p = c.asPair().get();
                    NElement k = p.key();
                    NElement v = p.value();
                    if (rendererContext != null) {
                        v = rendererContext.evalExpression(v).orElse(v);
                    }
                    switch (NTxUtils.uid(k.asStringValue().get())) {
                        case "visible": {
                            visible = NTxValue.of(v).asBoolean().orElse(true);
                            any = true;
                            break;
                        }
                        case NTxPropName.FILL_BACKGROUND: {
                            fillBackground = NTxValue.of(v).asBoolean().orElse(true);
                            any = true;
                            break;
                        }
                        case NTxPropName.DRAW_CONTOUR: {
                            drawContour = NTxValue.of(v).asBoolean().orElse(true);
                            any = true;
                            break;
                        }
                        case NTxPropName.BACKGROUND_COLOR:
                        case "background":
                        case "color":
                        case "fill":
                        case "bg": {
                            background = NTxValue.of(v).asPaint().orNull();
                            any = true;
                            break;
                        }
                        case NTxPropName.LINE_COLOR: {
                            lineColor = NTxValue.of(v).asPaint().orNull();
                            any = true;
                            break;
                        }
                        case "stroke": {
                            stroke = rendererContext.graphics().createStroke(v);
                            any = true;
                            break;
                        }
                    }
                }
            }
        }
        if (any) {
            NtxFaceImpl f = new NtxFaceImpl();
            f.setBackground(background);
            f.setVisible(visible);
            f.setDrawContour(drawContour);
            f.setStroke(stroke);
            f.setFillBackground(fillBackground);
            f.setLineColor(lineColor);
            return f;
        }
        return null;
    }

//    public static NTxPoint3D resolvePoint(NTxNode node, String relativeName, String realName, Supplier<NTxPoint3D> def, NTxBounds2D b, RealToRelativeMapper mapper) {
//        if (node.getPropertyValue(realName).isPresent()) {
//            return NTx3DUtils.convertPoint(NTx3DUtils.asPoint3D(node, realName).orElseGet(def), b);
//        }
//        return NTx3DUtils.convertPoint(NTx3DUtils.asPoint3D(node, relativeName).orElseGet(def), b);
//    }

    public static NTxPoint3D[][] resolvePointMatrix(NTxNode node, String relativeName, String realName, NTxBounds2D b, RealToRelativeMapper mapper) {
        if (node.getPropertyValue(realName).isPresent()) {
            NElement nElement = node.getPropertyValue(realName).get();
            if (nElement.isAnyArray()) {
                List<NTxPoint3D[]> collected = nElement.asArray().get()
                        .stream().map(x ->
                                Arrays.stream(NTx3DUtils.asPoint3DArray(NTxValue.of(x)).orElse(new NTxPoint3D[0])).map(mapper::mapPoint).map(y -> NTx3DUtils.convertPoint(y, b)).toArray(NTxPoint3D[]::new)
                        )
                        .collect(Collectors.toList());
                return collected.toArray(new NTxPoint3D[collected.size()][]);
            }
            return new NTxPoint3D[0][];
        }
        if (node.getPropertyValue(relativeName).isPresent()) {
            NElement nElement = node.getPropertyValue(relativeName).get();
            if (nElement.isAnyArray()) {
                List<NTxPoint3D[]> collected = nElement.asArray().get()
                        .stream().map(x ->
                                Arrays.stream(NTx3DUtils.asPoint3DArray(NTxValue.of(x)).orElse(new NTxPoint3D[0])).map(mapper::mapPoint).map(y -> NTx3DUtils.convertPoint(y, b)).toArray(NTxPoint3D[]::new)
                        )
                        .collect(Collectors.toList());
                return collected.toArray(new NTxPoint3D[collected.size()][]);
            }
            return new NTxPoint3D[0][];
        }
        return new NTxPoint3D[0][];
    }


    public static NOptional<Double> resolveZDistance(NTxNode node, String name, NTxRendererContext rendererContext, NTxBounds2D bounds2D) {
        NTxValue p = NTxValue.of(rendererContext.computePropertyValue(name));
        NNumberElement n = NTx3DUtils.asNumberElement(p,rendererContext).orNull();
        if (n == null) {
            return NOptional.ofNamedEmpty("height");
        }
        NTxNumberElement3 e = new NTxNumberElement3((NNumberElement) NElement.ofDouble(0.0), (NNumberElement) NElement.ofDouble(0.0), n);
        return NOptional.of(convertDistance3D(e, bounds2D, rendererContext.globalBounds2D(), rendererContext.realGlobalBounds3D()))
                .map(x -> x.z);
    }

    public static NOptional<NTxPoint3D> resolvePosition3DAny(Object any, NTxRendererContext rendererContext, NTxBounds2D bounds2D) {
        NTxNumberElement3 n = NTx3DUtils.asNumberElement3(NTxValue.of(any),rendererContext).orNull();
        if (n != null) {
            return NOptional.of(NtxShapes3dUtils.convertPosition3D(n, bounds2D, rendererContext.globalBounds2D(), rendererContext.realGlobalBounds3D()));
        }
        return NOptional.ofNamedEmpty("position");
    }

    public static NOptional<NTxPoint3D> resolveDistance3DAny(Object any, NTxRendererContext rendererContext, NTxBounds2D bounds2D) {
        NTxNumberElement3 n = NTx3DUtils.asNumberElement3(NTxValue.of(any),rendererContext).orNull();
        if (n != null) {
            return NOptional.of(NtxShapes3dUtils.convertDistance3D(n, bounds2D, rendererContext.globalBounds2D(), rendererContext.realGlobalBounds3D()));
        }
        return NOptional.ofNamedEmpty("distance");
    }

    public static NOptional<Double> resolveDistanceZAny(Object any, NTxRendererContext rendererContext, NTxBounds2D bounds2D) {
        NNumberElement n = NTx3DUtils.asNumberElement(NTxValue.of(any),rendererContext).orNull();
        if (n != null) {
            NTxNumberElement3 e=new NTxNumberElement3((NNumberElement) NElement.ofDouble(0),(NNumberElement) NElement.ofDouble(0),n);
            NTxPoint3D r = NtxShapes3dUtils.convertDistance3D(e, bounds2D, rendererContext.globalBounds2D(), rendererContext.realGlobalBounds3D());
            return NOptional.of(r.z);
        }
        return NOptional.ofNamedEmpty("distance");
    }

    public static NOptional<NTxPoint3D> resolvePosition3D(NTxNode node, String name, NTxRendererContext rendererContext, NTxBounds2D bounds2D) {
        NTxValue p = NTxValue.ofProp(node, name);
        NTxNumberElement3 n = NTx3DUtils.asNumberElement3(p,rendererContext).orNull();
        if (n == null) {
            return NOptional.ofNamedEmpty("position");
        }
        return NOptional.of(convertPosition3D(n, bounds2D, rendererContext.globalBounds2D(), rendererContext.realGlobalBounds3D()));
    }

    public static NOptional<NTxPoint3D> resolveDistance(NTxNode node, String name, NTxRendererContext rendererContext, NTxBounds2D bounds2D) {
        NTxValue p = NTxValue.ofProp(node, name);
        NTxNumberElement3 n = NTx3DUtils.asNumberElement3(p,rendererContext).orNull();
        if (n == null) {
            return NOptional.ofNamedEmpty("distance");
        }
        return NOptional.of(convertDistance3D(n, bounds2D, rendererContext.globalBounds2D(), rendererContext.realGlobalBounds3D()));
    }

    public static NOptional<NTxPoint3D[]> resolvePositions3D(NTxNode node, String name, NTxRendererContext rendererContext, NTxBounds2D bounds2D) {
        NTxValue p = NTxValue.ofProp(node, name);
        NTxNumberElement3[] n = NTx3DUtils.asElementNumber3Array(p,rendererContext).orNull();
        if (n == null) {
            return NOptional.ofNamedEmpty("positions");
        }
        NTxPoint3D[] r = new NTxPoint3D[n.length];
        for (int i = 0; i < n.length; i++) {
            r[i] = convertPosition3D(n[i], bounds2D, rendererContext.globalBounds2D(), rendererContext.realGlobalBounds3D());
        }
        return NOptional.of(r);
    }

    public static NOptional<NTxPoint2D[]> resolvePositions2D(NTxNode node, String name, NTxRendererContext rendererContext, NTxBounds2D bounds2D) {
        NTxValue p = NTxValue.ofProp(node, name);
        NTxNumberElement2[] n = NTx3DUtils.asElementNumber2Array(p,rendererContext).orNull();
        if (n == null) {
            return NOptional.ofNamedEmpty("positions");
        }
        NTxPoint2D[] r = new NTxPoint2D[n.length];
        for (int i = 0; i < n.length; i++) {
            r[i] = convertPosition2D(n[i], bounds2D, rendererContext.globalBounds2D(), rendererContext.realGlobalBounds3D());
        }
        return NOptional.of(r);
    }

    public static NOptional<NTxPoint2D[][]> resolvePositionsArray2D(NTxNode node, String name, NTxRendererContext rendererContext, NTxBounds2D bounds2D) {
        NTxValue p = NTxValue.ofProp(node, name);
        NTxNumberElement2[][] n = NTx3DUtils.asElementNumber2Array2(p).orNull();
        if (n == null) {
            return NOptional.ofNamedEmpty("positions");
        }
        NTxPoint2D[][] r = new NTxPoint2D[n.length][];
        for (int i = 0; i < n.length; i++) {
            NTxPoint2D[] r2 = new NTxPoint2D[n[i].length];
            for (int j = 0; j < n.length; j++) {
                r2[j]=convertPosition2D(n[i][j], bounds2D, rendererContext.globalBounds2D(), rendererContext.realGlobalBounds3D());
            }
            r[i] = r2;
        }
        return NOptional.of(r);
    }

    public static NOptional<NTxPoint3D[]> resolvePositions3D(NTxNumberElement3[] n, NTxRendererContext rendererContext, NTxBounds2D bounds2D) {
        if (n == null) {
            return NOptional.ofNamedEmpty("positions");
        }
        NTxPoint3D[] r = new NTxPoint3D[n.length];
        for (int i = 0; i < n.length; i++) {
            r[i] = convertPosition3D(n[i], bounds2D, rendererContext.globalBounds2D(), rendererContext.realGlobalBounds3D());
        }
        return NOptional.of(r);
    }

    public static NTxPoint3D[] resolvePoints(NTxNode node, String relativeName, String realName, Supplier<NTxPoint3D[]> def, NTxBounds2D b, RealToRelativeMapper mapper) {
        if (node.getPropertyValue(realName).isPresent()) {
            return Arrays.stream(NTx3DUtils.asPoint3DArray(node, realName).orElseGet(def)).map(mapper::mapPoint).map(x -> NTx3DUtils.convertPoint(x, b)).toArray(NTxPoint3D[]::new);
        }
        return Arrays.stream(NTx3DUtils.asPoint3DArray(node, relativeName).orElseGet(def)).map(x -> NTx3DUtils.convertPoint(x, b)).toArray(NTxPoint3D[]::new);
    }

    public static void apply3dProps(NTxNode node, NtxElement3D g, NTxRendererContext rendererContext, NTxBounds2D b, boolean hasSurface) {
        g.setLineStroke(rendererContext.graphics().createStroke(
                NUtils.firstNonNullLazy(
                        NTxValueByType.getElement(rendererContext, "line-stroke").orNull(),
                        () -> NTxValueByType.getElement(rendererContext, "stroke").orNull()
                )
        ));
        g.setContourStroke(rendererContext.graphics().createStroke(
                NUtils.firstNonNullLazy(
                        NTxValueByType.getElement(rendererContext, "contour-stroke").orNull(),
                        () -> NTxValueByType.getElement(rendererContext, "stroke").orNull()
                )
        ));
        g.setForegroundPaint(NTxValueByType.getPaint(rendererContext, NTxPropName.FOREGROUND_COLOR, "foreground", "color", "fg").orElse(null));
        g.setBackgroundPaint(NTxValueByType.getPaint(rendererContext, NTxPropName.BACKGROUND_COLOR, "background", "bg", "color").orNull());
        g.setContourPaint(NTxValueByType.getPaint(rendererContext, "contour-color", "color").orElse(null));
        g.setLinePaint(NTxValueByType.getPaint(rendererContext, "line-color", "color").orElse(null));

        Double _maxEdge = NTxValueByType.getDouble(rendererContext, "mesh-precision").orNull();
        Boolean _showMesh = NTxValueByType.getBoolean(rendererContext, "mesh-visible").orNull();

        g.setMeshVisible(_showMesh);
        g.setMeshPrecision(_maxEdge);
        Double _opacity = NTxValueByType.getDouble(rendererContext, "opacity", "alpha").orNull();
        if (_opacity != null) {
            float alpha = (float) (_opacity > 1.0 ? _opacity / 100.0 : _opacity);
            alpha = Math.max(0f, Math.min(1f, alpha));
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, alpha));
        }
        Boolean _visible = NTxValueByType.getBoolean(rendererContext, "visible").orNull();
        if (Boolean.FALSE.equals(_visible)) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0f));
        }
        Boolean _hidden = NTxValueByType.getBoolean(rendererContext, "hidden", "disabled").orNull();
        if (Boolean.TRUE.equals(_hidden)) {
            g.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 0f));
        }
        g.setTransform(resolveStyledTransform(rendererContext, b));
    }

    public static NTxMatrix3D resolveTransform(NTxNode node, NTxBounds2D bounds) {
        return buildTransform(name -> NTxValue.ofProp(node, name), bounds);
    }

    public static NTxMatrix3D resolveStyledTransform(NTxRendererContext ctx, NTxBounds2D bounds) {
        return buildTransform(name -> NTxValue.of(ctx.computePropertyValue(name)), bounds);
    }

    private static NTxMatrix3D buildTransform(Function<String, NTxValue> property, NTxBounds2D bounds) {
        NTxPoint3D rotate = NTx3DUtils.asPoint3D(property.apply("rotate")).orElse(NTxPoint3D.ofZero());
        NObjectElement rotateVector = property.apply("rotate-vector").asElement().flatMap(x -> x.asObject()).orElse(null);
        NObjectElement rotateLine = property.apply("rotate-line").asElement().flatMap(x -> x.asObject()).orElse(null);
        NTxMatrix3D m = NTxMatrix3D.identity();
        m = m.rotate(Math.toRadians(rotate.getX()), Math.toRadians(rotate.getY()), Math.toRadians(rotate.getZ()));
        if (rotateVector != null) {
            NTxPoint3D vector = NTx3DUtils.asPoint3D(NTxValue.of(rotateVector.get("vector"))).orElse(null);
            double angle = NTxValue.of(rotateVector.get("angle")).asDouble().orElse(0.0);
            if (vector != null && angle != 0) {
                m = m.rotateVector(
                        vector,
                        Math.toRadians(angle)

                );
            }
        }
        if (rotateLine != null) {
            NTxPoint3D a = NTx3DUtils.asPoint3D(NTxValue.of(rotateLine.get("from"))).orElse(null);
            NTxPoint3D b = NTx3DUtils.asPoint3D(NTxValue.of(rotateLine.get("to"))).orElse(null);
            double angle = NTxValue.of(rotateLine.get("angle")).asDouble().orElse(0.0);
            if (a != null && b != null && angle != 0) {
                m = m.rotateLine(
                        a,
                        b,
                        Math.toRadians(angle)
                );
            }
        }
        //TODO
        NObjectElement transform = property.apply("transform").asElement().flatMap(x -> x.toObject()).orElse(null);
        if (transform != null) {
            m = applyTransform(m, transform, bounds);
        }

        NTxPoint3D scale = NTx3DUtils.asPoint3D(property.apply("scale")).orElse(new NTxPoint3D(1, 1, 1));
        NTxPoint3D translate = NTx3DUtils.asPoint3D(property.apply("translate")).orElse(NTxPoint3D.ofZero());

        m = m.translate(translate.getX(), translate.getY(), translate.getZ());
        m = m.scale(scale.getX(), scale.getY(), scale.getZ());
        return m;
    }

    public static NTxMatrix3D applyTransform(NTxMatrix3D m, NElement e, NTxBounds2D bounds) {
        if (e.isNamedPair()) {
            NPairElement np = e.asNamedPair().get();
            NElement value = np.value();
            return applyTransform(m, np.key().asStringValue().get(), value.toObject().get().children().toArray(new NElement[0]), bounds);
        }
        if (e.isAnyObject()) {
            NObjectElement np = e.asObject().get();
            if (e.isNamed()) {
                String name = np.name().orElse(null);
                if (name != null) {
                    return applyTransform(m, name, np.children().toArray(new NElement[0]), bounds);
                }
            } else {
                for (NElement o : np.children()) {
                    m = applyTransform(m, o, bounds);
                }
                return m;
            }
        }
        if (e.isAnyArray()) {
            NArrayElement np = e.asArray().get();
            if (e.isNamed()) {
                String name = np.name().orElse(null);
                if (name != null) {
                    return applyTransform(m, name, np.children().toArray(new NElement[0]), bounds);
                }
            } else {
                for (NElement o : np.children()) {
                    m = applyTransform(m, o, bounds);
                }
                return m;
            }
        }
        if (e.isAnyTuple()) {
            NTupleElement np = e.asTuple().get();
            if (e.isNamed()) {
                String name = np.name().orElse(null);
                if (name != null) {
                    return applyTransform(m, name, np.children().toArray(new NElement[0]), bounds);
                }
            } else {
                for (NElement o : np.children()) {
                    m = applyTransform(m, o, bounds);
                }
                return m;
            }
        }
        return m;
    }

    public static NTxMatrix3D applyTransform(NTxMatrix3D m, String name, NElement[] args, NTxBounds2D b) {
        switch (NTxUtils.uid(name)) {
            case "translate": {
                NTxPoint3D _dist = null;
                if (args.length == 3
                        && NTxValue.of(args[0]).asDouble().isPresent()
                        && NTxValue.of(args[1]).asDouble().isPresent()
                        && NTxValue.of(args[2]).asDouble().isPresent()
                ) {
                    _dist = new NTxPoint3D(NTxValue.of(args[0]).asDouble().get(),
                            NTxValue.of(args[1]).asDouble().get(),
                            NTxValue.of(args[2]).asDouble().get());
                } else if (args.length == 1
                        && NTxValue.of(args[0]).asDouble().isPresent()
                ) {
                    _dist = new NTxPoint3D(NTxValue.of(args[0]).asDouble().get(),
                            NTxValue.of(args[0]).asDouble().get(),
                            NTxValue.of(args[0]).asDouble().get());
                } else {
                    for (NElement arg : args) {
                        NTxValue u = NTxValue.of(arg);
                        NTxPoint3D pn = NTx3DUtils.asPoint3D(u).orNull();
                        if (pn != null) {
                            _dist = pn;
                            break;
                        }
                    }
                }
                if (_dist != null) {
                    _dist = NTx3DUtils.convertPoint(_dist, b);
                    return m.translate(_dist.getX(), _dist.getY(), _dist.getZ());
                }
                break;
            }
            case "rotate": {
                NTxPoint3D _angle = null;
                NTxPoint3D _lineFrom = null;
                NTxPoint3D _lineTo = null;
                NTxPoint3D _vector = null;
                for (NElement arg : args) {
                    if (arg.isNamedPair()) {
                        NPairElement np = arg.asNamedPair().get();
                        switch (NTxUtils.uid(np.key().asStringValue().get())) {
                            case "from": {
                                NTxPoint3D pn = NTx3DUtils.asPoint3D(NTxValue.of(np.value())).orNull();
                                if (pn != null) {
                                    _lineFrom = pn;
                                }
                                break;
                            }
                            case "to": {
                                NTxPoint3D pn = NTx3DUtils.asPoint3D(NTxValue.of(np.value())).orNull();
                                if (pn != null) {
                                    _lineTo = pn;
                                }
                                break;
                            }
                            case "vector": {
                                NTxPoint3D pn = NTx3DUtils.asPoint3D(NTxValue.of(np.value())).orNull();
                                if (pn != null) {
                                    _vector = pn;
                                }
                                break;
                            }
                            case "angle": {
                                NTxPoint3D pn = NTx3DUtils.asPoint3D(NTxValue.of(np.value())).orNull();
                                if (pn != null) {
                                    _angle = pn;
                                } else {
                                    _angle = new NTxPoint3D(NTxValue.of(np.value()).asDouble().orElse(0.0), 0.0, 0.0);
                                }
                                break;
                            }
                        }
                    } else {
                        NTxValue u = NTxValue.of(arg);
                        NTxPoint3D pn = NTx3DUtils.asPoint3D(u).orNull();
                        if (pn != null) {
                            _angle = pn;
                        } else {
                            _angle = new NTxPoint3D(NTxValue.of(u).asDouble().orElse(0.0), 0.0, 0.0);
                        }
                        break;
                    }
                }
                if (_angle != null) {
                    if ((_lineFrom != null || _lineTo != null) && _vector == null) {
                        return m.rotateLine(
                                NTxPoint3D.denull(_lineFrom),
                                NTxPoint3D.denull(_lineTo),
                                _angle == null ? 0 : Math.toRadians(_angle.x)
                        );
                    }
                    if ((_lineFrom == null && _lineTo == null) && _vector != null) {
                        return m.rotateVector(
                                _vector,
                                _angle == null ? 0 : Math.toRadians(_angle.x)
                        );
                    }
                    if (_lineFrom != null || _lineTo != null || _vector != null) {
                        return m;
                    }
                    return m.rotate(
                            Math.toRadians(_angle.getX()),
                            Math.toRadians(_angle.getY()),
                            Math.toRadians(_angle.getZ())
                    );
                }
                break;
            }
            case "scale": {
                NTxPoint3D _dist = null;
                if (args.length == 3
                        && NTxValue.of(args[0]).asDouble().isPresent()
                        && NTxValue.of(args[1]).asDouble().isPresent()
                        && NTxValue.of(args[2]).asDouble().isPresent()
                ) {
                    return m.scale(
                            NTxValue.of(args[0]).asDouble().get(),
                            NTxValue.of(args[1]).asDouble().get(),
                            NTxValue.of(args[2]).asDouble().get()
                    );
                }
                if (args.length == 1
                        && NTxValue.of(args[0]).asDouble().isPresent()
                ) {
                    return m.scale(
                            NTxValue.of(args[0]).asDouble().get(),
                            NTxValue.of(args[0]).asDouble().get(),
                            NTxValue.of(args[0]).asDouble().get()
                    );
                }
                for (NElement arg : args) {
                    NTxValue u = NTxValue.of(arg);
                    NTxPoint3D pn = NTx3DUtils.asPoint3D(u).orNull();
                    if (pn != null) {
                        _dist = pn;
                        break;
                    }
                }
                if (_dist != null) {
                    return m.scale(_dist.getX(), _dist.getY(), _dist.getZ());
                }
                break;
            }
        }
        return m;
    }

}
