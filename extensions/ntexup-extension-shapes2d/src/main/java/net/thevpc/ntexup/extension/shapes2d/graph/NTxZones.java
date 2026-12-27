package net.thevpc.ntexup.extension.shapes2d.graph;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.document.node.NTxNode;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.nuts.elem.NElement;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Draws {@code zone} boxes behind the vertices that belong to them; a zone with a {@code parent} lies inside it. */
final class NTxZones {
    private NTxZones() {
    }

    private static final Color[] DEFAULTS = {new Color(0x2563eb), new Color(0xd97706), new Color(0x16a34a), new Color(0x7c3aed), new Color(0xdc2626), new Color(0x0891b2)};

    private static final class Zone {
        String name;
        String label;
        Color color;
        String parent;
        Rectangle2D rect;
        int depth;
    }

    private static String str(NTxRendererContext ctx, NTxNode n, String prop) {
        NElement e = ctx.engine().<NElement>computePropertyValue(n, prop).orNull();
        return e == null ? null : NTxValue.of(e).asStringOrName().orNull();
    }

    static void paint(NTxRendererContext ctx, List<NTxNode> defs, String[] zoneOf, NTxBounds2D[] boxes, NTxBounds2D area) {
        Map<String, Zone> zones = new LinkedHashMap<>();
        int i = 0;
        for (NTxNode d : defs) {
            Zone z = new Zone();
            z.name = d.name();
            if (z.name == null) {
                continue;
            }
            z.label = str(ctx, d, "label");
            z.parent = str(ctx, d, "parent");
            NElement c = d.getPropertyValue("color").orNull(); // the zone's own colour, not the inherited text colour
            z.color = c == null ? null : NTxValue.of(c).asColor().orNull();
            if (z.color == null) {
                z.color = DEFAULTS[i % DEFAULTS.length];
            }
            zones.put(z.name, z);
            i++;
        }
        // members: a vertex's zone (declared or not) always exists
        for (String zn : zoneOf) {
            if (zn != null && !zones.containsKey(zn)) {
                Zone z = new Zone();
                z.name = zn;
                z.label = zn;
                z.color = DEFAULTS[zones.size() % DEFAULTS.length];
                zones.put(zn, z);
            }
        }
        if (zones.isEmpty()) {
            return;
        }
        double pad = Math.min(area.widthX(), area.widthY()) * 0.02;
        double labelRoom = Math.min(area.widthX(), area.widthY()) * 0.035;
        // depth, then rects from the inside out
        for (Zone z : zones.values()) {
            int d = 0;
            for (Zone p = z; p.parent != null && zones.containsKey(p.parent) && d < 8; p = zones.get(p.parent)) {
                d++;
            }
            z.depth = d;
        }
        List<Zone> inside = new ArrayList<>(zones.values());
        inside.sort((a, b) -> Integer.compare(b.depth, a.depth));
        for (Zone z : inside) {
            Rectangle2D u = null;
            for (int v = 0; v < zoneOf.length; v++) {
                if (z.name.equals(zoneOf[v])) {
                    u = union(u, new Rectangle2D.Double(boxes[v].minX(), boxes[v].minY(), boxes[v].widthX(), boxes[v].widthY()));
                }
            }
            for (Zone child : zones.values()) {
                if (z.name.equals(child.parent) && child.rect != null) {
                    u = union(u, child.rect);
                }
            }
            if (u != null) {
                z.rect = new Rectangle2D.Double(u.getX() - pad, u.getY() - pad - labelRoom, u.getWidth() + 2 * pad, u.getHeight() + 2 * pad + labelRoom);
            }
        }
        Graphics2D g = ctx.graphics().graphics2D();
        List<Zone> outside = new ArrayList<>(zones.values());
        outside.sort((a, b) -> Integer.compare(a.depth, b.depth));
        for (Zone z : outside) {
            if (z.rect == null) {
                continue;
            }
            double rad = pad * 1.4;
            RoundRectangle2D rr = new RoundRectangle2D.Double(z.rect.getX(), z.rect.getY(), z.rect.getWidth(), z.rect.getHeight(), rad, rad);
            g.setColor(new Color(z.color.getRed(), z.color.getGreen(), z.color.getBlue(), 22));
            g.fill(rr);
            float w = (float) Math.max(1, pad * 0.12);
            g.setColor(new Color(z.color.getRed(), z.color.getGreen(), z.color.getBlue(), 190));
            g.setStroke(new BasicStroke(w, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10, new float[]{w * 5, w * 3}, 0));
            g.draw(rr);
            if (z.label != null && !z.label.isBlank()) {
                Font f = g.getFont().deriveFont(Font.BOLD, (float) Math.max(6, labelRoom * 0.75));
                g.setFont(f);
                FontMetrics fm = g.getFontMetrics();
                g.setColor(new Color(Math.max(0, z.color.getRed() - 40), Math.max(0, z.color.getGreen() - 40), Math.max(0, z.color.getBlue() - 40)));
                g.drawString(z.label, (float) (z.rect.getX() + pad), (float) (z.rect.getY() + pad * 0.4 + fm.getAscent()));
            }
        }
    }

    private static Rectangle2D union(Rectangle2D a, Rectangle2D b) {
        return a == null ? b : a.createUnion(b);
    }
}
