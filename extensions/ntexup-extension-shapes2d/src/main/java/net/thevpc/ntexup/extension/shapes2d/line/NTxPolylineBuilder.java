package net.thevpc.ntexup.extension.shapes2d.line;

import net.thevpc.ntexup.api.document.NTxArrow;
import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.elem2d.NTxPoint2D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.document.style.NTxProperties;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.eval.NTxValueByType;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.renderer.NTxGraphics;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.document.elem2d.primitives.NtxElement2DPolyline;
import net.thevpc.ntexup.lib.geometry2d.NTxElement2DFactory;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NPairElement;
import net.thevpc.nuts.elem.NParamOrChild;
import net.thevpc.nuts.util.NOptional;

import java.awt.*;
import java.util.ArrayList;
import java.util.List;

public class NTxPolylineBuilder implements NTxNodeBuilder {
    private NTxProperties defaultStyles = new NTxProperties();
    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(NTxNodeType.POLYLINE)
                .parseParam((info, buildContext) -> {
                    NElement k = info.peek();
                    if (k != null) {
                        if (k.isNamedPair()) {
                            NPairElement kk = k.asPair().get();
                            String ks = kk.key().asStringValue().orNull();
                            if (NTxPropName.POINT.equals(ks)) {
                                buildContext.addParamName(NTxPropName.POINTS);
                                NOptional<NTxPoint2D> p2d = NTxValue.of(kk.value()).asPoint2D();
                                if (p2d.isPresent()) {
                                    // keep the raw element: number suffixes such as %P must survive
                                    appendRawPoints(info.node(), List.of(kk.value()));
                                    info.read();
                                    return true;
                                }
                                return false;
                            } else if (NTxPropName.POINTS.equals(ks)) {
                                buildContext.addParamName(NTxPropName.POINTS);
                                NOptional<NTxPoint2D[]> p2d = NTxValue.of(kk.value()).asPoint2DArray();
                                if (p2d.isPresent()) {
                                    appendRawPoints(info.node(), rawPoints(kk.value()));
                                    info.read();
                                    return true;
                                }
                                return false;
                            }
                        } else if (k.isTuple()) {
                            NOptional<NTxPoint2D> p2d = NTxValue.of(k).asPoint2D();
                            if (p2d.isPresent()) {
                                buildContext.addParamName(NTxPropName.POINTS);
                                appendRawPoints(info.node(), List.of(k));
                                info.read();
                                return true;
                            }
                            return false;
                        }
                    }
                    return false;
                })
                .parseParam().matchesNamedPair(NTxPropName.START_ARROW, NTxPropName.END_ARROW, "arrow", "label", "flow").then()
                .parseParam().matchesNamedPair("relative").asFlags().then()
                .renderComponent(this::render);
    }

    /**
     * Appends raw point elements to the {@code points} property.
     *
     * <p>Raw {@link NElement}s are kept (instead of converting them to plain doubles) so that a
     * number suffix such as {@code %P} is still available when the points are resolved against
     * the page at render time.
     */
    private static void appendRawPoints(NTxNode node, List<NElement> points) {
        List<NElement> all = new ArrayList<>();
        NElement existing = node.getPropertyValue(NTxPropName.POINTS).orNull();
        if (existing != null) {
            all.addAll(rawPoints(existing));
        }
        all.addAll(points);
        node.setProperty(NTxPropName.POINTS, NElement.ofArray(all.toArray(new NElement[0])));
    }

    private static List<NElement> rawPoints(NElement value) {
        List<NElement> all = new ArrayList<>();
        if (value != null) {
            if (value.isListOrParametrizedContainer()) {
                for (NParamOrChild item : value.asListOrParametrizedContainer().get().paramsOrChildren()) {
                    all.add(item.element());
                }
            } else {
                all.add(value);
            }
        }
        return all;
    }

    private NTxPoint2D[] resolvePoints(NTxNode node, NTxRendererContext rendererContext, NTxBounds2D b) {
        List<NElement> raw = rawPoints(node.getPropertyValue(NTxPropName.POINTS).orNull());
        NTxPoint2D[] points = new NTxPoint2D[raw.size()];
        for (int i = 0; i < raw.size(); i++) {
            // plain numbers are percentages of the polyline box, %P is a percentage of the page
            points[i] = NTxLineBuilder.resolvePoint2D(raw.get(i), rendererContext, b);
        }
        return points;
    }

    private void render(NTxRendererContext rendererContext) {

        NTxNode node = rendererContext.node();
        rendererContext = rendererContext.withDefaultStyles(defaultStyles);
        NTxBounds2D b = rendererContext.selfBounds2D();
        NTxGraphics g = rendererContext.graphics();
        NTxPoint2D[] points = resolvePoints(node, rendererContext, b);
        // "relative" is kept as an accepted, now redundant flag: percentage coordinates are
        // the default for polyline points, exactly like line endpoints.
        if (!rendererContext.isDry()) {
            Paint fc = rendererContext.getLineColor(true);
            NtxElement2DPolyline pl = (NtxElement2DPolyline) NTxElement2DFactory.polyline(points)
                    .setLineStroke(rendererContext.resolveStroke())
                    .setLinePaint(fc);
            NTxArrow darrow = NTxValueByType.getArrow(rendererContext, "arrow").orNull();
            NTxArrow sa = NTxValueByType.getArrow(rendererContext, NTxPropName.START_ARROW).orNull();
            NTxArrow ea = NTxValueByType.getArrow(rendererContext, NTxPropName.END_ARROW).orNull();
            if (darrow != null) {
                if (sa == null) sa = darrow;
                if (ea == null) ea = darrow;
            }
            pl.setStartArrow(sa);
            pl.setEndArrow(ea);
            g.draw2D(pl);

            NTxRoutedPath _path = new NTxPolylineRoutedPath(java.util.Arrays.asList(points));
            NTxLabelDecorator.draw(rendererContext, g, _path);
            NTxFlow _flow = NTxFlow.parse(node.getPropertyValue("flow").orNull(), rendererContext);
            if (_flow != null) {
                NTxFlowDecorator.draw(rendererContext, g, _path, _flow);
                var dumpSink = rendererContext.renderDump().orNull();
                if (dumpSink != null) {
                    dumpSink.dump(rendererContext, "flow", _flow.toDumpElement());
                }
            }
        }
        rendererContext.drawContour();
    }

}
