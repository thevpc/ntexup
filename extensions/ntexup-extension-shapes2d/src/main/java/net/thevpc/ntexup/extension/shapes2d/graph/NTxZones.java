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
        String frame;
        String sublabel;
        String badge;
        Rectangle2D rect;
        int depth;
    }

    private static String str(NTxRendererContext ctx, NTxNode n, String prop) {
        NElement e = ctx.engine().<NElement>computePropertyValue(n, prop).orNull();
        return e == null ? null : NTxValue.of(e).asStringOrName().orNull();
    }

    static void paint(NTxRendererContext ctx, List<NTxNode> defs, String[] zoneOf, NTxBounds2D[] boxes, NTxBounds2D area, Map<String, double[]> zoneRectsByName) {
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
            z.frame = str(ctx, d, "frame");
            z.sublabel = str(ctx, d, "sublabel");
            z.badge = str(ctx, d, "badge");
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
        double pad = Math.min(area.widthX(), area.widthY()) * 0.015;
        double labelRoom = Math.min(area.widthX(), area.widthY()) * 0.030;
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
            double[] provided = zoneRectsByName == null ? null : zoneRectsByName.get(z.name);
            if (provided != null) {
                z.rect = new Rectangle2D.Double(provided[0], provided[1], provided[2] - provided[0], provided[3] - provided[1]);
            } else if (u != null) {
                boolean machineChild = false;
                for (Zone child : zones.values()) {
                    if (z.name.equals(child.parent) && isMachine(child)) {
                        machineChild = true;
                        break;
                    }
                }
                double headerRoom = isMachine(z) ? labelRoom * 1.15 : machineChild ? labelRoom * 0.75 : labelRoom * 0.90;
                z.rect = new Rectangle2D.Double(u.getX() - pad, u.getY() - pad - headerRoom, u.getWidth() + 2 * pad, u.getHeight() + 2 * pad + headerRoom);
            }
        }
        Graphics2D g0 = ctx.graphics().graphics2D();
        Graphics2D g = (Graphics2D) g0.create();
        try {
            List<Zone> outside = new ArrayList<>(zones.values());
            outside.sort((a, b) -> Integer.compare(a.depth, b.depth));
            for (Zone z : outside) {
                if (z.rect == null) {
                    continue;
                }
                if (isMachine(z)) {
                    paintMachineBox(g, z, pad, labelRoom);
                } else {
                    paintZoneBox(g, z, pad, labelRoom);
                }
            }
            for (Zone z : outside) {
                if (z.rect == null) {
                    continue;
                }
                if (isMachine(z)) {
                    paintMachineHeader(g, z, pad, labelRoom);
                } else {
                    paintZoneLabel(g, z, pad, labelRoom);
                }
            }
        } finally {
            g.dispose();
        }
    }

    private static boolean isMachine(Zone z) {
        return z.frame != null && !z.frame.isBlank();
    }

    private static void paintZoneBox(Graphics2D g, Zone z, double pad, double labelRoom) {
        double rad = pad * 1.4;
        RoundRectangle2D rr = new RoundRectangle2D.Double(z.rect.getX(), z.rect.getY(), z.rect.getWidth(), z.rect.getHeight(), rad, rad);
        g.setColor(new Color(z.color.getRed(), z.color.getGreen(), z.color.getBlue(), 22));
        g.fill(rr);
        float w = (float) Math.max(1, pad * 0.12);
        g.setColor(new Color(z.color.getRed(), z.color.getGreen(), z.color.getBlue(), 190));
        g.setStroke(new BasicStroke(w, BasicStroke.CAP_BUTT, BasicStroke.JOIN_ROUND, 10, new float[]{w * 5, w * 3}, 0));
        g.draw(rr);
    }

    private static void paintZoneLabel(Graphics2D g, Zone z, double pad, double labelRoom) {
        if (z.label != null && !z.label.isBlank()) {
            double fs = z.depth == 0 ? 0.73 : 0.60;
            Font f = g.getFont().deriveFont(Font.BOLD, (float) Math.max(6, labelRoom * fs));
            g.setFont(f);
            FontMetrics fm = g.getFontMetrics();
            g.setColor(new Color(Math.max(0, z.color.getRed() - 40), Math.max(0, z.color.getGreen() - 40), Math.max(0, z.color.getBlue() - 40)));
            g.drawString(z.label, (float) (z.rect.getX() + pad), (float) (z.rect.getY() + pad * 0.25 + fm.getAscent()));
        }
    }

    private static void paintMachineBox(Graphics2D g, Zone z, double pad, double labelRoom) {
        double rad = pad * 1.0;
        RoundRectangle2D rr = new RoundRectangle2D.Double(z.rect.getX(), z.rect.getY(), z.rect.getWidth(), z.rect.getHeight(), rad, rad);
        g.setColor(new Color(255, 255, 255, 240));
        g.fill(rr);
        float w = (float) Math.max(1, pad * 0.14);
        g.setColor(new Color(z.color.getRed(), z.color.getGreen(), z.color.getBlue(), 215));
        g.setStroke(new BasicStroke(w));
        g.draw(rr);
    }

    private static void paintMachineHeader(Graphics2D g, Zone z, double pad, double labelRoom) {
        Color dark = new Color(Math.max(0, z.color.getRed() - 55), Math.max(0, z.color.getGreen() - 55), Math.max(0, z.color.getBlue() - 55));
        double innerW = z.rect.getWidth() - 2 * pad;
        double tx = z.rect.getX() + pad;
        double y = z.rect.getY() + pad * 0.12;
        double badgeW = 0;
        Font bf = null;
        FontMetrics bfm = null;
        if (z.badge != null && !z.badge.isBlank()) {
            bf = g.getFont().deriveFont(Font.BOLD, (float) Math.max(5, labelRoom * 0.32));
            bfm = g.getFontMetrics(bf);
            badgeW = bfm.stringWidth(z.badge) + labelRoom * 0.30;
        }
        if (z.label != null && !z.label.isBlank()) {
            float fs = (float) Math.max(6, labelRoom * 0.50);
            Font f = g.getFont().deriveFont(Font.BOLD, fs);
            double maxW = innerW - (badgeW > 0 ? badgeW + labelRoom * 0.15 : 0);
            while (fs > 4.5f && g.getFontMetrics(f).stringWidth(z.label) > maxW) {
                fs -= 0.5f;
                f = g.getFont().deriveFont(Font.BOLD, fs);
            }
            g.setFont(f);
            FontMetrics fm = g.getFontMetrics();
            g.setColor(dark);
            g.drawString(z.label, (float) tx, (float) (y + fm.getAscent()));
            y += fm.getHeight() * 0.90;
        }
        if (z.sublabel != null && !z.sublabel.isBlank()) {
            float ss = (float) Math.max(5, labelRoom * 0.37);
            Font sf = g.getFont().deriveFont(Font.PLAIN, ss);
            while (ss > 4.0f && g.getFontMetrics(sf).stringWidth(z.sublabel) > innerW) {
                ss -= 0.4f;
                sf = g.getFont().deriveFont(Font.PLAIN, ss);
            }
            g.setFont(sf);
            FontMetrics sfm = g.getFontMetrics();
            g.setColor(new Color(75, 85, 99));
            g.drawString(z.sublabel, (float) tx, (float) (y + sfm.getAscent()));
        }
        if (bf != null) {
            double bh = bfm.getHeight() * 0.80;
            double bx = z.rect.getMaxX() - pad - badgeW;
            double by = z.rect.getY() + pad * 0.28;
            g.setColor(new Color(z.color.getRed(), z.color.getGreen(), z.color.getBlue(), 235));
            g.fill(new RoundRectangle2D.Double(bx, by, badgeW, bh, bh, bh));
            g.setFont(bf);
            g.setColor(Color.WHITE);
            g.drawString(z.badge, (float) (bx + labelRoom * 0.15), (float) (by + bfm.getAscent() * 0.75));
        }
    }

    private static Rectangle2D union(Rectangle2D a, Rectangle2D b) {
        return a == null ? b : a.createUnion(b);
    }
}
