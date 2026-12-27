package net.thevpc.ntexup.extension.shapes2d.line;

import net.thevpc.ntexup.api.document.elem2d.NTxPoint2D;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.renderer.NTxGraphics;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.nuts.elem.NElement;

import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Arc2D;
import java.awt.geom.RoundRectangle2D;
import java.util.Locale;
import java.util.Map;

/**
 * Network vocabulary on a connector: {@code protocol: "https"}, {@code port: 443}, {@code bandwidth: "1 Gbps"},
 * {@code encrypted}, {@code bidirectional}, {@code state: down | degraded | blocked}. The connector gets a label,
 * a colour for the protocol, arrow heads at both ends when bidirectional, a padlock when encrypted. Explicit
 * {@code label}, {@code color} or arrows always win.
 */
final class NTxLinkSugar {
    private static final Map<String, Integer> PROTOCOL_COLORS = Map.ofEntries(
            Map.entry("https", 0x16a34a), Map.entry("tls", 0x16a34a), Map.entry("ssl", 0x16a34a), Map.entry("ssh", 0x0891b2),
            Map.entry("http", 0xd97706), Map.entry("dns", 0x7c3aed), Map.entry("grpc", 0x2563eb), Map.entry("tcp", 0x4b5563),
            Map.entry("udp", 0x6b7280), Map.entry("icmp", 0xdb2777), Map.entry("smtp", 0xca8a04), Map.entry("amqp", 0xea580c),
            Map.entry("sql", 0xea580c), Map.entry("postgres", 0xea580c), Map.entry("mysql", 0xea580c), Map.entry("redis", 0xdc2626),
            Map.entry("ws", 0x2563eb), Map.entry("wss", 0x16a34a), Map.entry("vpn", 0x0f766e), Map.entry("ipsec", 0x0f766e));

    private NTxLinkSugar() {
    }

    private static boolean has(NTxRendererContext ctx, String name) {
        return ctx.computePropertyValue(name).isPresent();
    }

    private static String str(NTxRendererContext ctx, String name) {
        NElement e = ctx.computePropertyValue(name).orNull();
        return e == null ? null : NTxValue.of(ctx.evalExpression(e).orElse(e)).asStringOrName().orNull();
    }

    static boolean encrypted(NTxRendererContext ctx) {
        if (!has(ctx, "encrypted")) {
            String p = str(ctx, "protocol");
            return p != null && Set3.ENCRYPTED.contains(p.toLowerCase(Locale.ROOT));
        }
        return NTxValue.of(ctx.computePropertyValue("encrypted").orNull()).asBoolean().orElse(true);
    }

    private static final class Set3 {
        static final java.util.Set<String> ENCRYPTED = java.util.Set.of("https", "tls", "ssl", "ssh", "wss", "vpn", "ipsec", "grpcs");
    }

    static String state(NTxRendererContext ctx) {
        String s = str(ctx, "state");
        return s == null ? "up" : s.toLowerCase(Locale.ROOT);
    }

    /** Label text for the protocol, port and bandwidth, or null when none of them is declared. */
    static String autoLabel(NTxRendererContext ctx) {
        String proto = str(ctx, "protocol");
        String port = str(ctx, "port");
        String bw = str(ctx, "bandwidth");
        if (proto == null && port == null && bw == null) {
            return null;
        }
        StringBuilder sb = new StringBuilder();
        if (proto != null) {
            sb.append(proto.toUpperCase(Locale.ROOT));
        }
        if (port != null) {
            sb.append(sb.length() > 0 ? " :" : ":").append(port);
        }
        if (bw != null) {
            sb.append(sb.length() > 0 ? " · " : "").append(bw);
        }
        return sb.toString();
    }

    /** True when any link vocabulary is declared. */
    static boolean declared(NTxRendererContext ctx) {
        return has(ctx, "protocol") || has(ctx, "port") || has(ctx, "bandwidth") || has(ctx, "bidirectional") || has(ctx, "state");
    }

    /** Label element for the protocol, port and bandwidth when the author gave none, else null. */
    static NElement label(NTxRendererContext ctx) {
        if (has(ctx, "label")) {
            return null;
        }
        String l = autoLabel(ctx);
        if (l == null) {
            return null;
        }
        return NElement.ofObjectBuilder("label")
                .add("text", NElement.ofString(l))
                .add("position", NElement.ofDouble(30))
                .add("font-size", net.thevpc.nuts.elem.NElementReader.ofTson().read("1.5%P")).build();
    }

    /** The derived label is dropped when the link is too short to carry it without running into its neighbours. */
    static boolean fits(NTxRendererContext ctx, NTxRoutedPath path) {
        String text = autoLabel(ctx);
        if (text == null) {
            return true;
        }
        double fontPx = ctx.sizeRef().getRootHeight() * 0.015;
        return path.length() >= text.length() * fontPx * 0.62 * 1.6;
    }

    /** Colour of the link by state and protocol when the author gave none, else null. */
    static Color color(NTxRendererContext ctx) {
        if (has(ctx, "color") || has(ctx, "line-color")) {
            return null;
        }
        String proto = str(ctx, "protocol");
        Integer rgb = proto == null ? null : PROTOCOL_COLORS.get(proto.toLowerCase(Locale.ROOT));
        return switch (state(ctx)) {
            case "down", "blocked" -> new Color(0xdc2626);
            case "degraded" -> new Color(0xd97706);
            default -> rgb == null ? null : new Color(rgb);
        };
    }

    static boolean dashed(NTxRendererContext ctx) {
        String s = state(ctx);
        return !has(ctx, "stroke") && ("down".equals(s) || "blocked".equals(s));
    }

    static boolean bidirectional(NTxRendererContext ctx) {
        return NTxValue.of(ctx.computePropertyValue("bidirectional").orNull()).asBoolean().orElse(false);
    }

    /** Padlock at the middle of the path when the link is encrypted. */
    static void drawLock(NTxRendererContext ctx, NTxGraphics g, NTxRoutedPath path, Color color) {
        if (!encrypted(ctx)) {
            return;
        }
        NTxPoint2D p = path.pointAt(path.length() * 0.5);
        NTxPoint2D n = path.normalAt(path.length() * 0.5);
        double size = Math.max(5, Math.min(11, g.getFont().getSize2D() * 0.9));
        double cx = p.x + n.x * (size * 1.5);
        double cy = p.y + n.y * (size * 1.5);
        Graphics2D g2 = g.graphics2D();
        java.awt.Stroke old = g2.getStroke();
        g2.setColor(color == null ? new Color(0x16a34a) : color);
        g2.fill(new RoundRectangle2D.Double(cx - size / 2, cy - size * 0.1, size, size * 0.75, 2, 2));
        g2.setStroke(new BasicStroke((float) Math.max(1, size * 0.14)));
        g2.draw(new Arc2D.Double(cx - size * 0.3, cy - size * 0.62, size * 0.6, size * 0.9, 0, 180, Arc2D.OPEN));
        g2.setStroke(old);
    }
}
