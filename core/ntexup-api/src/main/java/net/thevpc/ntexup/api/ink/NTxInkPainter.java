package net.thevpc.ntexup.api.ink;

import java.awt.AlphaComposite;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.Path2D;
import java.util.List;

/** Draws marks onto a surface of {@code w x h} pixels: the screen, an exported image or a pdf page. */
public final class NTxInkPainter {
    private NTxInkPainter() {
    }

    /** Markers are wider than pens and see-through, so the slide stays readable under them. */
    public static final double MARKER_WIDTH_FACTOR = 4;
    public static final int MARKER_ALPHA = 90;

    public static void paint(Graphics2D g0, List<NTxInkStroke> strokes, int w, int h) {
        if (strokes.isEmpty()) {
            return;
        }
        Graphics2D g = (Graphics2D) g0.create();
        try {
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            g.setRenderingHint(RenderingHints.KEY_STROKE_CONTROL, RenderingHints.VALUE_STROKE_PURE);
            for (NTxInkStroke s : strokes) {
                paint(g, s, w, h);
            }
        } finally {
            g.dispose();
        }
    }

    private static void paint(Graphics2D g, NTxInkStroke s, int w, int h) {
        int n = s.pointCount();
        if (n == 0) {
            return;
        }
        boolean marker = s.kind() == NTxInkStroke.Kind.MARKER;
        float px = (float) Math.max(1, s.width() * h * (marker ? MARKER_WIDTH_FACTOR : 1));
        int argb = s.argb();
        Color c = new Color(argb, true);
        if (marker) {
            c = new Color(c.getRed(), c.getGreen(), c.getBlue(), Math.min(c.getAlpha(), MARKER_ALPHA));
        }
        g.setColor(c);
        g.setStroke(new BasicStroke(px, BasicStroke.CAP_ROUND, BasicStroke.JOIN_ROUND));
        g.setComposite(AlphaComposite.SrcOver);
        if (n == 1) {
            double r = px / 2.0;
            g.fill(new java.awt.geom.Ellipse2D.Double(s.x(0) * w - r, s.y(0) * h - r, px, px));
            return;
        }
        Path2D.Double path = new Path2D.Double();
        if (s.kind() == NTxInkStroke.Kind.CURVE && n == 3) {
            path.moveTo(s.x(0) * w, s.y(0) * h);
            path.quadTo(s.x(1) * w, s.y(1) * h, s.x(2) * w, s.y(2) * h);
        } else if (s.kind() == NTxInkStroke.Kind.LINE || n == 2) {
            path.moveTo(s.x(0) * w, s.y(0) * h);
            path.lineTo(s.x(n - 1) * w, s.y(n - 1) * h);
        } else {
            // freehand: a smooth curve through the midpoints of the sampled points
            path.moveTo(s.x(0) * w, s.y(0) * h);
            for (int i = 1; i < n - 1; i++) {
                double mx = (s.x(i) + s.x(i + 1)) / 2 * w;
                double my = (s.y(i) + s.y(i + 1)) / 2 * h;
                path.quadTo(s.x(i) * w, s.y(i) * h, mx, my);
            }
            path.lineTo(s.x(n - 1) * w, s.y(n - 1) * h);
        }
        g.draw(path);
    }

    /** Paints marks onto a page image given as png bytes and returns the new png; the bytes unchanged when there are no marks. */
    public static byte[] paintOnPng(byte[] png, List<NTxInkStroke> strokes) {
        if (strokes.isEmpty()) {
            return png;
        }
        try {
            java.awt.image.BufferedImage img = javax.imageio.ImageIO.read(new java.io.ByteArrayInputStream(png));
            if (img == null) {
                return png;
            }
            java.awt.image.BufferedImage out = new java.awt.image.BufferedImage(img.getWidth(), img.getHeight(), java.awt.image.BufferedImage.TYPE_INT_ARGB);
            Graphics2D g = out.createGraphics();
            try {
                g.drawImage(img, 0, 0, null);
                paint(g, strokes, img.getWidth(), img.getHeight());
            } finally {
                g.dispose();
            }
            java.io.ByteArrayOutputStream bos = new java.io.ByteArrayOutputStream();
            javax.imageio.ImageIO.write(out, "png", bos);
            return bos.toByteArray();
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    /** The handle of a curve: where its control point sits on a surface of {@code w x h}. */
    public static double[] controlHandle(NTxInkStroke s, int w, int h) {
        return s.kind() == NTxInkStroke.Kind.CURVE && s.pointCount() == 3
                ? new double[]{s.x(1) * w, s.y(1) * h} : null;
    }
}
