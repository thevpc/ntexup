package net.thevpc.ntexup.extension.circuit;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.List;

/** Schematic symbols drawn in grid units around the part centre (ANSI style by default, IEC resistors on request). */
final class Symbols {
    private Symbols() {
    }

    static final List<String> KINDS = List.of("resistor", "capacitor", "inductor", "vsource", "battery", "vsine", "isource", "switch", "diode", "led", "zener",
            "npn", "pnp", "nmos", "pmos", "opamp", "transformer", "lamp", "motor", "fuse", "pot", "ground", "voltmeter", "ammeter",
            "and", "or", "not", "nand", "nor", "xor");

    static String canonical(String kind) {
        String k = kind.toLowerCase(java.util.Locale.ROOT).replace('_', '-');
        return switch (k) {
            case "res", "r" -> "resistor";
            case "cap", "c" -> "capacitor";
            case "ind", "coil", "l" -> "inductor";
            case "v", "vdc", "dc-source", "voltage-source" -> "vsource";
            case "ac", "vac", "sine-source" -> "vsine";
            case "i", "idc", "current-source" -> "isource";
            case "sw", "button" -> "switch";
            case "d" -> "diode";
            case "q-npn", "bjt", "bjt-npn" -> "npn";
            case "q-pnp", "bjt-pnp" -> "pnp";
            case "nfet", "n-mosfet" -> "nmos";
            case "pfet", "p-mosfet" -> "pmos";
            case "op-amp", "amplifier" -> "opamp";
            case "bulb", "light" -> "lamp";
            case "gnd", "earth" -> "ground";
            case "potentiometer", "rheostat" -> "pot";
            case "v-meter" -> "voltmeter";
            case "a-meter" -> "ammeter";
            default -> k;
        };
    }

