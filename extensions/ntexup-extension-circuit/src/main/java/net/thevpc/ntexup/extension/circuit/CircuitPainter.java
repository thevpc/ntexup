package net.thevpc.ntexup.extension.circuit;

import net.thevpc.ntexup.api.util.NTxColorMaps;
import net.thevpc.ntexup.extension.circuit.sim.Circuit;
import net.thevpc.ntexup.extension.circuit.sim.Element;
import net.thevpc.ntexup.extension.circuit.sim.Solution;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Draws a circuit: wires from the nets, symbols, current as moving dots, voltage as colour, lamps that glow, meters. */
final class CircuitPainter {
    /** Look and what to show. */
    static final class Look {
        Color ink = new Color(0x1f2937);
        Color accent = new Color(0x2563eb);
        boolean iec;
        boolean showValues = true;
        boolean showVoltages;
        boolean colorByVoltage;
        boolean dots = true;
        /** nets drawn emphasised, with the currents of their pins (Kirchhoff's current law) */
        final java.util.Set<String> highlight = new java.util.HashSet<>();
        double fontScale = 1;
    }

    private static final class Pin {
        final int part, pin;
        final double x, y;

        Pin(int part, int pin, double x, double y) {
            this.part = part;
            this.pin = pin;
            this.x = x;
            this.y = y;
        }
    }

    /** A wire between two pins of one net, with the pins on the far side of it (for the current it carries). */
    static final class Wire {
        String net;
        double[] xs, ys; // route in grid units
        List<Pin> subtree = new ArrayList<>();
        double[] disp; // cumulative displacement in grid units per step
        double[] current; // current along the wire, per step (positive from first point to last)
    }

    private final CircuitModel model;
    private final CircuitRun run;
    private final Look look;
    final List<Wire> wires = new ArrayList<>();
    private double[] bounds; // minx, miny, maxx, maxy in grid units
    private double vmax = 1e-9;
    private double imax = 1e-12;

    CircuitPainter(CircuitModel model, CircuitRun run, Look look) {
        this.model = model;
        this.run = run;
        this.look = look;
        buildWires();
        computeScales();
    }

    private void buildWires() {
        double minx = Double.MAX_VALUE, miny = Double.MAX_VALUE, maxx = -Double.MAX_VALUE, maxy = -Double.MAX_VALUE;
        Map<String, List<Pin>> nets = new LinkedHashMap<>();
        for (int pi = 0; pi < model.parts.size(); pi++) {
            Part p = model.parts.get(pi);
            double[][] pins = p.pins();
            for (int k = 0; k < pins.length; k++) {
                nets.computeIfAbsent(netKey(p.nets[k]), n -> new ArrayList<>()).add(new Pin(pi, k, pins[k][0], pins[k][1]));
                minx = Math.min(minx, pins[k][0]);
                maxx = Math.max(maxx, pins[k][0]);
                miny = Math.min(miny, pins[k][1]);
                maxy = Math.max(maxy, pins[k][1]);
            }
            minx = Math.min(minx, p.x - 1);
            maxx = Math.max(maxx, p.x + 1);
            miny = Math.min(miny, p.y - 1);
            maxy = Math.max(maxy, p.y + 1);
        }
        bounds = new double[]{minx - 0.8, miny - 1.1, maxx + 0.8, maxy + 1.1};
        for (Map.Entry<String, List<Pin>> net : nets.entrySet()) {
            List<Pin> pins = net.getValue();
            if (pins.size() < 2) {
                continue;
            }
            // Prim: grow a tree from the first pin by Manhattan distance
            List<Pin> in = new ArrayList<>();
            in.add(pins.get(0));
            List<Pin> rest = new ArrayList<>(pins.subList(1, pins.size()));
            Map<Pin, Pin> parent = new HashMap<>();
            List<Pin> order = new ArrayList<>();
            order.add(pins.get(0));
            while (!rest.isEmpty()) {
                double best = Double.MAX_VALUE;
                Pin bp = null, bq = null;
                for (Pin q : rest) {
                    for (Pin t : in) {
                        double d = Math.abs(q.x - t.x) + Math.abs(q.y - t.y);
                        if (d < best) {
                            best = d;
                            bp = q;
                            bq = t;
                        }
                    }
                }
                parent.put(bp, bq);
                in.add(bp);
                order.add(bp);
                rest.remove(bp);
            }
            for (Pin child : order.subList(1, order.size())) {
                Pin par = parent.get(child);
                Wire w = new Wire();
                w.net = net.getKey();
                Part part = model.parts.get(par.part);
                boolean verticalFirst = part.rot % 180 != 0;
                if (par.x == child.x || par.y == child.y) {
                    w.xs = new double[]{par.x, child.x};
                    w.ys = new double[]{par.y, child.y};
                } else if (verticalFirst) {
                    w.xs = new double[]{par.x, par.x, child.x};
                    w.ys = new double[]{par.y, child.y, child.y};
                } else {
                    w.xs = new double[]{par.x, child.x, child.x};
                    w.ys = new double[]{par.y, par.y, child.y};
                }
                // pins of the subtree below child
                collect(child, parent, order, w.subtree);
                wires.add(w);
            }
        }
    }

