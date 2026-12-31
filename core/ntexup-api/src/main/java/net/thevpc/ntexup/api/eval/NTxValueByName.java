package net.thevpc.ntexup.api.eval;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.elem2d.NTxDouble2;
import net.thevpc.ntexup.api.document.elem2d.*;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.document.style.*;
import net.thevpc.ntexup.api.renderer.text.NTxTextAlign;
import net.thevpc.ntexup.api.renderer.text.NTxTextWrap;

import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.util.NTxSizeRef;
import net.thevpc.ntexup.api.util.NTxUtils;
import net.thevpc.ntexup.api.util.NtxFontInfo;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NNumberElement;
import net.thevpc.nuts.util.NOptional;

import net.thevpc.ntexup.api.renderer.text.NTxDirection;
import java.awt.*;
import java.util.List;
import java.util.Map;
import java.util.Objects;

public class NTxValueByName {
    private static final List<String> TEXT_DEFAULTS = List.of(
            NTxPropName.FONT_SIZE, NTxPropName.FONT_FAMILY, NTxPropName.FONT_BOLD,
            NTxPropName.FONT_ITALIC, NTxPropName.FONT_UNDERLINED, NTxPropName.FONT_STRIKE,
            NTxPropName.LETTER_SPACING, NTxPropName.COLOR, NTxPropName.TEXT_ALIGN, NTxPropName.TEXT_WRAP,
            NTxPropName.DIR, NTxPropName.DIGITS, NTxPropName.FONT_FALLBACK, NTxPropName.MIRROR, NTxPropName.MIRROR_POSITION, NTxPropName.LOCALE);

    /** Supply the container typography as a fallback without passing its box geometry to children. */
    public static NTxRendererContext withTextDefaults(NTxRendererContext ctx) {
        return withTextDefaults(ctx, null);
    }

    /**
     * As {@link #withTextDefaults(NTxRendererContext)}; {@code overrides} replace the inherited default of
     * a property (a node's own declaration still wins). A table measuring its cells passes
     * {@code text-align:left}, because text aligned to the end of a wide probe box would measure as wide as the box.
     */
    public static NTxRendererContext withTextDefaults(NTxRendererContext ctx, Map<String, NElement> overrides) {
        NTxProperties defaults = new NTxProperties();
        for (String name : TEXT_DEFAULTS) {
            NElement value = ctx.computePropertyValue(name).orNull();
            if (value != null) {
                // Percentages refer to the container's available space. A child may
                // be measured in a temporary box before its final size is known.
                if (NTxPropName.FONT_SIZE.equals(name) && value.isNumber()) {
                    double px = ctx.getFontSize();
                    if (px > 0 && Double.isFinite(px)) {
                        value = NElement.ofDouble(px, "px");
                    }
                }
                defaults.set(name, value);
            }
        }
        if (overrides != null) {
            overrides.forEach(defaults::set);
        }
        return ctx.withDefaultStyles(defaults);
    }

    /**
     * {@code base} plus the inherited direction properties ({@code dir}, {@code digits},
     * {@code font-fallback}, {@code mirror}) that {@code ctx} sees. A container that resets its default
     * styles uses this so that text direction still reaches its children.
     */
    public static NTxProperties keepingDirection(NTxRendererContext ctx, NTxProperties base) {
        NTxProperties result = new NTxProperties();
        if (base != null) {
            result.set(base.toArray());
        }
        for (String name : new String[]{NTxPropName.DIR, NTxPropName.DIGITS, NTxPropName.FONT_FALLBACK, NTxPropName.MIRROR, NTxPropName.MIRROR_POSITION, NTxPropName.LOCALE}) {
            NElement v = ctx.computePropertyValue(name).orNull();
            if (v != null) {
                result.set(name, v);
            }
        }
        return result;
    }

    public static final boolean AUTO_FORCE = false;

    public static NOptional<Paint> getColorProperty(String propName, NTxRendererContext ctx) {
        NTxValue r = NTxValue.of(ctx.computePropertyValue(propName).orElse(null));
        return NOptional.of(r.asColor().orElse(null));
    }

    protected static boolean isPreserveShapeRatio(NTxRendererContext ctx) {
        return getNodeSizeCache(ctx).preserveRatio;
    }

//    private static NTxDouble2 getSize(NTxDouble2 minSize, NTxRendererContext ctx) {
//        NTxDouble2 size = getNodeSizeCache(ctx).componentSize;
//
//        boolean shapeRatio = isPreserveShapeRatio(ctx);
//        //ratio depends on the smallest
//        double sx = size.getX();
//        double sy = size.getY();
//        if (minSize != null) {
//            sx = Math.max(minSize.getX(), sx);
//            sy = Math.max(minSize.getY(), sy);
//        }
//        if (shapeRatio) {
//            if (sx > sy) {
//                sx = sy;
//            }
//            if (sy > sx) {
//                sy = sx;
//            }
//            return new NTxDouble2(
//                    sx,
//                    sy
//            );
//        }
//        return new NTxDouble2(
//                sx,
//                sy
//        );
//    }

    public static NTxDouble2 getOrigin(NTxRendererContext ctx, NTxDouble2 a) {
        NTxElemNumber2 double2OrHAlign = getNodeSizeCache(ctx).origin;
        NTxSizeRef sr = new NTxSizeRef(a.getX(), a.getY(), ctx.globalBounds2D().widthX(), ctx.globalBounds2D().widthY());
        return new NTxDouble2(
                sr.x(double2OrHAlign.getX()).get(),
                sr.y(double2OrHAlign.getY()).get()
        );
    }

    public static NTxDouble2 getInnerOrigin(NTxRendererContext ctx) {
        NTxDouble2 size = getNodeSizeCache(ctx).parentBoundsWithMargin.size();
        NTxElemNumber2 double2OrHAlign = getNodeSizeCache(ctx).innerOrigin;
        NTxSizeRef sr = new NTxSizeRef(size.getX(), size.getY(), size.getX(), size.getY());
        return new NTxDouble2(
                sr.x(double2OrHAlign.getX()).get(),
                sr.y(double2OrHAlign.getY()).get()
        );
    }

