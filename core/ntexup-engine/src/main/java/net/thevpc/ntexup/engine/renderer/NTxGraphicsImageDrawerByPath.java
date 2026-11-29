package net.thevpc.ntexup.engine.renderer;

import net.thevpc.ntexup.api.document.elem2d.NTxImageOptions;
import net.thevpc.ntexup.api.renderer.NTxGraphics;
import net.thevpc.ntexup.api.renderer.NTxGraphicsImageDrawer;
import net.thevpc.ntexup.api.util.NTxUtilsImages;
import net.thevpc.nuts.io.NPath;

import javax.imageio.ImageIO;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.net.URL;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

public class NTxGraphicsImageDrawerByPath implements NTxGraphicsImageDrawer {
    private final NPath ic;

    private static final long MAX_CACHED_PIXELS = 96L * 1024 * 1024;
    private static final ImageLRU IMAGE_CACHE = new ImageLRU();

    public NTxGraphicsImageDrawerByPath(NPath ic) {
        this.ic = ic;
    }

    private static BufferedImage loadBufferedImage(NPath p) {
        URL url = p.toURL().orNull();
        if (url != null) {
            try {
                BufferedImage i = ImageIO.read(url);
                return i;
            } catch (IOException e) {
                //
            }
        }
        try {
            return ImageIO.read(new ByteArrayInputStream(p.readBytes()));
        } catch (IOException e) {
            //
        }
        return null;
    }

    private static String cacheKey(NPath p, int w, int h) {
        return p.toString() + "@" + w + "x" + h;
    }

    private static BufferedImage cachedImage(NPath p, int w, int h) {
        String key = cacheKey(p, w, h);
        BufferedImage img = IMAGE_CACHE.get(key);
        if (img != null) {
            return img;
        }
        BufferedImage raw = loadBufferedImage(p);
        if (raw == null) {
            return null;
        }
        int rw = raw.getWidth();
        int rh = raw.getHeight();
        if (w <= 0 || h <= 0 || (w == rw && h == rh)) {
            img = raw;
        } else {
            img = NTxUtilsImages.resizeImage(raw, w, h);
        }
        IMAGE_CACHE.put(key, img);
        return img;
    }

    @Override
    public void drawImage(double x, double y, NTxImageOptions options, NTxGraphics g) {
        int tw = options == null ? -1 : (options.getSize() == null ? -1 : options.getSize().width);
        int th = options == null ? -1 : (options.getSize() == null ? -1 : options.getSize().height);
        java.awt.image.ImageObserver obs = options == null ? null : options.getImageObserver();
        BufferedImage raw = cachedImage(ic, -1, -1);
        if (raw == null) {
            return;
        }
        int origW = raw.getWidth();
        int origH = raw.getHeight();
        double drawX = x;
        double drawY = y;
        double drawW = tw > 0 ? tw : origW;
        double drawH = th > 0 ? th : origH;
        if (options != null && options.isPreserveAspectRatio() && tw > 0 && th > 0 && origW > 0 && origH > 0) {
            double scale = Math.min((double) tw / origW, (double) th / origH);
            drawW = origW * scale;
            drawH = origH * scale;
            drawX = x + (tw - drawW) / 2.0;
            drawY = y + (th - drawH) / 2.0;
        }
        drawSharp(raw, drawX, drawY, drawW, drawH, g, obs);
    }

    /**
     * Draws the image at (x, y) with logical size (w, h). The bitmap kept is up to 4x the device
     * resolution (never more than the source), so vector outputs such as PDF stay sharp instead
     * of embedding a copy downsampled to screen pixels.
     */
    private void drawSharp(BufferedImage raw, double x, double y, double w, double h, NTxGraphics g, java.awt.image.ImageObserver obs) {
        if (w <= 0 || h <= 0) {
            return;
        }
        java.awt.Graphics2D g2 = g.graphics2D();
        java.awt.geom.AffineTransform t = g2.getTransform();
        double device = Math.max(Math.hypot(t.getScaleX(), t.getShearY()), Math.hypot(t.getShearX(), t.getScaleY()));
        if (device <= 0 || Double.isNaN(device)) {
            device = 1;
        }
        int pw = (int) Math.min(raw.getWidth(), Math.ceil(w * device * 4));
        int ph = (int) Math.min(raw.getHeight(), Math.ceil(h * device * 4));
        BufferedImage img = cachedImage(ic, Math.max(1, pw), Math.max(1, ph));
        if (img == null) {
            return;
        }
        Object oldInterp = g2.getRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION);
        g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
        java.awt.geom.AffineTransform at = new java.awt.geom.AffineTransform();
        at.translate(x, y);
        at.scale(w / img.getWidth(), h / img.getHeight());
        g2.drawImage(img, at, obs);
        if (oldInterp != null) {
            g2.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION, oldInterp);
        }
    }

    private static long pixelsOf(BufferedImage i) {
        if (i == null) {
            return 0;
        }
        return (long) i.getWidth() * i.getHeight();
    }

    private static class ImageLRU {
        private final LinkedHashMap<String, BufferedImage> map;
        private long pixels;

        ImageLRU() {
            map = new LinkedHashMap<String, BufferedImage>(256, 0.75f, true);
        }

        synchronized BufferedImage get(String k) {
            return map.get(k);
        }

        synchronized void put(String k, BufferedImage v) {
            if (v == null) {
                return;
            }
            long vp = pixelsOf(v);
            if (vp > MAX_CACHED_PIXELS) {
                return;
            }
            BufferedImage prev = map.put(k, v);
            if (prev != null) {
                pixels -= pixelsOf(prev);
            }
            pixels += vp;
            if (pixels > MAX_CACHED_PIXELS) {
                Iterator<Map.Entry<String, BufferedImage>> it = map.entrySet().iterator();
                while (it.hasNext() && pixels > MAX_CACHED_PIXELS) {
                    Map.Entry<String, BufferedImage> e = it.next();
                    pixels -= pixelsOf(e.getValue());
                    it.remove();
                }
            }
        }
    }
}