    private static void collect(Pin root, Map<Pin, Pin> parent, List<Pin> all, List<Pin> out) {
        out.add(root);
        for (Pin p : all) {
            if (parent.get(p) == root) {
                collect(p, parent, all, out);
            }
        }
    }

    private static String netKey(String n) {
        String l = n.toLowerCase(Locale.ROOT);
        return l.equals("gnd") || l.equals("ground") || l.isEmpty() ? "0" : n;
    }

    private void computeScales() {
        Solution s = run.solution;
        for (double[] row : s.voltage) {
            for (double v : row) {
                vmax = Math.max(vmax, Math.abs(v));
            }
        }
        int steps = s.steps();
        for (Wire w : wires) {
            w.current = new double[steps];
            for (Pin p : w.subtree) {
                Part part = model.parts.get(p.part);
                if (part.element < 0) {
                    continue;
                }
                double[] cin = s.pinCurrent[part.element][p.pin];
                for (int k = 0; k < steps; k++) {
                    w.current[k] += cin[k];
                }
            }
            for (double c : w.current) {
                imax = Math.max(imax, Math.abs(c));
            }
        }
        // cumulative displacement along each wire, in grid units, over the play clock
        double dtPlay = run.timed() ? run.play / Math.max(1, steps - 1) : 0;
        for (Wire w : wires) {
            w.disp = new double[steps];
            for (int k = 1; k < steps; k++) {
                w.disp[k] = w.disp[k - 1] + speed(w.current[k]) * dtPlay;
            }
        }
    }

    /** Dot speed in grid units per play second for a current. */
    private double speed(double i) {
        double a = Math.abs(i) / imax;
        if (a < 0.004) {
            return 0;
        }
        return Math.signum(i) * (0.35 + 1.4 * Math.sqrt(a));
    }

    // ---------------------------------------------------------------- painting