    public static NTxDouble2 getInnerPosition(NTxRendererContext ctx) {
        NTxDouble2 size = getNodeSizeCache(ctx).parentBoundsWithMargin.size();
        NTxElemNumber2 double2OrHAlign = getNodeSizeCache(ctx).innerPosition;
        NTxSizeRef sr = new NTxSizeRef(size.getX(), size.getY(), size.getX(), size.getY());
        return new NTxDouble2(
                sr.x(double2OrHAlign.getX()).get(),
                sr.y(double2OrHAlign.getY()).get()
        );
    }


    public static NTxRotation getRotation(NTxRendererContext ctx) {
        return NTxValueByType.getRotation(ctx, NTxPropName.ROTATE).orNull();
    }

    public static NTxDouble2 getPosition(NTxRendererContext ctx, NTxDouble2 a) {
        NTxElemNumber2 double2OrHAlign = getNodeSizeCache(ctx).position;
        NTxSizeRef sr = new NTxSizeRef(a.getX(), a.getY(), ctx.globalBounds2D().widthX(), ctx.globalBounds2D().widthY());
        return new NTxDouble2(
                sr.x(double2OrHAlign.getX()).get(),
                sr.y(double2OrHAlign.getY()).get()
        );
    }

    public static NElement getStroke(NTxRendererContext ctx) {
        return getNodeCommonCache(ctx).stroke;
    }

    public static NTxBounds3D defaultSelfBounds3D(NTxRendererContext ctx) {
        return NTxBounds3D.ofFull();
    }

    public static NTxBounds2D defaultSelfBounds2D(NTxRendererContext ctx) {
        //        NTxBounds2 parentBounds = ctx.parentBounds();
        NTxSizeRef parentSizeWithMarginRef = getNodeSizeCache(ctx).parentWithMarginRef;
        NTxBounds2D parentBoundsWithMargin = getNodeSizeCache(ctx).parentBoundsWithMargin;

        NTxDouble2 referenceSelfSize = getNodeSizeCache(ctx).referenceComponentSize;

        NTxDouble2 pos = getPosition(ctx, new NTxDouble2(parentSizeWithMarginRef.getParentWidth(), parentSizeWithMarginRef.getParentHeight()));

        NTxDouble2 origin = getOrigin(ctx, referenceSelfSize);


        NTxBounds2D p2 = NTxBounds2D.ofWidth(
                pos.getX() - origin.getX() + parentBoundsWithMargin.minX(),
                pos.getY() - origin.getY() + parentBoundsWithMargin.minY(),
                referenceSelfSize.getX(),
                referenceSelfSize.getY()
        );
        if (isPositionMirrored(ctx)) {
            p2 = reflectX(p2, parentBoundsWithMargin);
        }

        NTxDouble2 pos2 = getInnerPosition(ctx);

        NTxDouble2 origin2 = getInnerOrigin(ctx);

        NTxBounds2D p3 = NTxBounds2D.ofWidth(
                pos2.getX() - origin2.getX() + p2.minX(),
                pos2.getY() - origin2.getY() + p2.minY(),
                referenceSelfSize.getX(),
                referenceSelfSize.getY()
        );
//        if(true){
//            return p2;
//        }
        return p3;
    }

    public static NTxBounds3D selfBounds3D(NTxDouble3 selfSize, NTxDouble2 minSize, NTxRendererContext ctx) {
        return NTxBounds3D.ofFull();
    }

    public static NTxBounds2D selfBounds2D(NTxDouble2 selfSize, NTxDouble2 minSize, NTxRendererContext ctx) {
//        NTxBounds2 parentBounds = ctx.parentBounds();
        NTxSizeRef parentWithMarginRef = getNodeSizeCache(ctx).parentWithMarginRef;
        NTxBounds2D parentBoundsWithMargin = getNodeSizeCache(ctx).parentBoundsWithMargin;

//        if (selfSize == null) {
//            selfSize = getSize(minSize, ctx);
//        }

        NTxDouble2 pos = getPosition(ctx, new NTxDouble2(parentWithMarginRef.getParentWidth(), parentWithMarginRef.getParentHeight()));

        NTxDouble2 origin = getOrigin(ctx, selfSize);


        NTxBounds2D p2 = NTxBounds2D.ofWidth(
                pos.getX() - origin.getX() + parentBoundsWithMargin.minX(),
                pos.getY() - origin.getY() + parentBoundsWithMargin.minY(),
                selfSize.getX(),
                selfSize.getY()
        );
        if (isPositionMirrored(ctx)) {
            p2 = reflectX(p2, parentBoundsWithMargin);
        }

        NTxDouble2 pos2 = getInnerPosition(ctx);

        NTxDouble2 origin2 = getInnerOrigin(ctx);

        NTxBounds2D p3 = NTxBounds2D.ofWidth(
                pos2.getX() - origin2.getX() + p2.minX(),
                pos2.getY() - origin2.getY() + p2.minY(),
                selfSize.getX(),
                selfSize.getY()
        );
//        if(true){
//            return p2;
//        }
        return p3;
    }

    public static boolean isVisible(NTxRendererContext ctx) {
        // The visibility expression may reference the render-context implicit
        // variables (animated/static/print/screen), so the cached value must be
        // scoped to the current render mode; otherwise a screen (animated) result
        // would leak into a later PDF/image (static) render of the same node.
        String cacheKey = "visible:" + (ctx.isAnimate() ? "a" : "-") + (ctx.isPrint() ? "p" : "-");
        return (boolean) ctx.node().getAndSetRenderCache(cacheKey, AUTO_FORCE,
                () -> {
                    NOptional<Boolean> b = NTxValueByType.getBoolean(ctx, NTxPropName.HIDE);
                    if (b.isPresent()) {
                        return !b.get();
                    } else {
                        b = NTxValueByType.getBoolean(ctx, "show");
                        if (b.isPresent()) {
                            return !b.get();
                        } else {
                            b = NTxValueByType.getBoolean(ctx, "visible");
                            if (b.isPresent()) {
                                return b.get();
                            } else {
                                return true;
                            }
                        }
                    }
                }
        ).get();
    }

