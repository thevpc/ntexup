package net.thevpc.ntexup.extension.architecture;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.renderer.NTxReveal;
import net.thevpc.nuts.elem.NElement;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.util.List;
import java.util.Locale;

/**
 * {@code rules(title: "Edge firewall", header: ["#","Source","Dest","Port","Action"], data: [[1,"lan","dmz",443,"allow"], ...],
 * hits: [[3, 0], [5, 2]])}: a firewall rule list or routing table. {@code hits} pairs a click group with the row that
 * matches at that click; the row of the latest group reached is highlighted. An {@code allow}, {@code deny},
 * {@code drop} or {@code reject} cell is coloured.
 */
public class NTxRulesBuilder implements NTxNodeBuilder {
    public static final String RULES = "rules";

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(RULES)
                .parseParam().matchesNamedPair("title", "columns", "rows", "hits").then()
                .renderComponent(this::render);
    }

    private static NElement ev(NTxRendererContext ctx, String prop) {
        NElement e = ctx.computePropertyValue(prop).orNull();
        return e == null ? null : ctx.evalExpression(e).orElse(e);
    }

    private static String cell(NElement e) {
        if (e == null) {
            return "";
        }
        return e.isAnyString() || e.isName() ? e.asStringValue().orElse("") : e.toString().replace("\"", "");
    }

    private void render(NTxRendererContext ctx) {
        NTxBounds2D b = ctx.selfBounds2D();
        if (b == null || b.minX() == null || b.widthX() == null || b.widthX() < 40 || b.widthY() < 20 || ctx.isDry()) {
            return;
        }
        NElement cols = ev(ctx, "columns");
        NElement rows = ev(ctx, "rows");
        if (cols == null || rows == null || !cols.isAnyArray() || !rows.isAnyArray()) {
            return;
        }
        List<NElement> header = cols.asArray().get().children();
        List<NElement> body = rows.asArray().get().children();
        String title = NTxValue.of(ev(ctx, "title")).asStringOrName().orNull();
        Color accent = NTxValue.of(ctx.node().getPropertyValue("color").orNull()).asColor().orElse(new Color(0x2563eb));
        // the row to highlight: the one of the latest reached hit
        int hit = -1;
        NElement hits = ev(ctx, "hits");
        if (hits != null && hits.isAnyArray()) {
            for (NElement h : hits.asArray().get().children()) {
                List<NElement> pair = h.isAnyArray() ? h.asArray().get().children() : h.isAnyTuple() ? h.asTuple().get().params() : List.of();
                if (pair.size() >= 2) {
                    int group = (int) (double) NTxValue.of(pair.get(0)).asDoubleOrNumber().orElse(0.0);
                    int row = (int) (double) NTxValue.of(pair.get(1)).asDoubleOrNumber().orElse(-1.0);
                    if (NTxReveal.reached(ctx, group)) {
                        hit = row;
                    }
                }
            }
        }
        Color text = ctx.getForegroundColor(false) instanceof Color c ? c : new Color(0x1f2937);
        Graphics2D g = (Graphics2D) ctx.graphics().graphics2D().create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            double x = b.minX(), y = b.minY(), w = b.widthX(), h = b.widthY();
            int nRows = body.size() + 1 + (title != null ? 1 : 0);
            double fs = Math.max(6, Math.min(h / (Math.max(3, nRows) * 2.1), w / (header.size() * 6.5)));
            double rowH = Math.min(h / Math.max(3, nRows), fs * 2.2);
            Font base = g.getFont().deriveFont(Font.PLAIN, (float) fs);
            Font bold = base.deriveFont(Font.BOLD);
            g.setFont(bold);
            FontMetrics fmb = g.getFontMetrics();
            double[] colW = new double[header.size()];
            double total = 0;
            for (int c = 0; c < colW.length; c++) {
                double mw = fmb.stringWidth(cell(header.get(c)));
                g.setFont(base);
                FontMetrics fm = g.getFontMetrics();
                for (NElement r : body) {
                    List<NElement> cells = r.isAnyArray() ? r.asArray().get().children() : r.isAnyTuple() ? r.asTuple().get().params() : List.of();
                    if (c < cells.size()) {
                        mw = Math.max(mw, fm.stringWidth(cell(cells.get(c))));
                    }
                }
                colW[c] = mw + fs * 1.4;
                total += colW[c];
            }
            double scale = total > w ? w / total : 1;
            double cy = y;
            if (title != null) {
                g.setFont(bold.deriveFont((float) (fs * 1.15)));
                g.setColor(text);
                g.drawString(title, (float) x, (float) (cy + rowH * 0.7));
                cy += rowH;
            }
            // header
            g.setColor(accent);
            g.fill(new Rectangle2D.Double(x, cy, Math.min(w, total * scale), rowH));
            g.setFont(bold);
            g.setColor(Color.WHITE);
            double cx = x;
            for (int c = 0; c < colW.length; c++) {
                g.drawString(cell(header.get(c)), (float) (cx + fs * 0.7), (float) (cy + rowH * 0.5 + fmb.getAscent() * 0.4));
                cx += colW[c] * scale;
            }
            cy += rowH;
            for (int r = 0; r < body.size(); r++) {
                List<NElement> cells = body.get(r).isAnyArray() ? body.get(r).asArray().get().children()
                        : body.get(r).isAnyTuple() ? body.get(r).asTuple().get().params() : List.of();
                double rw = Math.min(w, total * scale);
                if (r == hit) {
                    g.setColor(new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 55));
                    g.fill(new Rectangle2D.Double(x, cy, rw, rowH));
                    g.setColor(accent);
                    g.setStroke(new BasicStroke((float) Math.max(1.5, fs * 0.15)));
                    g.draw(new Rectangle2D.Double(x + 1, cy + 1, rw - 2, rowH - 2));
                } else if (r % 2 == 1) {
                    g.setColor(new Color(0, 0, 0, 10));
                    g.fill(new Rectangle2D.Double(x, cy, rw, rowH));
                }
                cx = x;
                for (int c = 0; c < colW.length && c < cells.size(); c++) {
                    String t = cell(cells.get(c));
                    String low = t.toLowerCase(Locale.ROOT);
                    boolean allow = low.equals("allow") || low.equals("accept") || low.equals("permit");
                    boolean deny = low.equals("deny") || low.equals("drop") || low.equals("reject") || low.equals("block");
                    g.setFont(allow || deny || r == hit ? bold : base);
                    g.setColor(allow ? new Color(0x16a34a) : deny ? new Color(0xdc2626) : text);
                    g.drawString(t, (float) (cx + fs * 0.7), (float) (cy + rowH * 0.5 + g.getFontMetrics().getAscent() * 0.4));
                    cx += colW[c] * scale;
                }
                cy += rowH;
                g.setColor(new Color(0, 0, 0, 25));
                g.setStroke(new BasicStroke(0.8f));
                g.draw(new Line2D.Double(x, cy, x + Math.min(w, total * scale), cy));
            }
        } finally {
            g.dispose();
        }
    }
}