    /** Draws {@code kind} at {@code cx, cy} with {@code u} pixels per grid unit, rotated by {@code rot} degrees. */
    static void draw(Graphics2D g0, String kind, double cx, double cy, double u, int rot, Color ink, Color fill, boolean iec, boolean closed,
                     double glow, double charge, String text) {
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.translate(cx, cy);
            g.rotate(Math.toRadians(rot));
            g.scale(u, u);
            g.setColor(ink);
            g.setStroke(new BasicStroke(0.07f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            body(g, kind, ink, fill, iec, closed, glow, charge, text, rot);
        } finally {
            g.dispose();
        }
    }

    private static void line(Graphics2D g, double x1, double y1, double x2, double y2) {
        g.draw(new Line2D.Double(x1, y1, x2, y2));
    }

    private static void body(Graphics2D g, String kind, Color ink, Color fill, boolean iec, boolean closed, double glow, double charge, String text, int rot) {
        switch (kind) {
            case "resistor", "lamp", "fuse", "pot" -> {
                if (kind.equals("lamp")) {
                    line(g, -1, 0, -0.5, 0);
                    line(g, 0.5, 0, 1, 0);
                    if (glow > 0) {
                        g.setColor(new Color(255, 200, 40, (int) (170 * Math.min(1, glow))));
                        g.fill(new Ellipse2D.Double(-0.95, -0.95, 1.9, 1.9));
                        g.setColor(ink);
                    }
                    g.draw(new Ellipse2D.Double(-0.5, -0.5, 1, 1));
                    line(g, -0.35, -0.35, 0.35, 0.35);
                    line(g, -0.35, 0.35, 0.35, -0.35);
                } else if (kind.equals("fuse")) {
                    line(g, -1, 0, -0.5, 0);
                    line(g, 0.5, 0, 1, 0);
                    g.draw(new Rectangle2D.Double(-0.5, -0.2, 1, 0.4));
                    line(g, -0.5, 0, 0.5, 0);
                } else {
                    if (iec) {
                        line(g, -1, 0, -0.5, 0);
                        line(g, 0.5, 0, 1, 0);
                        g.draw(new Rectangle2D.Double(-0.5, -0.2, 1, 0.4));
                    } else {
                        Path2D.Double z = new Path2D.Double();
                        z.moveTo(-1, 0);
                        z.lineTo(-0.7, 0);
                        double[] ys = {-0.28, 0.28, -0.28, 0.28, -0.28, 0.28};
                        for (int i = 0; i < ys.length; i++) {
                            z.lineTo(-0.7 + 0.2333 * (i + 0.5), ys[i]);
                        }
                        z.lineTo(0.7, 0);
                        z.lineTo(1, 0);
                        g.draw(z);
                    }
                    if (kind.equals("pot")) {
                        line(g, -0.4, -0.7, 0.4, -0.05);
                        Path2D.Double head = new Path2D.Double();
                        head.moveTo(0.4, -0.05);
                        head.lineTo(0.2, -0.12);
                        head.lineTo(0.3, -0.25);
                        head.closePath();
                        g.fill(head);
                    }
                }
            }
            case "capacitor" -> {
                line(g, -1, 0, -0.12, 0);
                line(g, 0.12, 0, 1, 0);
                if (charge > 0) {
                    g.setColor(new Color(ink.getRed(), ink.getGreen(), ink.getBlue(), (int) (90 * Math.min(1, charge))));
                    g.fill(new Rectangle2D.Double(-0.12, -0.45, 0.24, 0.9));
                    g.setColor(ink);
                }
                g.setStroke(new BasicStroke(0.12f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                line(g, -0.12, -0.45, -0.12, 0.45);
                line(g, 0.12, -0.45, 0.12, 0.45);
            }
            case "inductor" -> {
                line(g, -1, 0, -0.75, 0);
                line(g, 0.75, 0, 1, 0);
                for (int i = 0; i < 4; i++) {
                    g.draw(new Arc2D.Double(-0.75 + i * 0.375, -0.2, 0.375, 0.4, 0, 180, Arc2D.OPEN));
                }
            }
            case "vsource", "battery", "vsine", "isource", "voltmeter", "ammeter", "motor" -> {
                line(g, -1, 0, -0.5, 0);
                line(g, 0.5, 0, 1, 0);
                if (kind.equals("battery")) {
                    g.setStroke(new BasicStroke(0.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    line(g, -0.5, 0, -0.15, 0);
                    line(g, 0.15, 0, 0.5, 0);
                    line(g, -0.15, -0.4, -0.15, 0.4);
                    line(g, 0.15, -0.22, 0.15, 0.22);
                    plusMinus(g, ink, rot);
                    return;
                }
                g.setColor(fill);
                g.fill(new Ellipse2D.Double(-0.5, -0.5, 1, 1));
                g.setColor(ink);
                g.draw(new Ellipse2D.Double(-0.5, -0.5, 1, 1));
                switch (kind) {
                    case "vsource" -> plusMinus(g, ink, rot);
                    case "vsine" -> {
                        Path2D.Double s = new Path2D.Double();
                        s.moveTo(-0.3, 0);
                        s.curveTo(-0.2, -0.45, -0.05, -0.45, 0, 0);
                        s.curveTo(0.05, 0.45, 0.2, 0.45, 0.3, 0);
                        g.draw(s);
                    }
                    case "isource" -> {
                        line(g, -0.3, 0, 0.3, 0);
                        Path2D.Double h = new Path2D.Double();
                        h.moveTo(0.3, 0);
                        h.lineTo(0.1, -0.15);
                        h.lineTo(0.1, 0.15);
                        h.closePath();
                        g.fill(h);
                    }
                    default -> letter(g, ink, kind.equals("voltmeter") ? "V" : kind.equals("ammeter") ? "A" : "M", rot);
                }
            }
            case "switch" -> {
                line(g, -1, 0, -0.45, 0);
                line(g, 0.45, 0, 1, 0);
                g.fill(new Ellipse2D.Double(-0.5, -0.05, 0.1, 0.1));
                g.fill(new Ellipse2D.Double(0.4, -0.05, 0.1, 0.1));
                if (closed) {
                    line(g, -0.45, 0, 0.45, 0);
                } else {
                    line(g, -0.45, 0, 0.35, -0.42);
                }
            }
            case "diode", "led", "zener" -> {
                line(g, -1, 0, -0.3, 0);
                line(g, 0.3, 0, 1, 0);
                Path2D.Double tri = new Path2D.Double();
                tri.moveTo(-0.3, -0.35);
                tri.lineTo(-0.3, 0.35);
                tri.lineTo(0.3, 0);
                tri.closePath();
                g.setColor(kind.equals("led") && glow > 0 ? new Color(255, 190, 30, 70 + (int) (185 * Math.min(1, glow))) : fill);
                g.fill(tri);
                g.setColor(ink);
                g.draw(tri);
                if (kind.equals("zener")) {
                    Path2D.Double bar = new Path2D.Double();
                    bar.moveTo(0.15, -0.35);
                    bar.lineTo(0.3, -0.35);
                    bar.lineTo(0.3, 0.35);
                    bar.lineTo(0.45, 0.35);
                    g.draw(bar);
                } else {
                    line(g, 0.3, -0.35, 0.3, 0.35);
                }
                if (kind.equals("led")) {
                    for (int i = 0; i < 2; i++) {
                        double ox = -0.05 + i * 0.25;
                        line(g, ox, -0.45, ox + 0.3, -0.85);
                        Path2D.Double h = new Path2D.Double();
                        h.moveTo(ox + 0.3, -0.85);
                        h.lineTo(ox + 0.12, -0.8);
                        h.lineTo(ox + 0.25, -0.67);
                        h.closePath();
                        g.fill(h);
                    }
                    if (glow > 0) {
                        g.setColor(new Color(255, 190, 30, (int) (120 * Math.min(1, glow))));
                        g.fill(new Ellipse2D.Double(-0.75, -0.75, 1.5, 1.5));
                    }
                }
            }
            case "npn", "pnp" -> {
                g.draw(new Ellipse2D.Double(-0.55, -0.9, 1.8, 1.8));
                line(g, -1, 0, -0.2, 0);
                g.setStroke(new BasicStroke(0.12f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                line(g, -0.2, -0.5, -0.2, 0.5);
                g.setStroke(new BasicStroke(0.07f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                line(g, -0.2, -0.28, 1, -1);
                line(g, -0.2, 0.28, 1, 1);
                boolean n = kind.equals("npn");
                Path2D.Double h = new Path2D.Double();
                if (n) {
                    h.moveTo(0.8, 0.84);
                    h.lineTo(0.5, 0.72);
                    h.lineTo(0.66, 0.5);
                } else {
                    h.moveTo(0.0, 0.34);
                    h.lineTo(0.3, 0.4);
                    h.lineTo(0.12, 0.58);
                }
                h.closePath();
                g.fill(h);
            }
            case "nmos", "pmos" -> {
                line(g, -1, 0, -0.4, 0);
                g.setStroke(new BasicStroke(0.1f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                line(g, -0.4, -0.5, -0.4, 0.5);
                line(g, -0.15, -0.6, -0.15, -0.2);
                line(g, -0.15, -0.1, -0.15, 0.1);
                line(g, -0.15, 0.2, -0.15, 0.6);
                g.setStroke(new BasicStroke(0.07f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                line(g, -0.15, -0.45, 1, -0.45);
                line(g, 1, -0.45, 1, -1);
                line(g, -0.15, 0.45, 1, 0.45);
                line(g, 1, 0.45, 1, 1);
                line(g, -0.15, 0, 0.5, 0);
                line(g, 0.5, 0, 0.5, 0.45);
                Path2D.Double h = new Path2D.Double();
                if (kind.equals("nmos")) {
                    h.moveTo(-0.15, 0);
                    h.lineTo(0.1, -0.1);
                    h.lineTo(0.1, 0.1);
                } else {
                    h.moveTo(0.3, 0);
                    h.lineTo(0.05, -0.1);
                    h.lineTo(0.05, 0.1);
                }
                h.closePath();
                g.fill(h);
            }
            case "opamp" -> {
                Path2D.Double tri = new Path2D.Double();
                tri.moveTo(-1.4, -1.5);
                tri.lineTo(-1.4, 1.5);
                tri.lineTo(1.5, 0);
                tri.closePath();
                g.setColor(fill);
                g.fill(tri);
                g.setColor(ink);
                g.draw(tri);
                line(g, -2, -1, -1.4, -1);
                line(g, -2, 1, -1.4, 1);
                line(g, 1.5, 0, 2, 0);
                g.setStroke(new BasicStroke(0.06f));
                line(g, -1.15, -1, -0.8, -1);
                line(g, -0.975, -1.175, -0.975, -0.825);
                line(g, -1.15, 1, -0.8, 1);
            }
            case "transformer" -> {
                for (int side = -1; side <= 1; side += 2) {
                    double x0 = side * 0.45;
                    for (int i = 0; i < 4; i++) {
                        g.draw(new Arc2D.Double(x0 - 0.25, -1 + i * 0.5, 0.5, 0.5, side < 0 ? 270 : 90, 180, Arc2D.OPEN));
                    }
                    line(g, side * 1.0, -1, side * 0.45, -1);
                    line(g, side * 1.0, 1, side * 0.45, 1);
                }
                line(g, -0.12, -1, -0.12, 1);
                line(g, 0.12, -1, 0.12, 1);
            }
            case "ground" -> {
                line(g, 0, 0, 0, 0.3);
                line(g, -0.4, 0.3, 0.4, 0.3);
                line(g, -0.27, 0.45, 0.27, 0.45);
                line(g, -0.12, 0.6, 0.12, 0.6);
            }
            case "and", "nand", "or", "nor", "xor", "xnor", "not" -> gate(g, kind, ink, fill);
            default -> {
                g.draw(new RoundRectangle2D.Double(-0.7, -0.4, 1.4, 0.8, 0.2, 0.2));
                line(g, -1, 0, -0.7, 0);
                line(g, 0.7, 0, 1, 0);
            }
        }
    }

    private static void plusMinus(Graphics2D g, Color ink, int rot) {
        Graphics2D t = (Graphics2D) g.create();
        t.setStroke(new BasicStroke(0.05f));
        // plus on the first pin side (left), minus on the right, kept upright by the caller's rotation
        t.draw(new Line2D.Double(-0.85, -0.3, -0.65, -0.3));
        t.draw(new Line2D.Double(-0.75, -0.4, -0.75, -0.2));
        t.draw(new Line2D.Double(0.65, -0.3, 0.85, -0.3));
        t.dispose();
    }

    private static void letter(Graphics2D g, Color ink, String s, int rot) {
        Font f = g.getFont().deriveFont(Font.BOLD, 0.7f);
        Font old = g.getFont();
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        AffineTransform at = g.getTransform();
        g.rotate(-Math.toRadians(rot));
        g.drawString(s, (float) (-fm.stringWidth(s) / 2.0), (float) (fm.getAscent() * 0.35));
        g.setTransform(at);
        g.setFont(old);
    }

    private static void gate(Graphics2D g, String kind, Color ink, Color fill) {
        boolean not = kind.equals("not");
        String base = kind.startsWith("n") && !kind.equals("not") ? kind.substring(1) : kind.equals("xnor") ? "xor" : kind;
        boolean inverted = kind.equals("nand") || kind.equals("nor") || kind.equals("xnor") || not;
        Path2D.Double body = new Path2D.Double();
        double right = 1.35;
        switch (base) {
            case "and" -> {
                body.moveTo(-1.35, -1);
                body.lineTo(0, -1);
                body.curveTo(1.1, -1, 1.35, -0.4, right, 0);
                body.curveTo(1.35, 0.4, 1.1, 1, 0, 1);
                body.lineTo(-1.35, 1);
                body.closePath();
            }
            case "or", "xor" -> {
                body.moveTo(-1.35, -1);
                body.curveTo(-0.2, -1, 0.9, -0.8, right, 0);
                body.curveTo(0.9, 0.8, -0.2, 1, -1.35, 1);
                body.curveTo(-0.9, 0.4, -0.9, -0.4, -1.35, -1);
                body.closePath();
            }
            default -> {
                body.moveTo(-1.2, -0.8);
                body.lineTo(-1.2, 0.8);
                body.lineTo(1.0, 0);
                body.closePath();
                right = 1.0;
            }
        }
        g.setColor(fill);
        g.fill(body);
        g.setColor(ink);
        g.draw(body);
        if (base.equals("xor")) {
            Path2D.Double extra = new Path2D.Double();
            extra.moveTo(-1.6, -1);
            extra.curveTo(-1.15, -0.4, -1.15, 0.4, -1.6, 1);
            g.draw(extra);
        }
        double outX = right;
        if (inverted) {
            g.draw(new Ellipse2D.Double(right, -0.12, 0.24, 0.24));
            outX = right + 0.24;
        }
        line(g, outX, 0, 2, 0);
        if (not) {
            line(g, -2, 0, -1.2, 0);
        } else {
            line(g, -2, -0.5, -1.2, -0.5);
            line(g, -2, 0.5, -1.2, 0.5);
        }
    }
}
