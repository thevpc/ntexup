package net.thevpc.ntexup.extension.architecture;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.renderer.NTxReveal;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NObjectElementBuilder;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;

/**
 * {@code node(kind: firewall, name: "fw", label: "Edge firewall", state: up)}: one architecture or network
 * component (stencil + label, optional {@code place: (x, y)} to pin it inside a {@code graph}) with a state ring: {@code up}, {@code active}, {@code degraded}, {@code down},
 * {@code blocked} or {@code unknown}. {@code then-state} with {@code then-step} changes the state at a click.
 */
public class NTxArchNodeBuilder implements NTxNodeBuilder {
    public static final String NODE = "node";

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(NODE)
                .parseParam().matchesNamedPair("kind", "label", "state", "then-state", "then-step", "badge", "sublabel", "encrypted", "place", "label-size", "sublabel-size", "badge-size").then()
                .parseParam().matchesStringOrName().storeName("label").ignoreDuplicates(true).then()
                .renderComponent(this::render);
    }

    private static String str(NTxRendererContext ctx, String name) {
        NElement e = ctx.computePropertyValue(name).orNull();
        return e == null ? null : NTxValue.of(ctx.evalExpression(e).orElse(e)).asStringOrName().orNull();
    }

    /** The state after applying {@code then-state} when its step was reached. */
    static String state(NTxRendererContext ctx) {
        String s = str(ctx, "state");
        String then = str(ctx, "then-state");
        if (then != null && !then.isBlank()) {
            int step = (int) (double) NTxValue.of(ctx.computePropertyValue("then-step").orNull()).asDoubleOrNumber().orElse(1.0);
            if (NTxReveal.reached(ctx, step)) {
                return then;
            }
        }
        return s == null ? "up" : s;
    }

    void render(NTxRendererContext ctx) {
        NTxBounds2D b = ctx.selfBounds2D();
        if (b == null || b.minX() == null || b.widthX() == null || b.widthX() <= 2 || b.widthY() <= 2) {
            return;
        }
        String kind = str(ctx, "kind");
        String label = str(ctx, "label");
        String state = state(ctx).toLowerCase(Locale.ROOT);
        String sub = str(ctx, "sublabel");
        String badge = str(ctx, "badge");
        double labelSize = scale(ctx, "label-size");
        double subSize = scale(ctx, "sublabel-size");
        double badgeSize = scale(ctx, "badge-size");
        boolean encrypted = NTxValue.of(ctx.computePropertyValue("encrypted").orNull()).asBoolean().orElse(false);
        Color accent = NTxValue.of(ctx.node().getPropertyValue("color").orNull()).asColor().orNull(); // the ring colour; inherited text colour is not used
        if (accent == null) {
            accent = ArchIcons.accent(kind);
        }
        ctx.renderDump().ifPresent(d -> {
            NObjectElementBuilder ob = NElement.ofObjectBuilder("node");
            ob.add("kind", NElement.ofString(ArchIcons.canonical(kind)));
            ob.add("state", NElement.ofString(state));
            if (label != null) {
                ob.add("label", NElement.ofString(label));
            }
            d.dump(ctx, "node", ob.build());
        });
        if (ctx.isDry()) {
            return;
        }
        paint(ctx.graphics().graphics2D(), new Rectangle2D.Double(b.minX(), b.minY(), b.widthX(), b.widthY()),
                kind, label, sub, badge, encrypted, state, accent, foreground(ctx), background(ctx), labelSize, subSize, badgeSize);
    }

    /** A text size factor ({@code badge-size:0.8} shrinks to 80% of the automatic size); 1 when absent. */
    private static double scale(NTxRendererContext ctx, String name) {
        double v = NTxValue.of(ctx.computePropertyValue(name).orNull()).asDoubleOrNumber().orElse(1.0);
        return v > 0 ? v : 1.0;
    }

    private static Color foreground(NTxRendererContext ctx) {
        return ctx.getForegroundColor(false) instanceof Color c ? c : new Color(0x1f2937);
    }

    private static Color background(NTxRendererContext ctx) {
        Color c = NTxValue.of(ctx.computePropertyValue("background-color").orNull()).asColor().orNull();
        return c != null ? c : Color.WHITE;
    }

    static Color stateColor(String state, Color accent) {
        return switch (state) {
            case "active" -> new Color(0x16a34a);
            case "degraded" -> new Color(0xd97706);
            case "down", "blocked" -> new Color(0xdc2626);
            case "unknown" -> new Color(0x6b7280);
            default -> accent;
        };
    }

    /** Pure drawing, shared with the tests and the sequence and text-topology views. */
    static void paint(Graphics2D g0, Rectangle2D box, String kind, String label, String sub, String badge, boolean encrypted,
                      String state, Color accent, Color text, Color cardBg) {
        paint(g0, box, kind, label, sub, badge, encrypted, state, accent, text, cardBg, 1, 1, 1);
    }

    /**
     * The three size factors scale the label, sublabel and badge text. Whatever the factor, a text that would
     * overflow the card is shrunk until it fits.
     */
    static void paint(Graphics2D g0, Rectangle2D box, String kind, String label, String sub, String badge, boolean encrypted,
                      String state, Color accent, Color text, Color cardBg, double labelSize, double subSize, double badgeSize) {
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            double w = box.getWidth(), h = box.getHeight();
            double u = Math.min(w, h);
            Color ring = stateColor(state, accent);
            boolean dim = "down".equals(state) || "unknown".equals(state);
            // card
            double r = u * 0.12;
            RoundRectangle2D card = new RoundRectangle2D.Double(box.getX() + 1, box.getY() + 1, w - 2, h - 2, r, r);
            g.setColor(new Color(cardBg.getRed(), cardBg.getGreen(), cardBg.getBlue(), 245));
            g.fill(card);
            float bw = (float) Math.max(1.2, u * ("active".equals(state) ? 0.045 : 0.03));
            if ("active".equals(state)) {
                g.setColor(new Color(ring.getRed(), ring.getGreen(), ring.getBlue(), 60));
                g.setStroke(new BasicStroke(bw * 3));
                g.draw(card);
            }
            g.setColor(ring);
            if ("down".equals(state) || "unknown".equals(state)) {
                g.setStroke(new BasicStroke(bw, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10, new float[]{bw * 3, bw * 2}, 0));
            } else {
                g.setStroke(new BasicStroke(bw));
            }
            g.draw(card);
            // text sizes
            boolean hasLabel = label != null && !label.isBlank();
            double fs = Math.max(5, Math.min(h * 0.17, w * 0.14)) * labelSize;
            Font base = g.getFont().deriveFont(Font.BOLD, (float) fs);
            g.setFont(base);
            FontMetrics fm = g.getFontMetrics();
            String shownLabel = label;
            while (hasLabel && fm.stringWidth(shownLabel) > w * 0.92 && fs > 4) {
                fs -= 0.5;
                base = base.deriveFont((float) fs);
                g.setFont(base);
                fm = g.getFontMetrics();
            }
            double textH = hasLabel ? fm.getHeight() : 0;
            double sfs = fs * 0.78 * subSize;
            Font subFont = base.deriveFont(Font.PLAIN, (float) sfs);
            FontMetrics fms = g.getFontMetrics(subFont);
            while (sub != null && fms.stringWidth(sub) > w * 0.92 && sfs > 3) {
                sfs -= 0.5;
                subFont = base.deriveFont(Font.PLAIN, (float) sfs);
                fms = g.getFontMetrics(subFont);
            }
            if (sub != null && !sub.isBlank()) {
                textH += fms.getHeight();
            }
            double pad = u * 0.08;
            double iconSize = Math.max(6, Math.min(w - 2 * pad, h - 2 * pad - textH) * 0.92);
            double ix = box.getX() + (w - iconSize) / 2;
            double iy = box.getY() + pad + (h - 2 * pad - textH - iconSize) / 2;
            Color ink = dim ? new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), 90) : accent;
            Color tint = new Color(accent.getRed(), accent.getGreen(), accent.getBlue(), dim ? 18 : 40);
            ArchIcons.draw(g, kind, ix, iy, iconSize, ink, tint);
            // state overlays
            if ("blocked".equals(state)) {
                double d = iconSize * 0.9;
                double cx = ix + iconSize / 2, cy = iy + iconSize / 2;
                g.setColor(new Color(0xdc2626));
                g.setStroke(new BasicStroke((float) Math.max(1.5, iconSize * 0.09)));
                g.draw(new Ellipse2D.Double(cx - d / 2, cy - d / 2, d, d));
                g.draw(new Line2D.Double(cx - d * 0.35, cy + d * 0.35, cx + d * 0.35, cy - d * 0.35));
            } else if ("down".equals(state)) {
                double cx = ix + iconSize * 0.84, cy = iy + iconSize * 0.16, rr = iconSize * 0.16;
                g.setColor(new Color(0xdc2626));
                g.fill(new Ellipse2D.Double(cx - rr, cy - rr, 2 * rr, 2 * rr));
                g.setColor(Color.WHITE);
                g.setStroke(new BasicStroke((float) Math.max(1.2, rr * 0.35)));
                g.draw(new Line2D.Double(cx - rr * 0.45, cy - rr * 0.45, cx + rr * 0.45, cy + rr * 0.45));
                g.draw(new Line2D.Double(cx - rr * 0.45, cy + rr * 0.45, cx + rr * 0.45, cy - rr * 0.45));
            } else if ("degraded".equals(state)) {
                double cx = ix + iconSize * 0.84, cy = iy + iconSize * 0.16, rr = iconSize * 0.16;
                g.setColor(new Color(0xd97706));
                g.fill(new Ellipse2D.Double(cx - rr, cy - rr, 2 * rr, 2 * rr));
                g.setColor(Color.WHITE);
                g.setFont(base.deriveFont(Font.BOLD, (float) (rr * 1.5)));
                FontMetrics fe = g.getFontMetrics();
                g.drawString("!", (float) (cx - fe.stringWidth("!") / 2.0), (float) (cy + fe.getAscent() * 0.36));
            }
            if (encrypted) {
                double lw = iconSize * 0.26;
                double lx = ix + iconSize - lw * 0.7, ly = iy + iconSize - lw * 0.9;
                g.setColor(new Color(0x16a34a));
                g.fill(new RoundRectangle2D.Double(lx, ly + lw * 0.35, lw, lw * 0.75, 3, 3));
                g.setStroke(new BasicStroke((float) Math.max(1, lw * 0.14)));
                g.draw(new java.awt.geom.Arc2D.Double(lx + lw * 0.2, ly, lw * 0.6, lw * 0.7, 0, 180, java.awt.geom.Arc2D.OPEN));
            }
            // labels
            double ty = box.getY() + h - pad - (sub != null && !sub.isBlank() ? fms.getHeight() : 0);
            if (hasLabel) {
                g.setFont(base);
                g.setColor(text);
                g.drawString(shownLabel, (float) (box.getCenterX() - fm.stringWidth(shownLabel) / 2.0), (float) (ty - fm.getDescent()));
            }
            if (sub != null && !sub.isBlank()) {
                g.setFont(subFont);
                g.setColor(new Color(text.getRed(), text.getGreen(), text.getBlue(), 170));
                g.drawString(sub, (float) (box.getCenterX() - fms.stringWidth(sub) / 2.0), (float) (box.getY() + h - pad - fms.getDescent()));
            }
            if (badge != null && !badge.isBlank()) {
                double bfs = fs * 0.7 * badgeSize;
                Font bf = base.deriveFont(Font.BOLD, (float) bfs);
                g.setFont(bf);
                FontMetrics fb = g.getFontMetrics();
                while (fb.stringWidth(badge) + bfs * 1.0 > w * 0.9 && bfs > 3) {
                    bfs -= 0.5;
                    bf = base.deriveFont(Font.BOLD, (float) bfs);
                    g.setFont(bf);
                    fb = g.getFontMetrics();
                }
                double bwid = fb.stringWidth(badge) + bfs;
                double bhei = fb.getHeight() * 0.95;
                double bx = box.getMaxX() - bwid - pad * 0.4;
                double by = box.getY() + pad * 0.4;
                g.setColor(ring);
                g.fill(new RoundRectangle2D.Double(bx, by, bwid, bhei, bhei, bhei));
                g.setColor(Color.WHITE);
                g.drawString(badge, (float) (bx + bfs * 0.5), (float) (by + fb.getAscent() * 0.95));
            }
        } finally {
            g.dispose();
        }
    }
}