    void paint(Graphics2D g0, Rectangle2D box, int step, double clock, boolean animate) {
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
            double gw = bounds[2] - bounds[0], gh = bounds[3] - bounds[1];
            double u = Math.min(box.getWidth() / gw, box.getHeight() / gh);
            double ox = box.getX() + (box.getWidth() - gw * u) / 2 - bounds[0] * u;
            double oy = box.getY() + (box.getHeight() - gh * u) / 2 - bounds[1] * u;
            Solution s = run.solution;
            step = Math.max(0, Math.min(step, s.steps() - 1));
            float wireW = (float) Math.max(1.2, u * 0.07);
            // highlighted nets sit under the wires
            for (Wire w : wires) {
                if (look.highlight.contains(w.net)) {
                    g.setColor(new Color(look.accent.getRed(), look.accent.getGreen(), look.accent.getBlue(), 70));
                    g.setStroke(new BasicStroke(wireW * 4.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                    Path2D.Double halo = new Path2D.Double();
                    for (int i = 0; i < w.xs.length; i++) {
                        if (i == 0) {
                            halo.moveTo(ox + w.xs[i] * u, oy + w.ys[i] * u);
                        } else {
                            halo.lineTo(ox + w.xs[i] * u, oy + w.ys[i] * u);
                        }
                    }
                    g.draw(halo);
                }
            }
            // wires
            for (Wire w : wires) {
                Color c = look.ink;
                if (look.colorByVoltage) {
                    double v = s.voltage[model.circuit.node(w.net)][step];
                    c = NTxColorMaps.at("coolwarm", 0.5 + 0.5 * v / vmax);
                }
                g.setColor(c);
                g.setStroke(new BasicStroke(wireW, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
                Path2D.Double path = new Path2D.Double();
                for (int i = 0; i < w.xs.length; i++) {
                    double x = ox + w.xs[i] * u, y = oy + w.ys[i] * u;
                    if (i == 0) {
                        path.moveTo(x, y);
                    } else {
                        path.lineTo(x, y);
                    }
                }
                g.draw(path);
            }
            // junction dots where three or more wires of a net meet
            Map<String, Integer> touch = new HashMap<>();
            for (Wire w : wires) {
                for (int e = 0; e < 2; e++) {
                    int idx = e == 0 ? 0 : w.xs.length - 1;
                    touch.merge(w.net + "@" + w.xs[idx] + "," + w.ys[idx], 1, Integer::sum);
                }
            }
            g.setColor(look.ink);
            for (Map.Entry<String, Integer> t : touch.entrySet()) {
                if (t.getValue() >= 3) {
                    String[] xy = t.getKey().substring(t.getKey().indexOf('@') + 1).split(",");
                    double x = ox + Double.parseDouble(xy[0]) * u, y = oy + Double.parseDouble(xy[1]) * u;
                    g.fill(new Ellipse2D.Double(x - u * 0.09, y - u * 0.09, u * 0.18, u * 0.18));
                }
            }
            // symbols
            for (int pi = 0; pi < model.parts.size(); pi++) {
                paintPart(g, model.parts.get(pi), ox, oy, u, step, s);
            }
            // current: moving dots and a direction arrow
            if (look.dots) {
                for (Wire w : wires) {
                    paintCurrent(g, w, ox, oy, u, step, animate);
                }
            }
            for (String net : look.highlight) {
                paintKcl(g, net, ox, oy, u, step, s);
            }
            if (look.showVoltages) {
                paintVoltages(g, ox, oy, u, step, s);
            }
        } finally {
            g.dispose();
        }
    }

    private void paintCurrent(Graphics2D g, Wire w, double ox, double oy, double u, int step, boolean animate) {
        double i = w.current[step];
        if (Math.abs(i) / imax < 0.004) {
            return;
        }
        double len = 0;
        double[] seg = new double[w.xs.length - 1];
        for (int k = 0; k < seg.length; k++) {
            seg[k] = Math.hypot(w.xs[k + 1] - w.xs[k], w.ys[k + 1] - w.ys[k]);
            len += seg[k];
        }
        if (len < 1e-9) {
            return;
        }
        double spacing = 0.55;
        double phase = animate ? w.disp[step] : 0;
        phase = ((phase % spacing) + spacing) % spacing;
        double r = Math.max(2.6, u * 0.1);
        g.setColor(look.accent);
        for (double d = phase; d < len; d += spacing) {
            double[] p = along(w, seg, d);
            g.fill(new Ellipse2D.Double(ox + p[0] * u - r, oy + p[1] * u - r, 2 * r, 2 * r));
        }
        // a direction arrow in the middle of the wire: in static output it is the only sign of the direction
        double[] mid = along(w, seg, len / 2);
        double[] ahead = along(w, seg, Math.min(len, len / 2 + 0.05)), behind = along(w, seg, Math.max(0, len / 2 - 0.05));
        double dx = (ahead[0] - behind[0]) * Math.signum(i), dy = (ahead[1] - behind[1]) * Math.signum(i);
        double n = Math.hypot(dx, dy);
        if (len > 0.9 && n > 1e-9) {
            dx /= n;
            dy /= n;
            double a = u * 0.17, cx = ox + mid[0] * u, cy = oy + mid[1] * u;
            Path2D.Double head = new Path2D.Double();
            head.moveTo(cx + dx * a, cy + dy * a);
            head.lineTo(cx - dx * a - dy * a * 0.7, cy - dy * a + dx * a * 0.7);
            head.lineTo(cx - dx * a + dy * a * 0.7, cy - dy * a - dx * a * 0.7);
            head.closePath();
            g.setColor(look.accent.darker());
            g.fill(head);
        }
    }

    private static double[] along(Wire w, double[] seg, double d) {
        double acc = 0;
        for (int k = 0; k < seg.length; k++) {
            if (d <= acc + seg[k] || k == seg.length - 1) {
                double t = seg[k] == 0 ? 0 : Math.min(1, (d - acc) / seg[k]);
                return new double[]{w.xs[k] + (w.xs[k + 1] - w.xs[k]) * t, w.ys[k] + (w.ys[k + 1] - w.ys[k]) * t};
            }
            acc += seg[k];
        }
        return new double[]{w.xs[0], w.ys[0]};
    }

    private void paintPart(Graphics2D g, Part p, double ox, double oy, double u, int step, Solution s) {
        double cx = ox + p.x * u, cy = oy + p.y * u;
        boolean closed = p.closed;
        double glow = 0, charge = 0;
        if (p.element >= 0) {
            Element e = model.circuit.elements.get(p.element);
            double t = run.timeAt(step);
            if (p.kind.equals("switch")) {
                closed = e.closedAt(t);
            }
            double cur = Math.abs(s.pinCurrent[p.element][0][step]);
            double vv = Math.abs(volt(s, p, 0, step) - volt(s, p, 1, step));
            if (p.kind.equals("lamp") || p.kind.equals("motor")) {
                double pw = cur * vv;
                double nominal = e.param("p", 0);
                glow = nominal > 0 ? pw / nominal : Math.min(1, Math.sqrt(pw / Math.max(1e-12, peakPower(p))));
            } else if (p.kind.equals("led")) {
                glow = Math.min(1, cur / 0.01);
            } else if (p.kind.equals("capacitor")) {
                double vmaxC = 0;
                for (double v : s.voltage[p.element >= 0 ? e.pins[0] : 0]) {
                    vmaxC = Math.max(vmaxC, Math.abs(v));
                }
                charge = Math.min(1, vv / Math.max(1e-9, vmax));
            }
        }
        if (p.state != null && p.state.equals("on")) {
            glow = 1;
        }
        Color fill = new Color(0xf8fafc);
        Symbols.draw(g, p.kind, cx, cy, u, p.rot, look.ink, fill, look.iec, closed, glow, charge, null);
        paintLabels(g, p, cx, cy, u, step, s);
    }

    private double peakPower(Part p) {
        double peak = 1e-12;
        Solution s = run.solution;
        for (int k = 0; k < s.steps(); k++) {
            peak = Math.max(peak, Math.abs(s.pinCurrent[p.element][0][k]) * Math.abs(volt(s, p, 0, k) - volt(s, p, 1, k)));
        }
        return peak;
    }

    private double volt(Solution s, Part p, int pin, int step) {
        return s.voltage[model.circuit.node(p.nets[pin])][step];
    }

    private void paintLabels(Graphics2D g, Part p, double cx, double cy, double u, int step, Solution s) {
        if (p.kind.equals("ground")) {
            return;
        }
        Font base = g.getFont().deriveFont(Font.PLAIN, (float) Math.max(7, u * 0.36 * look.fontScale));
        g.setFont(base);
        FontMetrics fm = g.getFontMetrics();
        List<String> lines = new ArrayList<>();
        String head = p.label != null ? p.label : p.name;
        if (look.showValues && p.valueText != null && !p.valueText.isBlank()) {
            head = head + " " + p.valueText;
        }
        lines.add(head);
        if (p.kind.equals("voltmeter") && p.element >= 0) {
            lines.add(fmt(volt(s, p, 0, step) - volt(s, p, 1, step), "V"));
        } else if (p.kind.equals("ammeter") && p.element >= 0) {
            lines.add(fmt(s.pinCurrent[p.element][0][step], "A"));
        }
        boolean vertical = p.rot % 180 != 0;
        double reach = p.kind.equals("opamp") ? 1.7 : p.kind.equals("transformer") ? 1.2 : p.kind.equals("not") || p.kind.equals("and") || p.kind.equals("or") ? 1.1 : 0.75;
        g.setColor(look.ink);
        for (int i = 0; i < lines.size(); i++) {
            String t = lines.get(i);
            double tx, ty;
            if (vertical) {
                tx = cx + u * (reach + 0.1);
                ty = cy + fm.getAscent() / 2.0 - 1 + (i - (lines.size() - 1) / 2.0) * fm.getHeight();
            } else {
                tx = cx - fm.stringWidth(t) / 2.0;
                ty = cy - u * (reach + 0.12) + i * fm.getHeight();
            }
            g.drawString(t, (float) tx, (float) ty);
        }
    }

    /** Beside a highlighted net: what each pin takes from it, and that it adds up to zero. */
    private void paintKcl(Graphics2D g, String net, double ox, double oy, double u, int step, Solution s) {
        List<String> lines = new ArrayList<>();
        double x = 0, y = 0;
        double sum = 0;
        boolean found = false;
        for (Part p : model.parts) {
            if (p.element < 0) {
                continue;
            }
            double[][] pins = p.pins();
            for (int k = 0; k < p.nets.length; k++) {
                if (netKey(p.nets[k]).equals(netKey(net))) {
                    double i = s.pinCurrent[p.element][k][step];
                    sum += i;
                    lines.add(p.name + " " + (i >= 0 ? "+" : "-") + Circuit.format(Math.abs(i)) + "A");
                    if (!found) {
                        x = pins[k][0];
                        y = pins[k][1];
                        found = true;
                    }
                }
            }
        }
        if (!found) {
            return;
        }
        Font f = g.getFont().deriveFont(Font.BOLD, (float) Math.max(7, u * 0.3 * look.fontScale));
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        lines.add("ΣI = " + (Math.abs(sum) < 1e-9 ? "0" : Circuit.format(sum) + "A"));
        double bx = ox + x * u + u * 0.3, by = oy + y * u + u * 0.5;
        double w = 0;
        for (String l : lines) {
            w = Math.max(w, fm.stringWidth(l));
        }
        g.setColor(new Color(255, 255, 255, 220));
        g.fill(new Rectangle2D.Double(bx - 3, by - fm.getAscent(), w + 8, fm.getHeight() * lines.size() + 4));
        g.setColor(look.accent.darker());
        for (int i = 0; i < lines.size(); i++) {
            g.drawString(lines.get(i), (float) bx, (float) (by + i * fm.getHeight()));
        }
    }

    private void paintVoltages(Graphics2D g, double ox, double oy, double u, int step, Solution s) {
        g.setFont(g.getFont().deriveFont(Font.BOLD, (float) Math.max(7, u * 0.32 * look.fontScale)));
        FontMetrics fm = g.getFontMetrics();
        java.util.Set<String> seen = new java.util.HashSet<>();
        for (Wire w : wires) {
            if (w.net.equals("0") || !seen.add(w.net)) {
                continue;
            }
            double v = s.voltage[model.circuit.node(w.net)][step];
            double x = ox + w.xs[0] * u, y = oy + w.ys[0] * u;
            String t = w.net + " " + fmt(v, "V");
            g.setColor(new Color(255, 255, 255, 190));
            g.fill(new Rectangle2D.Double(x + 2, y - fm.getHeight() - 2, fm.stringWidth(t) + 4, fm.getHeight()));
            g.setColor(look.accent.darker());
            g.drawString(t, (float) (x + 4), (float) (y - fm.getDescent() - 3));
        }
    }

    static String fmt(double v, String unit) {
        return (v < 0 ? "-" : "") + Circuit.format(Math.abs(v)) + unit;
    }
}