    public static boolean isLayoutNone(NTxRendererContext ctx) {
        if (ctx == null) {
            return false;
        }
        return (boolean) ctx.node().getAndSetRenderCache("layout-none", AUTO_FORCE,
                () -> NTxValueByType.getStringOrName(ctx, NTxPropName.LAYOUT)
                        .map(x -> "none".equalsIgnoreCase(x.trim())).orElse(false)
        ).get();
    }

    public static boolean isLayoutNone(NTxNode node, NTxRendererContext ctx) {
        if (node == null) {
            return false;
        }
        if (ctx != null) {
            return isLayoutNone(ctx.resolveNode(node, ctx.selfBounds2D()));
        }
        NOptional<NTxProp> p = node.getProperty(NTxPropName.LAYOUT);
        if (p.isPresent()) {
            String s = p.get().getValue().asStringValue().orNull();
            return "none".equalsIgnoreCase(s);
        }
        return false;
    }

    public static double getFontSize(NTxRendererContext ctx) {
        NTxValueFontCache c = getNodeFontCache(ctx);
        return Math.min(c.fontXSize, c.fontYSize);
    }

    public static String getFontFamily(NTxRendererContext ctx) {
        return getNodeFontCache(ctx).fontFamily;
    }

    public static boolean isFontUnderlined(NTxRendererContext ctx) {
        return getNodeFontCache(ctx).fontUnderline;
    }

    public static boolean isFontStrike(NTxRendererContext ctx) {
        return getNodeFontCache(ctx).fontStrike;
    }

    public static boolean isFontBold(NTxRendererContext ctx) {
        return getNodeFontCache(ctx).fontBold;
    }

    public static boolean isFontItalic(NTxRendererContext ctx) {
        return getNodeFontCache(ctx).fontItalic;
    }

    public static NTxTextWrap getTextWrap(NTxRendererContext ctx) {
        return NTxValueByType.getTextWrap(ctx).orElse(NTxTextWrap.VERBATIM);
    }

    /** Physical alignment (never START or END): logical values and the default follow {@code dir}. */
    public static NTxTextAlign getTextAlign(NTxRendererContext ctx) {
        return getTextAlign(ctx, null);
    }

    /** As {@link #getTextAlign(NTxRendererContext)}; {@code sample} lets {@code dir:auto} see the text. */
    public static NTxTextAlign getTextAlign(NTxRendererContext ctx, String sample) {
        NOptional<NTxTextAlign> declared = NTxValueByType.getTextAlign(ctx);
        if (declared.isEmpty() && isPositioned(ctx) && !isPositionMirrored(ctx)) {
            // an authored position fixes where the text sits in its (full width) box; dir only
            // decides the default of text that flows with its container, and of text whose box a
            // theme mirrors (mirror-position)
            return NTxTextAlign.LEFT;
        }
        NTxTextAlign a = declared.orElse(NTxTextAlign.START);
        boolean rtl = getDirection(ctx, sample) == NTxDirection.RTL;
        switch (a) {
            case START:
                return rtl ? NTxTextAlign.RIGHT : NTxTextAlign.LEFT;
            case END:
                return rtl ? NTxTextAlign.LEFT : NTxTextAlign.RIGHT;
            default:
                return a;
        }
    }

    private static boolean isPositioned(NTxRendererContext ctx) {
        // only position: origin and at have engine defaults (list items, for one), so they say nothing
        return ctx.computePropertyValue(NTxPropName.POSITION).isPresent();
    }

    /** The {@code dir} property resolved to ltr or rtl ({@code auto} looks at {@code sample}). */
    public static NTxDirection getDirection(NTxRendererContext ctx, String sample) {
        // code is left-to-right whatever the page direction; only a dir written on the block itself overrides that
        if (ctx.node() != null && net.thevpc.ntexup.api.document.node.NTxNodeType.SOURCE.equals(ctx.node().type())
                && !ctx.node().getPropertyValue(NTxPropName.DIR).isPresent()) {
            return NTxDirection.LTR;
        }
        return NTxDirection.resolve(NTxValueByType.getStringOrName(ctx, NTxPropName.DIR).orNull(), sample);
    }

    /**
     * True when this container lays its children out right-to-left: {@code dir} resolves to rtl and
     * {@code mirror} was not switched off. Columns, bullets and similar start at the right edge.
     */
    public static boolean isMirrored(NTxRendererContext ctx) {
        return getDirection(ctx, null) == NTxDirection.RTL
                && NTxValueByType.getBoolean(ctx, NTxPropName.MIRROR).orElse(true);
    }

    /** True when the boxes placed by {@code position} are reflected: mirrored under rtl and {@code mirror-position} set. */
    public static boolean isPositionMirrored(NTxRendererContext ctx) {
        return NTxValueByType.getBoolean(ctx, NTxPropName.MIRROR_POSITION).orElse(false) && isMirrored(ctx);
    }

    /** {@code box} reflected left to right across {@code within}. */
    private static NTxBounds2D reflectX(NTxBounds2D box, NTxBounds2D within) {
        return NTxBounds2D.ofWidth(within.minX() + within.maxX() - box.minX() - box.widthX(), box.minY(), box.widthX(), box.widthY());
    }

