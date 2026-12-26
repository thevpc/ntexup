package net.thevpc.ntexup.extension.shapes3d.impl.builders;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.elem2d.NTxPoint2D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.extension.shapes3d.impl.NtxElement3DNodeParser;
import net.thevpc.ntexup.extension.shapes3d.impl.NtxShapes3dUtils;
import net.thevpc.ntexup.extension.shapes3d.impl.RealToRelativeMapper;
import net.thevpc.ntexup.lib.geometry2d.NTx2DUtils;
import net.thevpc.ntexup.lib.geometry2d.impl.NTxTriangle2DImpl;
import net.thevpc.ntexup.lib.geometry3d.NTxPoint3D;
import net.thevpc.ntexup.lib.geometry3d.NtxElement3D;
import net.thevpc.ntexup.lib.geometry3d.impl.NTx3DUtils;
import net.thevpc.ntexup.lib.geometry3d.impl.composite.NtxElement3DPrism;
import net.thevpc.ntexup.lib.geometry3d.impl.primitives.NtxElement3DTriangle;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class Element3DTriangleBuilder implements NtxElement3DNodeParser {
    @Override
    public List<String> getId3d() {
        return Arrays.asList("triangle", "triangle3d");
    }

    @Override
    public NtxElement3D createElement3D(NTxRendererContext rendererContext, NTxBounds2D b, RealToRelativeMapper mapper, NtxElement3DNodeParserFactory parserFactory) {
        NTxNode node = rendererContext.node();
        NTxPoint3D position = NtxShapes3dUtils.resolvePosition3D(node, NTxPropName.POSITION, rendererContext, b).orElse(NTxPoint3D.ofZero());
        Double thickness = NTxValue.of(rendererContext.computePropertyValue("thickness")).asDouble().orNull();
        NTxPoint2D[] points2d = NTx2DUtils.asPoint2DArray(node.getPropertyValue(NTxPropName.POINTS).orNull()).orNull();
        if (points2d != null && points2d.length >= 3) {
            return new NtxElement3DPrism(
                    position,
                    new NTxTriangle2DImpl(points2d[0], points2d[1], points2d[2]),
                    thickness == null ? 0 : thickness
            );
        }

        NTxPoint3D[] points = NtxShapes3dUtils.resolvePositions3D(node, NTxPropName.POINTS, rendererContext, b).get();
        if (points.length < 3) {
            points = Arrays.copyOf(points, 3);
            for (int i = 0; i < 3; i++) {
                if (points[i] == null) {
                    points[i] = NTx3DUtils.convertPoint(NTxPoint3D.ofZero(), b);
                }
            }
        }
        boolean fill = NTxValue.of(rendererContext.computePropertyValue(NTxPropName.FILL_BACKGROUND)).asBoolean().orElse(true);
        boolean contour = NTxValue.of(rendererContext.computePropertyValue(NTxPropName.DRAW_CONTOUR)).asBoolean().orElse(true);
        NtxElement3DTriangle r = new NtxElement3DTriangle(points[0], points[1], points[2], fill, contour);
        NtxShapes3dUtils.apply3dProps(node, r, rendererContext, b, fill);
        return r;
    }

}
