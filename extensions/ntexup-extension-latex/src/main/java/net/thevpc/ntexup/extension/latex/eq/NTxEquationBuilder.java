/*
 * Click nbfs://nbhost/SystemFileSystem/Templates/Licenses/license-default.txt to change this license
 * Click nbfs://nbhost/SystemFileSystem/Templates/Classes/Class.java to edit this template
 */
package net.thevpc.ntexup.extension.latex.eq;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.elem2d.NTxDouble2;
import net.thevpc.ntexup.api.document.elem2d.NTxMargin;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.document.node.NTxNodeType;
import net.thevpc.ntexup.api.document.style.NTxPropName;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.eval.NTxValueByName;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.document.NTxSizeRequirements;
import net.thevpc.ntexup.api.renderer.NTxGraphics;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.renderer.text.*;
import net.thevpc.ntexup.api.util.NTxUtils;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.nuts.util.NStringUtils;
import org.scilab.forge.jlatexmath.TeXConstants;
import org.scilab.forge.jlatexmath.TeXFormula;
import org.scilab.forge.jlatexmath.TeXIcon;

import java.awt.*;
import java.awt.geom.Rectangle2D;
import java.util.List;

/**
 * @author vpc
 */
public class NTxEquationBuilder implements NTxNodeBuilder {

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(NTxNodeType.EQUATION)
                .alias("equation")
                .parseParam().matchesNamedPair(NTxPropName.VALUE,NTxPropName.FILE).then()
                .parseParam().matchesAnyNonPair().storeFirstMissingName(NTxPropName.VALUE).then()
                .renderComponent(this::renderMain)
                .renderText()
                .buildText((text, options, rendererContext, builder) -> buildText(text, options, rendererContext, builder))
                .parseTokens(this::parseTokens)
                .startSeparators("\\(")
                .end()
                .sizeRequirements(this::sizeRequirements)
                .selfBounds2D(this::selfBounds);
    }


    public NTxSizeRequirements sizeRequirements(NTxRendererContext rendererContext) {
        NTxBounds2D s = rendererContext.selfBounds2D();
        NTxBounds2D bb = rendererContext.parentBounds2D();
        return new NTxSizeRequirements(
                s.widthX(),
                Math.max(bb.widthX(), s.widthX()),
                s.widthX(),
                s.widthY(),
                Math.max(bb.widthY(), s.widthY()),
                s.widthY()
        );
    }

    public NTxBounds2D selfBounds(NTxRendererContext rendererContext) {
        return precompute(rendererContext).selfBounds();
    }

    private record EquationLayout(NTxBounds2D selfBounds, TeXIcon icon, double x, double y, boolean error) {
    }

    private EquationLayout precompute(NTxRendererContext ctx) {
        return ctx.node().getAndSetRenderCache(EquationLayout.class, ctx.isSomeChange(), () -> layout(ctx)).get();
    }

    private EquationLayout layout(NTxRendererContext ctx) {
        NTxNode node = ctx.node();
        NElement value = ctx.evalExpression(node.getPropertyValue(NTxPropName.VALUE).orNull()).orNull();
        String text = NTxValue.of(value).asStringOrName().orElse("");
        String tex = NExtendedLatexMathBuilder.normalizeTex(NStringUtils.strip(ctx.engine().tools().trimBloc(text)));
        if (tex.isEmpty()) {
            return new EquationLayout(ctx.defaultSelfBounds2D(), null, 0, 0, false);
        }

        TeXFormula formula;
        boolean error = false;
        try {
            formula = new TeXFormula(tex);
        } catch (Exception ex) {
            error = true;
            formula = new TeXFormula("?error?");
            ctx.log(NMsg.ofC("error evaluating latex formula %s : %s", tex, ex), NTxUtils.sourceOf(node));
        }
        NTxTextOptions options = new NTxTextOptions();
        options.defaultFont = NTxValueByName.getFontInfo(ctx);
        options.sr = ctx.sizeRef();
        Font font = options.resolveFont(ctx.graphics());
        TeXIcon icon = formula.createTeXIcon(TeXConstants.STYLE_DISPLAY, font.getSize());
        icon.setInsets(new Insets(0, 0, 0, 0));

        NTxMargin padding = NTxValueByName.getPadding(ctx);
        if (padding == null) {
            padding = NTxMargin.ZERO;
        }
        double naturalWidth = padding.getLeft() + icon.getIconWidth() + padding.getRight();
        double naturalHeight = padding.getTop() + icon.getIconHeight() + padding.getBottom();
        NTxTextDimensions dimensions = NTxTextDimensions.resolve(ctx);
        double width = dimensions.width().orElse(naturalWidth);
        double height = dimensions.height().orElse(naturalHeight);
        NTxBounds2D bounds = ctx.selfBounds2D(new NTxDouble2(width, height), null);
        double freeWidth = Math.max(0, width - naturalWidth);
        double offset = switch (NTxValueByName.getTextAlign(ctx)) {
            case CENTER -> freeWidth / 2;
            case RIGHT -> freeWidth;
            default -> 0;
        };
        return new EquationLayout(bounds, icon, bounds.minX() + padding.getLeft() + offset,
                bounds.minY() + padding.getTop(), error);
    }

    public void renderMain(NTxRendererContext ctx) {
        if (ctx.isDry()) {
            return;
        }
        EquationLayout layout = precompute(ctx);
        NTxBounds2D bounds = layout.selfBounds();
        NTxGraphics g = ctx.graphics();
        if (layout.icon() == null) {
            if (ctx.applyBackgroundColor()) {
                g.fillRect(bounds);
            }
            return;
        }
        ctx.paintBackground(bounds);
        if (layout.error()) {
            g.setColor(Color.RED);
            g.fillRect(bounds);
        }
        layout.icon().setForeground(ctx.colorFromPaint(ctx.getForegroundColor(true)).orElse(Color.BLACK));
        layout.icon().paintIcon(null, g.graphics2D(), (int) layout.x(), (int) layout.y());
        ctx.paintBorderLine(bounds);
    }

    private void buildText(String text, NTxTextOptions options, NTxRendererContext rendererContext, NTxTextRendererBuilder builder) {
        if (!text.isEmpty()) {
            NTxRichTextToken r = new NTxRichTextToken(
                    NTxRichTextTokenType.IMAGE_PAINTER,
                    text
            );
            options=options.copy();
            if(options.defaultFont==null){
                options.defaultFont=NTxValueByName.getFontInfo(rendererContext);
            }
            if(options.sr==null){
                options.sr=rendererContext.sizeRef();
            }
            Font font = options.resolveFont(rendererContext.graphics());
            r.imagePainter = this.createLatex(text, font.getSize(), options, rendererContext);
            NTxDouble2 size = r.imagePainter.size();
            r.bounds = new Rectangle2D.Double(0, 0, size.getX(), size.getY());
            r.ascent = r.imagePainter.baseline();
            r.descent = Math.max(0, size.getY() - r.ascent);
            builder.currRow().addToken(r);
        }
    }

    private List<NTxTextToken> parseTokens(NTxTextRendererFlavorParseContext rendererContext, NTxNodeBuilderContext buildContext) {
        return rendererContext.parseDefault(buildContext.idAndAliases(), new String[]{
                "\\(", "\\)"
        }, s -> {
            NExtendedLatexMathBuilder sb = new NExtendedLatexMathBuilder();
            sb.append(s);
            sb.flush();
            return sb.toString();
        });
    }

    public NTxTextRendererBuilder.ImagePainter createLatex(String tex, double fontSize, NTxTextOptions options, NTxRendererContext ctx) {
        tex = NExtendedLatexMathBuilder.normalizeTex(tex);
        TeXFormula formula;
        boolean error = false;
        try {
            formula = new TeXFormula(tex);
        } catch (Exception ex) {
            error = true;
            formula = new TeXFormula("?error?");
            ctx.log(NMsg.ofC("error evaluating latex formula %s : %s", tex, ex), ctx.source());
        }
        float size = (float) (fontSize);
        TeXIcon icon = formula.createTeXIcon(TeXConstants.STYLE_TEXT, size);
        icon.setInsets(new Insets(0, 0, 0, 0));
        Color fg = NTxUtils.paintAsColor(NTxUtils.resolveForegroundColor(options, ctx));
        if (fg == null) {
            fg = NTxUtils.paintAsColor(ctx.getForegroundColor(true));
        }
        if (fg == null) {
            fg = Color.BLACK;
        }
        Color finalForegroundColor = fg;
        return new NTxTextRendererBuilder.ImagePainter() {
            @Override
            public void paint(NTxGraphics g, double x, double y) {
                icon.setForeground(finalForegroundColor);
                icon.paintIcon(null, g.graphics2D(), (int) x, (int) y);
            }

            public NTxDouble2 size() {
                return new NTxDouble2(icon.getIconWidth(), icon.getIconHeight());
            }

            @Override
            public double baseline() {
                return icon.getIconHeight() - icon.getIconDepth();
            }
        };
    }
}
