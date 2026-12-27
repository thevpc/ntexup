package net.thevpc.ntexup.extension.architecture;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.FontMetrics;
import java.awt.Graphics2D;
import java.awt.Shape;
import java.awt.geom.AffineTransform;
import java.awt.geom.Arc2D;
import java.awt.geom.Ellipse2D;
import java.awt.geom.Line2D;
import java.awt.geom.Path2D;
import java.awt.geom.Rectangle2D;
import java.awt.geom.RoundRectangle2D;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Vector pictograms for architecture and network diagrams, drawn in a 100 x 100 unit square with one ink colour
 * and a light tint. Generic shapes only (no vendor logos). {@link #kinds()} lists what is known; an unknown kind
 * draws a plain tile with its first letter.
 */
public final class ArchIcons {
    private ArchIcons() {
    }

    /** Category decides the default accent colour. */
    public enum Category {NETWORK, SECURITY, COMPUTE, DATA, CLIENT, PLATFORM}

    private static final Map<String, Category> KINDS = new LinkedHashMap<>();

    static {
        for (String k : new String[]{"router", "switch", "load-balancer", "gateway", "proxy", "dns", "dhcp", "nat", "cdn", "internet", "cloud", "vpn"}) {
            KINDS.put(k, Category.NETWORK);
        }
        for (String k : new String[]{"firewall", "waf", "ids", "identity", "key"}) {
            KINDS.put(k, Category.SECURITY);
        }
        for (String k : new String[]{"server", "vm", "container", "pod", "function", "mesh"}) {
            KINDS.put(k, Category.COMPUTE);
        }
        for (String k : new String[]{"database", "cache", "queue", "storage"}) {
            KINDS.put(k, Category.DATA);
        }
        for (String k : new String[]{"user", "browser", "mobile"}) {
            KINDS.put(k, Category.CLIENT);
        }
        for (String k : new String[]{"monitor", "log"}) {
            KINDS.put(k, Category.PLATFORM);
        }
    }

    public static List<String> kinds() {
        return List.copyOf(KINDS.keySet());
    }

    /** Resolves aliases ({@code db}, {@code lb}, {@code fw}, {@code api-gateway}...) to a kind name. */
    public static String canonical(String kind) {
        if (kind == null) {
            return "server";
        }
        String k = kind.strip().toLowerCase(Locale.ROOT).replace('_', '-').replace(' ', '-');
        return switch (k) {
            case "db", "sql", "datastore" -> "database";
            case "lb", "balancer", "loadbalancer" -> "load-balancer";
            case "fw" -> "firewall";
            case "api-gateway", "apigw", "api", "gw" -> "gateway";
            case "reverse-proxy", "nginx" -> "proxy";
            case "web", "host", "node", "machine" -> "server";
            case "client", "person", "actor", "users" -> "user";
            case "phone", "app" -> "mobile";
            case "web-browser" -> "browser";
            case "sw" -> "switch";
            case "idp", "iam", "sso", "auth" -> "identity";
            case "secret", "secrets", "vault" -> "key";
            case "bucket", "blob", "s3", "disk" -> "storage";
            case "mq", "broker", "kafka", "topic" -> "queue";
            case "lambda", "faas", "fn" -> "function";
            case "k8s-pod" -> "pod";
            case "docker" -> "container";
            case "service-mesh" -> "mesh";
            case "monitoring", "metrics", "grafana" -> "monitor";
            case "logs", "logging", "siem" -> "log";
            case "www", "web-internet", "wan" -> "internet";
            case "ids-ips", "ips" -> "ids";
            case "redis", "memcached" -> "cache";
            default -> k;
        };
    }

    public static Category category(String kind) {
        return KINDS.getOrDefault(canonical(kind), Category.COMPUTE);
    }

    public static boolean known(String kind) {
        return KINDS.containsKey(canonical(kind));
    }

    private static final Color[] ACCENTS = {
            new Color(0x2563eb), // network
            new Color(0xdc2626), // security
            new Color(0x16a34a), // compute
            new Color(0xd97706), // data
            new Color(0x7c3aed), // client
            new Color(0x0891b2)  // platform
    };

    public static Color accent(String kind) {
        return ACCENTS[category(kind).ordinal()];
    }

    /** Draws the icon of {@code kind} into the square at (x, y) with side {@code size}. */
    public static void draw(Graphics2D g0, String kind, double x, double y, double size, Color ink, Color tint) {
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.translate(x, y);
            g.scale(size / 100.0, size / 100.0);
            g.setStroke(new BasicStroke(5.5f, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
            icon(g, canonical(kind), ink, tint, kind);
        } finally {
            g.dispose();
        }
    }

    private static void fill(Graphics2D g, Shape s, Color tint, Color ink) {
        g.setColor(tint);
        g.fill(s);
        g.setColor(ink);
        g.draw(s);
    }

    private static void icon(Graphics2D g, String k, Color ink, Color tint, String original) {
        switch (k) {
            case "server" -> {
                for (int i = 0; i < 3; i++) {
                    double y = 10 + i * 28;
                    fill(g, new RoundRectangle2D.Double(10, y, 80, 22, 6, 6), tint, ink);
                    g.setColor(ink);
                    g.fill(new Ellipse2D.Double(20, y + 8, 6, 6));
                    g.draw(new Line2D.Double(60, y + 11, 80, y + 11));
                }
            }
            case "vm" -> {
                fill(g, new RoundRectangle2D.Double(10, 14, 80, 58, 8, 8), tint, ink);
                fill(g, new Rectangle2D.Double(24, 26, 52, 34), Color.WHITE, ink);
                g.draw(new Line2D.Double(30, 84, 70, 84));
                g.draw(new Line2D.Double(50, 72, 50, 84));
                text(g, "VM", 50, 47, 20, ink);
            }
            case "database" -> {
                Path2D.Double body = new Path2D.Double();
                body.moveTo(18, 24);
                body.lineTo(18, 76);
                body.curveTo(18, 92, 82, 92, 82, 76);
                body.lineTo(82, 24);
                fill(g, body, tint, ink);
                fill(g, new Ellipse2D.Double(18, 10, 64, 28), tint, ink);
                g.draw(new Arc2D.Double(18, 34, 64, 28, 180, 180, Arc2D.OPEN));
                g.draw(new Arc2D.Double(18, 52, 64, 28, 180, 180, Arc2D.OPEN));
            }
            case "cache" -> {
                Path2D.Double bolt = new Path2D.Double();
                bolt.moveTo(56, 8);
                bolt.lineTo(22, 54);
                bolt.lineTo(46, 54);
                bolt.lineTo(38, 92);
                bolt.lineTo(78, 40);
                bolt.lineTo(54, 40);
                bolt.closePath();
                fill(g, bolt, tint, ink);
            }
            case "queue" -> {
                fill(g, new RoundRectangle2D.Double(6, 28, 88, 44, 12, 12), tint, ink);
                for (int i = 0; i < 3; i++) {
                    g.setColor(ink);
                    g.fill(new RoundRectangle2D.Double(16 + i * 24, 38, 16, 24, 4, 4));
                }
            }
            case "storage" -> {
                Path2D.Double b = new Path2D.Double();
                b.moveTo(16, 24);
                b.lineTo(24, 88);
                b.curveTo(26, 96, 74, 96, 76, 88);
                b.lineTo(84, 24);
                fill(g, b, tint, ink);
                fill(g, new Ellipse2D.Double(16, 10, 68, 28), tint, ink);
            }
            case "firewall" -> {
                fill(g, new Rectangle2D.Double(8, 14, 84, 72), tint, ink);
                for (int r = 1; r < 3; r++) {
                    g.draw(new Line2D.Double(8, 14 + r * 24, 92, 14 + r * 24));
                }
                for (int r = 0; r < 3; r++) {
                    double off = r % 2 == 0 ? 36 : 22;
                    for (double bx = off; bx < 92; bx += 28) {
                        g.draw(new Line2D.Double(bx, 14 + r * 24, bx, 14 + (r + 1) * 24));
                    }
                }
            }
            case "waf" -> {
                Path2D.Double shield = new Path2D.Double();
                shield.moveTo(50, 6);
                shield.lineTo(88, 20);
                shield.lineTo(88, 52);
                shield.curveTo(88, 76, 66, 90, 50, 96);
                shield.curveTo(34, 90, 12, 76, 12, 52);
                shield.lineTo(12, 20);
                shield.closePath();
                fill(g, shield, tint, ink);
                g.draw(new Line2D.Double(50, 18, 50, 84));
                g.draw(new Line2D.Double(20, 44, 80, 44));
                g.draw(new Line2D.Double(26, 66, 74, 66));
            }
            case "ids" -> {
                Path2D.Double eye = new Path2D.Double();
                eye.moveTo(6, 50);
                eye.curveTo(26, 14, 74, 14, 94, 50);
                eye.curveTo(74, 86, 26, 86, 6, 50);
                fill(g, eye, tint, ink);
                g.setColor(ink);
                g.fill(new Ellipse2D.Double(36, 36, 28, 28));
                text(g, "IDS", 50, 94, 16, ink);
            }
            case "router" -> {
                fill(g, new Ellipse2D.Double(10, 10, 80, 80), tint, ink);
                arrow(g, 50, 50, 50, 16, ink);
                arrow(g, 50, 50, 50, 84, ink);
                arrow(g, 50, 50, 16, 50, ink);
                arrow(g, 50, 50, 84, 50, ink);
            }
            case "switch" -> {
                fill(g, new RoundRectangle2D.Double(6, 28, 88, 44, 8, 8), tint, ink);
                arrow(g, 22, 42, 78, 42, ink);
                arrow(g, 78, 58, 22, 58, ink);
            }
            case "load-balancer" -> {
                fill(g, new Ellipse2D.Double(34, 6, 32, 32), tint, ink);
                for (int i = 0; i < 3; i++) {
                    double bx = 14 + i * 36;
                    g.draw(new Line2D.Double(50, 38, bx + 8, 66));
                    fill(g, new RoundRectangle2D.Double(bx - 4, 66, 24, 24, 5, 5), tint, ink);
                }
            }
            case "gateway" -> {
                Path2D.Double arch = new Path2D.Double();
                arch.moveTo(14, 92);
                arch.lineTo(14, 44);
                arch.curveTo(14, 8, 86, 8, 86, 44);
                arch.lineTo(86, 92);
                fill(g, arch, tint, ink);
                arrow(g, 30, 66, 70, 66, ink);
            }
            case "proxy" -> {
                fill(g, new RoundRectangle2D.Double(34, 24, 32, 52, 6, 6), tint, ink);
                arrow(g, 6, 50, 34, 50, ink);
                arrow(g, 66, 50, 94, 50, ink);
            }
            case "dns" -> {
                fill(g, new RoundRectangle2D.Double(8, 22, 84, 56, 12, 12), tint, ink);
                text(g, "DNS", 50, 58, 30, ink);
            }
            case "dhcp" -> {
                fill(g, new RoundRectangle2D.Double(8, 22, 84, 56, 12, 12), tint, ink);
                text(g, "DHCP", 50, 58, 26, ink);
            }
            case "nat" -> {
                fill(g, new RoundRectangle2D.Double(8, 22, 84, 56, 12, 12), tint, ink);
                text(g, "NAT", 50, 58, 30, ink);
            }
            case "cdn" -> {
                globe(g, ink, tint);
                for (double[] p : new double[][]{{20, 30}, {76, 28}, {50, 84}}) {
                    g.setColor(ink);
                    g.fill(new Ellipse2D.Double(p[0] - 6, p[1] - 6, 12, 12));
                }
            }
            case "internet" -> globe(g, ink, tint);
            case "cloud" -> {
                Path2D.Double c = new Path2D.Double(new Ellipse2D.Double(14, 40, 40, 40));
                c.append(new Ellipse2D.Double(34, 18, 44, 44), false);
                c.append(new Ellipse2D.Double(56, 38, 34, 38), false);
                c.append(new Rectangle2D.Double(32, 50, 40, 30), false);
                java.awt.geom.Area area = new java.awt.geom.Area(c);
                fill(g, area, tint, ink);
            }
            case "vpn" -> {
                fill(g, new RoundRectangle2D.Double(22, 44, 56, 44, 8, 8), tint, ink);
                g.draw(new Arc2D.Double(32, 12, 36, 52, 0, 180, Arc2D.OPEN));
                g.setColor(ink);
                g.fill(new Ellipse2D.Double(45, 60, 10, 10));
            }
            case "user" -> {
                fill(g, new Ellipse2D.Double(32, 8, 36, 36), tint, ink);
                Path2D.Double body = new Path2D.Double();
                body.moveTo(12, 92);
                body.curveTo(12, 56, 88, 56, 88, 92);
                body.closePath();
                fill(g, body, tint, ink);
            }
            case "browser" -> {
                fill(g, new RoundRectangle2D.Double(6, 16, 88, 68, 8, 8), tint, ink);
                g.draw(new Line2D.Double(6, 36, 94, 36));
                for (int i = 0; i < 3; i++) {
                    g.setColor(ink);
                    g.fill(new Ellipse2D.Double(14 + i * 12, 22, 6, 6));
                }
            }
            case "mobile" -> {
                fill(g, new RoundRectangle2D.Double(28, 6, 44, 88, 10, 10), tint, ink);
                g.draw(new Line2D.Double(28, 24, 72, 24));
                g.draw(new Line2D.Double(28, 76, 72, 76));
                g.setColor(ink);
                g.fill(new Ellipse2D.Double(46, 80, 8, 8));
            }
            case "container" -> {
                Path2D.Double top = new Path2D.Double();
                top.moveTo(50, 6);
                top.lineTo(90, 26);
                top.lineTo(50, 46);
                top.lineTo(10, 26);
                top.closePath();
                fill(g, top, tint, ink);
                Path2D.Double left = new Path2D.Double();
                left.moveTo(10, 26);
                left.lineTo(50, 46);
                left.lineTo(50, 92);
                left.lineTo(10, 72);
                left.closePath();
                fill(g, left, tint, ink);
                Path2D.Double right = new Path2D.Double();
                right.moveTo(90, 26);
                right.lineTo(50, 46);
                right.lineTo(50, 92);
                right.lineTo(90, 72);
                right.closePath();
                fill(g, right, tint, ink);
            }
            case "pod" -> {
                Path2D.Double hex = hexagon(50, 50, 44);
                fill(g, hex, tint, ink);
                fill(g, new Rectangle2D.Double(32, 36, 36, 28), Color.WHITE, ink);
            }
            case "function" -> {
                fill(g, new RoundRectangle2D.Double(8, 8, 84, 84, 16, 16), tint, ink);
                text(g, "λ", 50, 68, 70, ink);
            }
            case "mesh" -> {
                fill(g, hexagon(50, 50, 44), tint, ink);
                double[][] pts = {{50, 28}, {30, 62}, {70, 62}};
                for (int i = 0; i < 3; i++) {
                    g.draw(new Line2D.Double(pts[i][0], pts[i][1], pts[(i + 1) % 3][0], pts[(i + 1) % 3][1]));
                }
                for (double[] p : pts) {
                    g.setColor(ink);
                    g.fill(new Ellipse2D.Double(p[0] - 6, p[1] - 6, 12, 12));
                }
            }
            case "monitor" -> {
                fill(g, new RoundRectangle2D.Double(6, 12, 88, 60, 8, 8), tint, ink);
                Path2D.Double line = new Path2D.Double();
                line.moveTo(16, 56);
                line.lineTo(34, 40);
                line.lineTo(50, 50);
                line.lineTo(68, 28);
                line.lineTo(84, 36);
                g.draw(line);
                g.draw(new Line2D.Double(50, 72, 50, 86));
                g.draw(new Line2D.Double(32, 88, 68, 88));
            }
            case "log" -> {
                fill(g, new RoundRectangle2D.Double(18, 6, 64, 88, 8, 8), tint, ink);
                for (int i = 0; i < 4; i++) {
                    g.draw(new Line2D.Double(30, 26 + i * 16, 70, 26 + i * 16));
                }
            }
            case "key" -> {
                fill(g, new Ellipse2D.Double(8, 28, 44, 44), tint, ink);
                g.draw(new Line2D.Double(52, 50, 92, 50));
                g.draw(new Line2D.Double(78, 50, 78, 66));
                g.draw(new Line2D.Double(90, 50, 90, 62));
                g.setColor(ink);
                g.fill(new Ellipse2D.Double(24, 44, 12, 12));
            }
            case "identity" -> {
                fill(g, new RoundRectangle2D.Double(6, 20, 88, 60, 8, 8), tint, ink);
                fill(g, new Ellipse2D.Double(16, 32, 26, 26), Color.WHITE, ink);
                g.draw(new Line2D.Double(52, 38, 84, 38));
                g.draw(new Line2D.Double(52, 52, 84, 52));
                g.draw(new Line2D.Double(52, 66, 74, 66));
            }
            default -> {
                fill(g, new RoundRectangle2D.Double(10, 10, 80, 80, 16, 16), tint, ink);
                String s = original == null || original.isBlank() ? "?" : original.strip().substring(0, 1).toUpperCase(Locale.ROOT);
                text(g, s, 50, 66, 52, ink);
            }
        }
    }

    private static Path2D.Double hexagon(double cx, double cy, double r) {
        Path2D.Double h = new Path2D.Double();
        for (int i = 0; i < 6; i++) {
            double a = Math.PI / 6 + i * Math.PI / 3;
            double px = cx + Math.cos(a) * r, py = cy + Math.sin(a) * r;
            if (i == 0) {
                h.moveTo(px, py);
            } else {
                h.lineTo(px, py);
            }
        }
        h.closePath();
        return h;
    }

    private static void globe(Graphics2D g, Color ink, Color tint) {
        fill(g, new Ellipse2D.Double(10, 10, 80, 80), tint, ink);
        g.draw(new Ellipse2D.Double(32, 10, 36, 80));
        g.draw(new Line2D.Double(10, 50, 90, 50));
        g.draw(new Arc2D.Double(16, 24, 68, 40, 0, 180, Arc2D.OPEN));
        g.draw(new Arc2D.Double(16, 36, 68, 40, 180, 180, Arc2D.OPEN));
    }

    private static void arrow(Graphics2D g, double x1, double y1, double x2, double y2, Color ink) {
        g.setColor(ink);
        g.draw(new Line2D.Double(x1, y1, x2, y2));
        double a = Math.atan2(y2 - y1, x2 - x1);
        Path2D.Double head = new Path2D.Double();
        head.moveTo(x2, y2);
        head.lineTo(x2 - Math.cos(a - 0.5) * 14, y2 - Math.sin(a - 0.5) * 14);
        head.lineTo(x2 - Math.cos(a + 0.5) * 14, y2 - Math.sin(a + 0.5) * 14);
        head.closePath();
        g.fill(head);
    }

    private static void text(Graphics2D g, String s, double cx, double baseline, double px, Color ink) {
        Font f = g.getFont().deriveFont(Font.BOLD, (float) px);
        Font old = g.getFont();
        g.setFont(f);
        FontMetrics fm = g.getFontMetrics();
        g.setColor(ink);
        AffineTransform at = g.getTransform();
        g.drawString(s, (float) (cx - fm.stringWidth(s) / 2.0), (float) baseline);
        g.setTransform(at);
        g.setFont(old);
    }
}
