/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package net.thevpc.ntexup.extension.layout.container;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.elem2d.NTxDouble2;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.document.style.NTxProperties;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.document.NTxSizeRequirements;
import net.thevpc.ntexup.api.renderer.NTxGraphics;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;

import net.thevpc.ntexup.api.document.elem2d.NTxMargin;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.eval.NTxValueByName;
import net.thevpc.nuts.elem.NElement;
import java.util.List;
import java.util.stream.Collectors;

/**
 * @author vpc
 */
public class NTxFlowContainerBuilder implements NTxNodeBuilder {
    NTxProperties defaultStyles = new NTxProperties();

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(NTxNodeType.FLOW)
                .renderComponent(this::renderMain)
                .sizeRequirements(this::sizeRequirements)
                .selfBounds2D(this::selfBounds)
        ;
    }

    public NTxBounds2D selfBounds(NTxRendererContext rendererContext) {
        return preComputed(rendererContext).selfBounds;
    }

    private static class Elems {
        Elem[] elems;
        NTxDouble2 size;
        NTxDouble2 fullSize;
        /** Widest child of a wrapping flow, its minimum width. */
        double minWidth = -1;
    }

    private static class Elem {
        NTxNode node;
        NTxSizeRequirements sizeRequirements;
        NTxBounds2D bounds;
    }

    /** {@code wrap: true} (or the text value {@code wrap}) turns the flow into a wrapping toolbar; off by default. */
    private static boolean wraps(NTxRendererContext ctx) {
        NElement v = ctx.computePropertyValue(NTxPropName.WRAP).orNull();
        if (v == null) {
            return false;
        }
        if (v.isBoolean()) {
            return v.asBooleanValue().orElse(false);
        }
        String s = v.asStringValue().orElse("");
        return "wrap".equalsIgnoreCase(s) || "true".equalsIgnoreCase(s);
    }

    /**
     * Wrapping layout: children keep their own measured size (explicit size, else minimum, else preferred, plus
     * margins), go left to right with {@code gap} between them, and start a new line when the next one would cross
     * the right edge. Each line is aligned by {@code flow-align}; a child wider than the line gets a line of its own.
     */
    private Elems computeWrapped(NTxNode p, NTxBounds2D expectedBounds, NTxRendererContext ctx) {
        List<NTxNode> kids = p.children().stream().filter(x -> ctx.isVisible()).collect(Collectors.toList());
        Elems e = new Elems();
        e.elems = new Elem[kids.size()];
        double availW = expectedBounds.widthX();
        double[] gap = NTxValueByName.getGaps(ctx, expectedBounds);
        String align = ctx.computePropertyValue(NTxPropName.FLOW_ALIGN).map(v -> v.asStringValue().orElse("start")).orElse("start").toLowerCase();
        NTxRendererContext measureCtx = ctx.withParentBounds(NTxBounds2D.ofWidth(0, 0, availW, expectedBounds.widthY()));
        double[] w = new double[kids.size()];
        double[] h = new double[kids.size()];
        boolean[] none = new boolean[kids.size()];
        for (int i = 0; i < kids.size(); i++) {
            NTxNode kid = kids.get(i);
            NTxRendererContext kc = measureCtx.resolveNode(kid, NTxBounds2D.ofWidth(0, 0, availW, expectedBounds.widthY()));
            if (kc.isLayoutNone()) {
                none[i] = true;
                continue;
            }
            NTxSizeRequirements req = kc.sizeRequirementsOf();
            NTxMargin m = NTxValueByName.getMargin(kc);
            double rw = req.minX > 0 ? req.minX : req.preferredX;
            double rh = req.minY > 0 ? req.minY : req.preferredY;
            w[i] = Math.min(Double.isFinite(rw) && rw > 0 ? rw : 10, availW) + m.getLeft() + m.getRight();
            h[i] = (Double.isFinite(rh) && rh > 0 ? rh : 10) + m.getTop() + m.getBottom();
        }
        // break into lines
        List<List<Integer>> lines = new java.util.ArrayList<>();
        List<Integer> line = new java.util.ArrayList<>();
        double x = 0;
        for (int i = 0; i < kids.size(); i++) {
            if (none[i]) {
                continue;
            }
            if (!line.isEmpty() && x + gap[0] + w[i] > availW + 1e-9) {
                lines.add(line);
                line = new java.util.ArrayList<>();
                x = 0;
            }
            x += (line.isEmpty() ? 0 : gap[0]) + w[i];
            line.add(i);
        }
        if (!line.isEmpty()) {
            lines.add(line);
        }
        double y = expectedBounds.minY();
        double widest = 0;
        double minChild = 0;
        for (List<Integer> l : lines) {
            double lw = (l.size() - 1) * gap[0];
            double lh = 0;
            for (int i : l) {
                lw += w[i];
                lh = Math.max(lh, h[i]);
                minChild = Math.max(minChild, w[i]);
            }
            double offset = "center".equals(align) ? (availW - lw) / 2 : "end".equals(align) || "right".equals(align) ? availW - lw : 0;
            double cx = expectedBounds.minX() + Math.max(0, offset);
            for (int i : l) {
                Elem el = new Elem();
                el.node = kids.get(i);
                el.bounds = NTxBounds2D.ofWidth(cx, y, w[i], h[i]);
                e.elems[i] = el;
                cx += w[i] + gap[0];
            }
            widest = Math.max(widest, lw);
            y += lh + gap[1];
        }
        for (int i = 0; i < kids.size(); i++) {
            if (e.elems[i] == null) {
                Elem el = new Elem();
                el.node = kids.get(i);
                el.bounds = NTxBounds2D.ZERO;
                e.elems[i] = el;
            }
        }
        double totalH = lines.isEmpty() ? 0 : y - expectedBounds.minY() - gap[1];
        e.size = new NTxDouble2(availW, totalH);
        e.fullSize = new NTxDouble2(availW, Math.max(totalH, expectedBounds.widthY()));
        e.minWidth = minChild;
        return e;
    }

    private Elems compute(NTxNode p, NTxBounds2D expectedBounds, NTxRendererContext ctx) {
        if (wraps(ctx)) {
            return computeWrapped(p, expectedBounds, ctx);
        }
        List<NTxNode> texts = p.children()
                .stream().filter(x -> ctx.isVisible()).collect(Collectors.toList());
        Elems e = new Elems();
        e.elems = new Elem[texts.size()];
        double allWidth = 0;
        double allHeight = 0;

        Double expectedWidth = expectedBounds.widthX();
        Double expectedHeight = expectedBounds.widthY();
        double xRef = expectedBounds.minX();
        double yRef = expectedBounds.minY();
        NTxRendererContext ctx2 = ctx.withParentBounds(NTxBounds2D.ofWidth(0, 0, expectedWidth, expectedHeight));
        for (int i = 0; i < texts.size(); i++) {
            NTxNode text = texts.get(i);
            NTxRendererContext childCtx = ctx2.resolveNode(text, NTxBounds2D.ZERO);
            if (childCtx.isLayoutNone()) {
                Elem zz = new Elem();
                e.elems[i] = zz;
                zz.node = text;
                zz.bounds = NTxBounds2D.ZERO;
                continue;
            }
            NTxSizeRequirements ee = childCtx.sizeRequirementsOf();
            double w = ee.minX;
            if (w <= 0) {
                w = 10;
            }
            double h = ee.minY;
            if (h <= 0) {
                h = 10;
            }
            Elem zz = new Elem();
            e.elems[i] = zz;
            zz.node = text;
            zz.bounds = NTxBounds2D.ofWidth(xRef, yRef, w, h);
            if (e.size == null) {
                allWidth = zz.bounds.widthX();
                allHeight = zz.bounds.widthY();
                e.size = new NTxDouble2(allWidth, allHeight);
            } else {
                allWidth += zz.bounds.widthX();
                allHeight = Math.max(zz.bounds.widthY(), allHeight);
                e.size = new NTxDouble2(allWidth, allHeight);
            }
            xRef += w;
        }
        double w = Math.max(expectedWidth, e.size == null ? 0 : e.size.getX());
        double h = Math.max(expectedHeight, e.size == null ? 0 : e.size.getY());
        e.fullSize = new NTxDouble2(w, h);
        return e;
    }

    public NTxSizeRequirements sizeRequirements(NTxRendererContext rendererContext) {
        NTxNode node = rendererContext.node();
        NTxBounds2D bg = rendererContext.selfBounds2D();
        Elems ee = compute(node, bg, rendererContext);
        if (ee.minWidth >= 0) {
            // wrapping flow: as wide as its widest chip at least, exactly as tall as its lines
            return new NTxSizeRequirements(ee.minWidth, ee.size.getX(), ee.size.getX(),
                    ee.size.getY(), ee.size.getY(), ee.size.getY());
        }
        return new NTxSizeRequirements(
                ee.size.getX(),
                ee.fullSize.getX(),
                ee.fullSize.getX(),
                ee.size.getY(),
                ee.fullSize.getY(),
                ee.fullSize.getY()
        );
    }

    private static class PreComputed {
        NTxBounds2D defaultSelfBounds;
        NTxBounds2D selfBounds;
        Elems ee;
    }

    public PreComputed preComputed(NTxRendererContext rendererContext) {
        PreComputed u = (PreComputed) rendererContext.node().getRenderCache(PreComputed.class.getName()).orNull();
        if (u == null) {
            u = new PreComputed();
            rendererContext = rendererContext.withDefaultStyles(defaultStyles);
            NTxGraphics g = rendererContext.graphics();
            NTxNode node = rendererContext.node();

            NTxBounds2D defaultSelfBounds = rendererContext.defaultSelfBounds2D();
            NTxBounds2D selfBounds = defaultSelfBounds;
            Elems ee = compute(node, selfBounds, rendererContext);
            NTxBounds2D newExpectedBounds = rendererContext.selfBounds2D(ee.size, null);

//        g.setColor(Color.BLUE);
//        g.drawRect(newExpectedBounds);
            NTxRendererContext ctx2 = rendererContext.withParentBounds(newExpectedBounds);
            u.ee = compute(node, newExpectedBounds, ctx2);

            selfBounds = selfBounds.expand(newExpectedBounds);
            u.defaultSelfBounds = defaultSelfBounds;
            u.selfBounds = selfBounds;
            rendererContext.node().setRenderCache(PreComputed.class.getName(), u);
        }
        return u;
    }

    public void renderMain(NTxRendererContext rendererContext) {
        rendererContext = rendererContext.withDefaultStyles(defaultStyles);
        NTxGraphics g = rendererContext.graphics();
        NTxNode node = rendererContext.node();
        PreComputed preComputed = preComputed(rendererContext);


//        g.setColor(Color.BLUE);
//        g.drawRect(newExpectedBounds);
        if (rendererContext.getDebugLevel() >= 10) {
            g.debugString(
                    "Flow:\n"
                            + "expected=" + preComputed.defaultSelfBounds + "\n"
                            + "fullSize=" + preComputed.ee.fullSize.toString() + "\n"
                            + "newExpectedBounds=" + preComputed.selfBounds.toString(),
                    30, 30
            );
        }
        if (!rendererContext.isDry()) {
            rendererContext.paintBackground(preComputed.defaultSelfBounds);
        }

        for (Elem elem : preComputed.ee.elems) {
            NTxRendererContext ctx3 = rendererContext.resolveNode(elem.node, elem.bounds);
            ctx3.render();
        }


        rendererContext.paintBorderLine(preComputed.defaultSelfBounds);
    }
}