    /** The {@code digits} property: {@code latin} (default), {@code arabic-indic}, or {@code auto} (indic under rtl). */
    public static boolean useArabicIndicDigits(NTxRendererContext ctx, String sample) {
        String d = NTxValueByType.getStringOrName(ctx, NTxPropName.DIGITS).orNull();
        if (d == null) {
            return false;
        }
        switch (d.trim().toLowerCase()) {
            case "arabic-indic":
                return true;
            case "auto":
                return getDirection(ctx, sample) == NTxDirection.RTL;
            default:
                return false;
        }
    }

    public static NTxValueCommonCache getNodeCommonNoCache(NTxRendererContext ctx) {
        NTxValueCommonCache renderInfo = new NTxValueCommonCache();
        NElement e = NTxValueByType.getElement(ctx, NTxPropName.FONT_SIZE).orNull();
        NTxSizeRef sr = ctx.sizeRef();
        renderInfo.stroke = NTxValueByType.getElement(ctx, NTxPropName.STROKE).orNull();

        renderInfo.color = NTxValueByType.getPaint(ctx, NTxPropName.COLOR).orElse(null);
        renderInfo.foregroundColor = NTxValueByType.getPaint(ctx, NTxPropName.FOREGROUND_COLOR, "fg").orElse(renderInfo.color);
        renderInfo.lineColor = NTxValueByType.getPaint(ctx, NTxPropName.LINE_COLOR,   "stroke-color").orElse(renderInfo.foregroundColor);
        renderInfo.contourColor = NTxValueByType.getPaint(ctx, NTxPropName.CONTOUR_COLOR).orElse(renderInfo.lineColor);
        renderInfo.meshColor = NTxValueByType.getPaint(ctx,  NTxPropName.MESH_COLOR).orElse(renderInfo.contourColor);
        renderInfo.backgroundColor = NTxValueByType.getPaint(ctx, NTxPropName.BACKGROUND_COLOR,"bg","background").orNull();
        renderInfo.fillBackground = NTxValueByType.getBoolean(ctx, NTxPropName.FILL_BACKGROUND, "fill").orElse(false);
        renderInfo.debugLevel = NTxValueByType.getIntOrBoolean(ctx, NTxPropName.DEBUG).orElse(0);
        renderInfo.debugColor = (Color) NTxValueByType.getPaint(ctx, NTxPropName.DEBUG_COLOR).orElse(Color.GRAY);
        renderInfo.drawContour = NTxValueByType.getBoolean(ctx, NTxPropName.DRAW_CONTOUR, "contour").orElse(false);
        return renderInfo;
    }

    public static NTxValueSizeCache getNodeSizeNoCache(NTxRendererContext ctx) {
        NTxValueSizeCache renderInfo = new NTxValueSizeCache();
        NTxSizeRef sr = ctx.sizeRef();
        renderInfo.preserveRatio = NTxValue.of(ctx.computePropertyValue(NTxPropName.PRESERVE_ASPECT_RATIO).orNull()).asBoolean().orElse(false);
        {

            renderInfo.margin = parseMarginOrPadding(ctx.computePropertyValue(NTxPropName.MARGIN).orNull(), sr);
            renderInfo.padding = parseMarginOrPadding(ctx.computePropertyValue(NTxPropName.PADDING, "pad").orNull(), sr);
            NTxBounds2D parentBounds = ctx.parentBounds2D();
            double pw = parentBounds.widthX();
            double ph = parentBounds.widthY();
            renderInfo.parentWithMarginRef = new NTxSizeRef(
                    Math.max(pw - renderInfo.margin.getLeft() - renderInfo.margin.getRight(), 0),
                    Math.max(ph - renderInfo.margin.getTop() - renderInfo.margin.getBottom(), 0),
                    ctx.globalBounds2D().widthX(),
                    ctx.globalBounds2D().widthY()
            );
            renderInfo.parentBoundsWithMargin = NTxBounds2D.ofWidth(
                    parentBounds.minX() + renderInfo.margin.getLeft(),
                    parentBounds.minY() + renderInfo.margin.getTop(),
                    Math.max(pw - renderInfo.margin.getLeft() - renderInfo.margin.getRight(), 0),
                    Math.max(ph - renderInfo.margin.getTop() - renderInfo.margin.getBottom(), 0)
            );

            renderInfo.origin = NTxValueByType.getNNumberElement2Or1OrHAlign(ctx, NTxPropName.ORIGIN, NTxPropName.AT)
                    .orElse(new NTxElemNumber2(NElement.ofDouble(0), NElement.ofDouble(0)));

            renderInfo.innerOrigin = NTxValueByType.getNNumberElement2Or1OrHAlign(ctx, NTxPropName.CONTENT_ORIGIN, NTxPropName.ALIGN)
                    .orElse(new NTxElemNumber2(NElement.ofDouble(0), NElement.ofDouble(0)));

            renderInfo.position = NTxValueByType.getNNumberElement2Or1OrHAlign(ctx, NTxPropName.POSITION, NTxPropName.AT)
                    .orElse(new NTxElemNumber2(NElement.ofDouble(0), NElement.ofDouble(0)));

            renderInfo.innerPosition = NTxValueByType.getNNumberElement2Or1OrHAlign(ctx, NTxPropName.CONTENT_POSITION)
                    .orElseGetOptionalFrom(() -> NTxValueByType.getNNumberElement2Or1OrHAlign(ctx, NTxPropName.ALIGN))
                    .orElse(new NTxElemNumber2(NElement.ofDouble(0), NElement.ofDouble(0)));

            {
                NTxElemNumber2 double2OrHAlign = NTxValueByType.getNNumberElement2Or1OrHAlign(ctx, NTxPropName.SIZE).orElse(
                        new NTxElemNumber2((NNumberElement) NElement.ofDouble(100.0), (NNumberElement) NElement.ofDouble(100.0))
                );
                renderInfo.allowedComponentSize = new NTxDouble2(
                        renderInfo.parentWithMarginRef.x(double2OrHAlign.getX()).get(),
                        renderInfo.parentWithMarginRef.y(double2OrHAlign.getY()).get()
                );
            }

            //ratio depends on the smallest
            double sx = renderInfo.allowedComponentSize.getX();
            double sy = renderInfo.allowedComponentSize.getY();
            if (renderInfo.preserveRatio && !NTxNodeType.IMAGE.equals(ctx.node().type())) {
                if (sx > sy) {
                    sx = sy;
                }
                if (sy > sx) {
                    sy = sx;
                }
                renderInfo.referenceComponentSize = new NTxDouble2(
                        sx,
                        sy
                );
            } else {
                renderInfo.referenceComponentSize = new NTxDouble2(
                        sx,
                        sy
                );
            }

        }
        return renderInfo;
    }

