package net.thevpc.ntexup.extension.architecture;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.node.NTxItem;
import net.thevpc.ntexup.api.document.node.NTxNode;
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
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * {@code sequence(of: "DNS lookup")}: the message sequence diagram of a {@code trace} declared in a {@code graph}
 * of the same page. One description gives the topology animation and this view; the messages appear on the same
 * clicks as the hops. {@code of} names the trace by its label or name; the first trace when omitted.
 */
public class NTxSequenceBuilder implements NTxNodeBuilder {
    public static final String SEQUENCE = "sequence";

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(SEQUENCE)
                .parseParam().matchesNamedPair("of").then()
                .parseParam().matchesStringOrName().storeName("of").ignoreDuplicates(true).then()
                .renderComponent(this::render);
    }

    /** A hop as the sequence needs it. */
    record Message(String from, String to, String text, boolean blocked, int group, Color color) {
    }

    private static String str(NTxRendererContext ctx, NTxNode n, String prop) {
        NElement e = ctx.engine().<NElement>computePropertyValue(n, prop).orNull();
        return e == null ? null : NTxValue.of(ctx.evalExpression(e).orElse(e)).asStringOrName().orNull();
    }

    private static String own(NTxRendererContext ctx, NTxNode n, String prop) {
        NElement e = n.getPropertyValue(prop).orNull();
        return e == null ? null : NTxValue.of(ctx.evalExpression(e).orElse(e)).asStringOrName().orNull();
    }

    static NTxNode root(NTxNode n) {
        NTxItem p = n;
        while (p.parent() != null) {
            p = p.parent();
        }
        return p instanceof NTxNode r ? r : n;
    }

    static void collect(NTxNode n, String type, List<NTxNode> out) {
        for (NTxNode c : n.children()) {
            if (type.equals(c.type())) {
                out.add(c);
            }
            collect(c, type, out);
        }
    }

    private void render(NTxRendererContext ctx) {
        NTxBounds2D b = ctx.selfBounds2D();
        if (b == null || b.minX() == null || b.widthX() == null || b.widthX() < 40 || b.widthY() < 40) {
            return;
        }
        String of = str(ctx, ctx.node(), "of");
        NTxNode trace = net.thevpc.ntexup.api.renderer.NTxPageScratch.get(ctx.session(), "trace:" + of, NTxNode.class);
        if (trace == null) {
            ctx.log(net.thevpc.nuts.text.NMsg.ofC("sequence: no trace named %s on this page before this sequence (declare the graph first)", of).asWarning(), ctx.source());
            return;
        }
        List<Message> messages = messages(ctx, trace);
        Map<String, NTxNode> vertices = new LinkedHashMap<>();
        for (Message m : messages) {
            for (String name : new String[]{m.from, m.to}) {
                NTxNode v = net.thevpc.ntexup.api.renderer.NTxPageScratch.get(ctx.session(), "vertex:" + name, NTxNode.class);
                if (v != null) {
                    vertices.put(name, v);
                }
            }
        }
        if (ctx.isDry()) {
            return;
        }
        paint(ctx, new Rectangle2D.Double(b.minX(), b.minY(), b.widthX(), b.widthY()), messages, vertices);
    }

    static List<Message> messages(NTxRendererContext ctx, NTxNode trace) {
        List<Message> out = new ArrayList<>();
        int step = (int) (double) NTxValue.of(ctx.engine().<NElement>computePropertyValue(trace, "step").orNull()).asDoubleOrNumber().orElse(1.0);
        String accent = own(ctx, trace, "color");
        Color base = accent == null ? new Color(0x2563eb) : NTxValue.of(NElement.ofString(accent)).asColor().orElse(new Color(0x2563eb));
        int k = 0;
        for (NTxNode hop : trace.children()) {
            if (!"hop".equals(hop.type())) {
                continue;
            }
            String from = str(ctx, hop, "from");
            String to = str(ctx, hop, "to");
            if (from == null || to == null) {
                continue;
            }
            String text = str(ctx, hop, "text");
            if (text == null) {
                text = str(ctx, hop, "label");
            }
            String result = str(ctx, hop, "result");
            boolean blocked = result != null && (result.equalsIgnoreCase("blocked") || result.equalsIgnoreCase("timeout") || result.equalsIgnoreCase("denied"));
            String reason = str(ctx, hop, "reason");
            if (blocked && reason != null) {
                text = (text == null ? "" : text + " ") + reason;
            }
            String hopAccent = own(ctx, hop, "color");
            Color c = blocked ? new Color(0xdc2626) : hopAccent != null ? NTxValue.of(NElement.ofString(hopAccent)).asColor().orElse(base) : base;
            int g = (int) (double) NTxValue.of(ctx.engine().<NElement>computePropertyValue(hop, "step").orNull()).asDoubleOrNumber().orElse((double) (step + k));
            out.add(new Message(from, to, text == null ? "" : text, blocked, g, c));
            k++;
        }
        return out;
    }

    private void paint(NTxRendererContext ctx, Rectangle2D box, List<Message> messages, Map<String, NTxNode> vertices) {
        Graphics2D g = (Graphics2D) ctx.graphics().graphics2D().create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            List<String> actors = new ArrayList<>();
            for (Message m : messages) {
                if (!actors.contains(m.from)) {
                    actors.add(m.from);
                }
                if (!actors.contains(m.to)) {
                    actors.add(m.to);
                }
            }
            if (actors.isEmpty()) {
                return;
            }
            Color text = ctx.getForegroundColor(false) instanceof Color c ? c : new Color(0x1f2937);
            double colW = box.getWidth() / actors.size();
            double headH = Math.min(box.getHeight() * 0.28, colW * 0.9);
            double fs = Math.max(6, Math.min(box.getHeight() / Math.max(6, messages.size() + 3) * 0.55, colW * 0.14));
            // lifelines and heads
            for (int i = 0; i < actors.size(); i++) {
                String name = actors.get(i);
                NTxNode v = vertices.get(name);
                String kind = v == null ? null : str(ctx, v, "kind");
                String label = v == null ? name : str(ctx, v, "label");
                double cx = box.getX() + colW * (i + 0.5);
                double hw = Math.min(colW * 0.8, headH * 1.1);
                Rectangle2D head = new Rectangle2D.Double(cx - hw / 2, box.getY(), hw, headH);
                NTxArchNodeBuilder.paint(g, head, kind == null ? "server" : kind, label == null ? name : label, null, null, false, "up",
                        ArchIcons.accent(kind), text, Color.WHITE);
                g.setColor(new Color(text.getRed(), text.getGreen(), text.getBlue(), 90));
                float w = (float) Math.max(1, fs * 0.08);
                g.setStroke(new BasicStroke(w, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10, new float[]{w * 4, w * 3}, 0));
                g.draw(new Line2D.Double(cx, box.getY() + headH, cx, box.getMaxY()));
            }
            double top = box.getY() + headH + fs * 1.2;
            double step = (box.getMaxY() - top) / Math.max(1, messages.size());
            Font font = g.getFont().deriveFont(Font.BOLD, (float) fs);
            g.setFont(font);
            FontMetrics fm = g.getFontMetrics();
            for (int i = 0; i < messages.size(); i++) {
                Message m = messages.get(i);
                if (!NTxReveal.reached(ctx, m.group)) {
                    continue;
                }
                double y = top + step * (i + 0.5);
                double x1 = box.getX() + colW * (actors.indexOf(m.from) + 0.5);
                double x2 = box.getX() + colW * (actors.indexOf(m.to) + 0.5);
                g.setColor(m.color);
                g.setStroke(new BasicStroke((float) Math.max(1.5, fs * 0.16), BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND,
                        10, m.blocked ? new float[]{(float) (fs * 0.5), (float) (fs * 0.35)} : null, 0));
                if (x1 == x2) {
                    double loop = colW * 0.18;
                    g.draw(new Line2D.Double(x1, y - step * 0.15, x1 + loop, y - step * 0.15));
                    g.draw(new Line2D.Double(x1 + loop, y - step * 0.15, x1 + loop, y + step * 0.15));
                    g.draw(new Line2D.Double(x1 + loop, y + step * 0.15, x1, y + step * 0.15));
                    x2 = x1;
                    y += 0;
                } else {
                    g.draw(new Line2D.Double(x1, y, x2, y));
                    double dir = Math.signum(x2 - x1);
                    Path2D.Double head = new Path2D.Double();
                    double hl = fs * 0.9;
                    head.moveTo(x2, y);
                    head.lineTo(x2 - dir * hl, y - hl * 0.45);
                    head.lineTo(x2 - dir * hl, y + hl * 0.45);
                    head.closePath();
                    g.fill(head);
                }
                String t = (m.blocked ? "✖ " : "") + m.text;
                double tx = (x1 + x2) / 2 - fm.stringWidth(t) / 2.0;
                g.setColor(text);
                g.drawString(t, (float) tx, (float) (y - fs * 0.45));
            }
        } finally {
            g.dispose();
        }
    }
}