    public static NTxValueFontCache getNodeFontNoCache(NTxRendererContext ctx) {
        NTxValueFontCache renderInfo = new NTxValueFontCache();
        NElement e = NTxValueByType.getElement(ctx, NTxPropName.FONT_SIZE).orNull();
        NTxSizeRef sr = ctx.sizeRef();
        NOptional<Double> srpx = sr.x(e);
        NOptional<Double> srpy = sr.y(e);
        renderInfo.fontSize = NTxSize.ofElement(NTxValueByType.getElement(ctx, NTxPropName.FONT_SIZE).orNull());
        renderInfo.fontXSize = srpx.orElse(16.0);
        renderInfo.fontYSize = srpy.orElse(16.0);
        renderInfo.fontItalic = NTxValueByType.getBoolean(ctx, NTxPropName.FONT_ITALIC, "italic").orElse(false);
        renderInfo.fontStrike = NTxValueByType.getBoolean(ctx, NTxPropName.FONT_STRIKE, "strike").orElse(false);
        renderInfo.fontUnderline = NTxValueByType.getBoolean(ctx, NTxPropName.FONT_UNDERLINED, "underlined").orElse(false);
        renderInfo.fontBold = NTxValueByType.getBoolean(ctx, NTxPropName.FONT_BOLD, "bold").orElse(false);
        renderInfo.fontFamily = NTxValueByType.getStringOrName(ctx, NTxPropName.FONT_FAMILY).orElse("Serif");
        renderInfo.font = NTxFontBySizeResolver.INSTANCE.getFont(renderInfo.fontFamily, Font.PLAIN | (renderInfo.fontItalic ? Font.ITALIC : 0) | (renderInfo.fontBold ? Font.BOLD : 0),
                srpx.orElse(16.0),
                srpy.orElse(16.0),
                ctx.graphics()
        );


        NtxFontInfo f = new NtxFontInfo();
        f.size = renderInfo.fontSize;
        f.italic = renderInfo.fontItalic;
        f.bold = renderInfo.fontBold;
        f.family = renderInfo.fontFamily;
        f.letterSpacing = NTxValueByType.getDouble(ctx, NTxPropName.LETTER_SPACING).orNull();
        NTxValue fallback = NTxValue.of(ctx.computePropertyValue(NTxPropName.FONT_FALLBACK).orNull());
        String[] fallbackFamilies = fallback.asStringArrayOrString().orNull();
        if (fallbackFamilies != null && fallbackFamilies.length > 0) {
            f.fallback = List.of(fallbackFamilies);
        }
        renderInfo.fontInfo = f;
        return renderInfo;
    }

    public static NTxValueCommonCache getNodeCommonCache(NTxRendererContext ctx) {
        return ctx.node().getAndSetRenderCache(NTxValueCommonCache.class, AUTO_FORCE,
                () -> getNodeCommonNoCache(ctx)
        ).get();
    }

    public static NTxValueSizeCache getNodeSizeCache(NTxRendererContext ctx) {
        NTxBounds2D pb = ctx.parentBounds2D();
        NOptional<Object> cached = ctx.node().getRenderCache(NTxValueSizeCache.class.getName());
        if (cached.isPresent() && !AUTO_FORCE && !ctx.isSomeChange()) {
            NTxValueSizeCache c = (NTxValueSizeCache) cached.get();
            if (Objects.equals(c.lastParentBounds, pb)) {
                return c;
            }
        }
        NTxValueSizeCache fresh = getNodeSizeNoCache(ctx);
        fresh.lastParentBounds = pb;
        ctx.node().setRenderCache(NTxValueSizeCache.class.getName(), fresh);
        return fresh;
    }

    /**
     * Column and row gap in pixels from {@code col-gap} / {@code row-gap} over {@code gap}. Plain numbers are
     * percentages of {@code box}; units such as {@code px} are absolute. Never negative; {0, 0} when unset.
     */
    public static double[] getGaps(NTxRendererContext ctx, NTxBounds2D box) {
        NTxSizeRef sr = new NTxSizeRef(box.widthX(), box.widthY(),
                ctx.globalBounds2D().widthX(), ctx.globalBounds2D().widthY());
        NElement gap = ctx.computePropertyValue(NTxPropName.GAP).orNull();
        NElement col = ctx.computePropertyValue(NTxPropName.COL_GAP).orNull();
        NElement row = ctx.computePropertyValue(NTxPropName.ROW_GAP).orNull();
        double gx = col != null ? sr.x(col).orElse(0.0) : gap != null ? sr.x(gap).orElse(0.0) : 0;
        double gy = row != null ? sr.y(row).orElse(0.0) : gap != null ? sr.y(gap).orElse(0.0) : 0;
        return new double[]{Math.max(0, gx), Math.max(0, gy)};
    }

    public static NTxMargin getMargin(NTxRendererContext ctx) {
        NTxMargin m = getNodeSizeCache(ctx).margin;
        return m == null ? NTxMargin.ZERO : m;
    }

    public static NTxMargin getPadding(NTxRendererContext ctx) {
        NTxMargin p = getNodeSizeCache(ctx).padding;
        return p == null ? NTxMargin.ZERO : p;
    }

    public static NTxMargin parseMarginOrPadding(NElement elem, NTxSizeRef sr) {
        if (elem == null) {
            return NTxMargin.ZERO;
        }
        NOptional<NElement[]> d = NTxValue.of(elem).asElementArray();
        double left = 0;
        double top = 0;
        double right = 0;
        double bottom = 0;
        if (d.isPresent()) {
            NElement[] dd = d.get();
            switch (dd.length) {
                case 0: {
                    break;
                }
                case 1: {
                    double dv1 = sr.x(dd[0]).orElse(0.0);
                    double dv2 = sr.y(dd[0]).orElse(0.0);
                    left = dv1;
                    top = dv2;
                    right = dv1;
                    bottom = dv2;
                    break;
                }
                case 2: {
                    double dv1 = sr.x(dd[0]).orElse(0.0);
                    double dv2 = sr.y(dd[1]).orElse(0.0);
                    left = dv1;
                    top = dv2;
                    right = dv1;
                    bottom = dv2;
                    break;
                }
                case 3: {
                    double dv1 = sr.x(dd[0]).orElse(0.0);
                    double dv2 = sr.y(dd[1]).orElse(0.0);
                    double dv3 = sr.x(dd[2]).orElse(0.0);
                    left = dv1;
                    top = dv2;
                    right = dv3;
                    bottom = dv2;
                    break;
                }
                default: {
                    left = sr.x(dd[0]).orElse(0.0);
                    top = sr.y(dd[1]).orElse(0.0);
                    right = sr.x(dd[2]).orElse(0.0);
                    bottom = sr.y(dd[3]).orElse(0.0);
                    break;
                }
            }
        } else {
            double dv1 = sr.x(elem).orElse(0.0);
            double dv2 = sr.y(elem).orElse(0.0);
            left = dv1;
            top = dv2;
            right = dv1;
            bottom = dv2;
        }
        return new NTxMargin(left, top, right, bottom);
    }

    public static NTxValueFontCache getNodeFontCache(NTxRendererContext ctx) {
        return ctx.node().getAndSetRenderCache(NTxValueFontCache.class, AUTO_FORCE,
                () -> getNodeFontNoCache(ctx)
        ).get();
    }

    public static Font getFont(NTxRendererContext ctx) {
        return getNodeFontCache(ctx).font;
    }

    public static NtxFontInfo getFontInfo(NTxRendererContext ctx) {
        return getNodeFontCache(ctx).fontInfo;
    }

    public static NTxDouble2 getRoundCornerArcs(NTxRendererContext ctx) {
        return NTxValue.of(ctx.computePropertyValue(NTxPropName.ROUND_CORNER).orNull()).asDouble2OrDouble().orNull();
    }

    public static int getColSpan(NTxRendererContext ctx) {
        return (int) ctx.node().getAndSetRenderCache("colspan", AUTO_FORCE,
                () -> {
                    {
                        Integer i = NTxValueByType.getInt(ctx, NTxPropName.COLSPAN, "col-span", "colSpan").orElse(1);
                        if (i == null) {
                            return 1;
                        } else if (i <= 0) {
                            return 1;
                        } else {
                            return i;
                        }
                    }
                }
        ).get();
    }

    public static int getRowSpan(NTxRendererContext ctx) {
        return (int) ctx.node().getAndSetRenderCache("rowspan", AUTO_FORCE,
                () -> {
                    {
                        Integer i = NTxValueByType.getInt(ctx, NTxPropName.ROWSPAN, "row-span", "rowSpan").orElse(1);
                        if (i == null) {
                            return 1;
                        } else if (i <= 0) {
                            return 1;
                        } else {
                            return i;
                        }
                    }
                }
        ).get();
    }

    public static double getColWeight(NTxRendererContext ctx) {
        return (double) ctx.node().getAndSetRenderCache(NTxPropName.COLWEIGHT, AUTO_FORCE,
                () -> {
                    {
                        Double i = NTxValueByType.getDouble(ctx, NTxPropName.COLWEIGHT, "col-weight", "column-weight", "colWeight").orElse(0.0);
                        if (i == null || Double.isNaN(i) || Double.isInfinite(i)) {
                            return 0.0;
                        } else if (i <= 0) {
                            return 0.0;
                        } else {
                            return i;
                        }
                    }
                }
        ).get();
    }

    public static double getRowWeight(NTxRendererContext ctx) {
        return (double) ctx.node().getAndSetRenderCache(NTxPropName.ROWWEIGHT, AUTO_FORCE,
                () -> {
                    {
                        Double i = NTxValueByType.getDouble(ctx, NTxPropName.ROWWEIGHT, "row-weight", "rowWeight").orElse(0.0);
                        if (i == null || Double.isNaN(i) || Double.isInfinite(i)) {
                            return 0.0;
                        } else if (i <= 0) {
                            return 0.0;
                        } else {
                            return i;
                        }
                    }
                }
        ).get();
    }

    public static double getGridWeight(NTxRendererContext ctx) {
        return (double) ctx.node().getAndSetRenderCache(NTxPropName.GRID_WEIGHT, AUTO_FORCE,
                () -> {
                    Double i = NTxValueByType.getDouble(ctx, NTxPropName.GRID_WEIGHT, "gridWeight").orElse(0.0);
                    if (i == null || Double.isNaN(i) || Double.isInfinite(i) || i <= 0) {
                        return 0.0;
                    }
                    return i;
                }
        ).get();
    }

    public static double[] getColumnsWeight(NTxRendererContext ctx) {
        return NTxValueByType.getDoubleArray(ctx, NTxPropName.COLUMNS_WEIGHT, "columns-weight", "columnsWeight", "colWeights", "col-weights", "columnWeights", "columnsWeights", "cols-weight", "colsWeight").orNull();
    }

    public static double[] getRowsWeight(NTxRendererContext ctx) {
        return NTxValueByType.getDoubleArray(ctx, NTxPropName.ROWS_WEIGHT, "rows-weight", "rowsWeight", "rowWeights", "row-weights", "rowsWeights").orNull();
    }

    public static Boolean get3D(NTxRendererContext ctx) {
        return NTxValueByType.getBoolean(ctx, NTxPropName.THREED).orElse(false);
    }

    public static Boolean getRaised(NTxRendererContext ctx) {
        return NTxValueByType.getBoolean(ctx, NTxPropName.RAISED).orElse(false);
    }

    public static NOptional<NTxShadow> readStyleAsShadow(String s, NTxRendererContext ctx) {
        Object sv = ctx.computePropertyValue(s).orNull();
        NTxValue o = NTxValue.of(sv);
        NTxSizeRef sr = ctx.sizeRef();
        if (sv instanceof NElement && ((NElement) sv).isListContainer()) {
            NTxShadow shadow = new NTxShadow();
            for (Map.Entry<String, NTxValue> e : o.argsOrBodyMap().entrySet()) {
                switch (e.getKey()) {
                    case "distance":
                    case "shift":
                    case "origin": {
                        NOptional<NTxPoint2D> d = e.getValue().asPoint2DOrDouble();
                        if (d.isPresent()) {
                            shadow.setTranslation(NTxUtils.point2DasRelative(d.get(), sr));
                        } else {
                            //return (NOptional) d;
                        }
                        break;
                    }
                    case "radius": {
                        NOptional<Double> d = e.getValue().asDouble();
                        if (d.isPresent()) {
                            shadow.setRadius(d.get());
                        } else {
                            //return (NOptional) d;
                        }
                        break;
                    }
                    case "alpha": {
                        NOptional<Double> d = e.getValue().asDouble();
                        if (d.isPresent()) {
                            shadow.setAlpha(d.get());
                        } else {
                            //return (NOptional) d;
                        }
                        break;
                    }
                    case "shear": {
                        NOptional<NTxPoint2D> d = e.getValue().asPoint2DOrDouble();
                        if (d.isPresent()) {
                            shadow.setShear(NTxUtils.point2DasRelative(d.get(), sr));
                        } else {
                            //return (NOptional) d;
                        }
                        break;
                    }
                    case "zoom": {
                        NOptional<NTxPoint2D> d = e.getValue().asPoint2DOrDouble();
                        if (d.isPresent()) {
                            shadow.setZoom(NTxUtils.point2DasRelative(d.get(), sr));
                        } else {
                            //return (NOptional) d;
                        }
                        break;
                    }
                    case NTxPropName.COLOR: {
                        NOptional<Color> d = e.getValue().asColor();
                        if (d.isPresent()) {
                            shadow.setColor(d.get());
                        } else {
                            //return (NOptional) d;
                        }
                        break;
                    }
                    default: {
                        return NOptional.ofNamedEmpty("shadow");
                    }
                }
            }
            if (shadow.getTranslation() == null) {
                shadow.setTranslation(NTxUtils.point2DasRelative(new NTxPoint2D(1, 1), sr));
            }
            if (shadow.getRadius() <= 0) {
                shadow.setRadius(2);
            }
            return NOptional.of(shadow);
        }
        NOptional<Boolean> rb = NTxValue.of(sv).asBoolean();
        if (rb.isPresent()) {
            if (rb.get()) {
                NTxShadow ss = new NTxShadow();
                ss.setTranslation(NTxUtils.point2DasRelative(new NTxPoint2D(1, 1), sr));
                ss.setRadius(2);
                return NOptional.of(ss);
            }
        }
        NOptional<NTxPoint2D> rd = NTxValue.of(sv).asPoint2DOrDouble();
        if (rd.isPresent()) {
            NTxShadow ss = new NTxShadow();
            ss.setTranslation(NTxUtils.point2DasRelative(new NTxPoint2D(rd.get().getX(), rd.get().getY()), sr));
            ss.setRadius(2);
            return NOptional.of(ss);
        }
        return NOptional.ofNamedEmpty("shadow");
    }

    /**
     * Resolves the {@link NTxPropName#OVERFLOW} policy of the current node,
     * including the {@link NTxPropName#OVERFLOW_MARGIN} and
     * {@link NTxPropName#OVERFLOW_FADE} modifiers. Never returns {@code null};
     * an unset property resolves to {@link NTxOverflow#VISIBLE}.
     */
    public static NTxOverflow readStyleAsOverflow(NTxRendererContext ctx) {
        if (ctx == null) {
            return NTxOverflow.VISIBLE;
        }
        return readStyleAsOverflow(name -> ctx.computePropertyValue(name).orNull());
    }

    /** Same, from any source of computed property values (the layout check reads them through the engine). */
    public static NTxOverflow readStyleAsOverflow(java.util.function.Function<String, ?> props) {
        NTxOverflow.Mode mode = NTxOverflow.Mode.VISIBLE;
        Object sv = props.apply(NTxPropName.OVERFLOW);
        if (sv != null) {
            NTxValue v = NTxValue.of(sv);
            NOptional<Boolean> b = v.asBoolean();
            if (b.isPresent()) {
                mode = b.get() ? NTxOverflow.Mode.HIDDEN : NTxOverflow.Mode.VISIBLE;
            } else {
                NOptional<String> s = v.asStringOrName();
                if (s.isPresent()) {
                    mode = NTxOverflow.Mode.of(s.get());
                } else {
                    // a bare size is a shorthand for "hidden with that outer margin"
                    NOptional<Double> d = v.asDouble();
                    if (d.isPresent()) {
                        double m = d.get();
                        return new NTxOverflow(NTxOverflow.Mode.HIDDEN, m, m, m, m, 0, 0, 0, 0);
                    }
                }
            }
        }
        if (mode == NTxOverflow.Mode.VISIBLE) {
            return NTxOverflow.VISIBLE;
        }

        double[] margins = readOverflowSizes(props, NTxPropName.OVERFLOW_MARGIN);
        double[] fades = readOverflowSizes(props, NTxPropName.OVERFLOW_FADE);
        boolean marginSet = margins != null;
        boolean fadeSet = fades != null;
        if (margins == null) {
            margins = new double[]{0, 0, 0, 0};
        }
        if (fades == null) {
            fades = new double[]{0, 0, 0, 0};
        }

        double mt = margins[0];
        double mr = margins[1];
        double mb = margins[2];
        double ml = margins[3];

        if (mode == NTxOverflow.Mode.FADE) {
            double ft;
            double fr;
            double fb;
            double fl;
            if (fadeSet) {
                ft = fades[0];
                fr = fades[1];
                fb = fades[2];
                fl = fades[3];
            } else {
                // default the feather to the margin, or to a small band
                double d = marginSet ? Math.max(0, Math.max(Math.max(mt, mr), Math.max(mb, ml))) : 8;
                ft = fr = fb = fl = d;
            }
            if (!marginSet) {
                // by default the feather lives outside the bounds
                mt = ft;
                mr = fr;
                mb = fb;
                ml = fl;
            }
            return new NTxOverflow(NTxOverflow.Mode.FADE, mt, mr, mb, ml, ft, fr, fb, fl);
        }
        return new NTxOverflow(mode, mt, mr, mb, ml, 0, 0, 0, 0);
    }

    /**
     * Reads a 1/2/4-size property as top/right/bottom/left (CSS margin order).
     * Returns {@code null} when the property is absent.
     */
    private static double[] readOverflowSizes(java.util.function.Function<String, ?> props, String propName) {
        Object sv = props.apply(propName);
        if (sv == null) {
            return null;
        }
        NOptional<double[]> a = NTxValue.of(sv).asDoubleArrayOrDouble();
        if (!a.isPresent()) {
            return null;
        }
        double[] v = a.get();
        switch (v.length) {
            case 1:
                return new double[]{v[0], v[0], v[0], v[0]};
            case 2:
                return new double[]{v[0], v[1], v[0], v[1]};
            case 3:
                return new double[]{v[0], v[1], v[2], v[1]};
            default:
                return new double[]{v[0], v[1], v[2], v[3]};
        }
    }

    public static Paint getForegroundColor(NTxRendererContext ctx, boolean force) {
        Paint c = getNodeCommonCache(ctx).foregroundColor;
        if (force && c == null) {
            return Color.BLACK;
        }
        return c;
    }

    public static Paint getLineColor(NTxRendererContext ctx, boolean force) {
        Paint c = getNodeCommonCache(ctx).lineColor;
        if (force && c == null) {
            return Color.BLACK;
        }
        return c;
    }

    public static Paint resolveGridColor(NTxRendererContext ctx) {
        return NTxValueByType.getPaint(ctx, NTxPropName.GRID_COLOR).orElse(Color.BLACK);
    }

    public static Paint resolveBackgroundColor(NTxRendererContext ctx) {
        return getNodeCommonCache(ctx).backgroundColor;
    }

    public static Paint resolveLineColor(NTxRendererContext ctx, boolean force) {
        Paint c = getNodeCommonCache(ctx).lineColor;
        if (c != null) {
            return c;
        }
        return getForegroundColor(ctx, force);
    }

    public static Paint resolveContourColor(NTxRendererContext ctx, boolean force) {
        Paint c = getNodeCommonCache(ctx).contourColor;
        if (c != null) {
            return c;
        }
        return getForegroundColor(ctx, force);
    }

    public static boolean isDrawContour(NTxRendererContext ctx) {
        return getNodeCommonCache(ctx).drawContour;
    }

    public static boolean requireDrawGrid(NTxRendererContext ctx) {
        return NTxValueByType.getBoolean(ctx, NTxPropName.DRAW_GRID, "grid").orElse(false);
    }

    public static boolean requireFillBackground(NTxRendererContext ctx) {
        return getNodeCommonCache(ctx).fillBackground;
    }

    public static int getColumns(NTxRendererContext ctx) {
        return NTxValueByType.getInt(ctx, NTxPropName.COLUMNS, "cols").orElse(-1);
    }

    public static int getRows(NTxRendererContext ctx) {
        return NTxValueByType.getInt(ctx, NTxPropName.ROWS, "rows").orElse(-1);
    }

    public static boolean isDebug(NTxRendererContext ctx) {
        return /*true || */getDebugLevel(ctx) > 0;
    }

    public static int getDebugLevel(NTxRendererContext ctx) {
        return getNodeCommonCache(ctx).debugLevel;
    }

    public static Color getDebugColor(NTxRendererContext ctx) {
        return getNodeCommonCache(ctx).debugColor;
    }

    public static NOptional<NTxPoint2D> getStyleAsShadowDistance(Object sv, NTxRendererContext ctx) {
        NTxValue o = NTxValue.of(sv);
        double ww = ctx.parentBounds2D().widthX();
        double hh = ctx.parentBounds2D().widthY();
        if (o.isNumber()) {
            NOptional<Number> n = o.asNumber();
            if (n.isPresent()) {
                return NOptional.of(new NTxPoint2D(
                        n.get().doubleValue() / 100.0 * ww,
                        n.get().doubleValue() / 100.0 * hh
                ));
            }
        } else if (o.isBoolean()) {
            return NOptional.of(new NTxPoint2D(
                    1 / 100.0 * ww,
                    1 / 100.0 * hh
            ));
        } else {
            NOptional<NTxPoint2D> n = o.asPoint2D();
            if (n.isPresent()) {
                return NOptional.of(new NTxPoint2D(
                        n.get().getX() / 100.0 * ww,
                        n.get().getY() / 100.0 * hh
                ));
            }
        }
        return NOptional.ofNamedEmpty("shadow-distance");
    }
}
