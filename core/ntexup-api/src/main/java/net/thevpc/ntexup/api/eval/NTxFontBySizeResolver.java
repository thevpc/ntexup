package net.thevpc.ntexup.api.eval;

import net.thevpc.ntexup.api.renderer.NTxGraphics;
import net.thevpc.nuts.util.NBlankable;

import java.awt.*;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.ConcurrentHashMap;

public class NTxFontBySizeResolver {
    public static final NTxFontBySizeResolver INSTANCE=new NTxFontBySizeResolver();

    /**
     * Shared by every renderer thread: a plain HashMap here corrupts itself under
     * concurrent computeIfAbsent, which shows up as a swallowed ConcurrentModificationException
     * (page renders blank) or as a render thread stuck inside the map forever.
     */
    private final Map<Key, Font> cache = new ConcurrentHashMap<>();

    private static class Key {
        String name;
        int style;
        int wMul100;
        int hMul100;

        public Key(String name,int style, double w, double h) {
            this.name = name;
            this.style = style;
            this.wMul100 = (int)(w*100);
            this.hMul100 = (int)(h*100);
        }

        @Override
        public boolean equals(Object object) {
            if (object == null || getClass() != object.getClass()) return false;
            Key key = (Key) object;
            return style == key.style && wMul100 == key.wMul100 && hMul100 == key.hMul100 && Objects.equals(name, key.name);
        }

        @Override
        public int hashCode() {
            return Objects.hash(name, style, wMul100, hMul100);
        }
    }

    public Font getFont(String name, Font font,int style, double w, double h, NTxGraphics fontMetricsFunction) {
        if(!NBlankable.isBlank(name)) {
            return getFont(name, style, w, h,fontMetricsFunction);
        }else if(font!=null){
            return getFont(font, style, w, h,fontMetricsFunction);
        }else{
            return getFont(new Font("Serif",Font.PLAIN,16), style, w, h,fontMetricsFunction);
        }
    }
    public Font getFont(String name, int style, double w, double h, NTxGraphics fontMetricsFunction) {
        Key k = new Key(name, style,w,h);
        return cache.computeIfAbsent(k, r -> getFittingFont(new Font(name,Font.PLAIN,10), style, w,h, fontMetricsFunction));
    }

    public Font getFont(Font font, int style, double w, double h, NTxGraphics fontMetricsFunction) {
        Key k = new Key(font.getName(), style,w,h);
        return cache.computeIfAbsent(k, r -> getFittingFont(font, style, w,h, fontMetricsFunction));
    }

    /**
     * Largest font whose line (ascent + descent) fits boxHeight and whose widest glyph fits boxWidth.
     * Computed continuously from a large reference size: an integer search on integer metrics
     * floored every size to whole pixels (up to 25% too small at small sizes).
     */
    public Font getFittingFont(Font baseFont, int style, double boxWidth, double boxHeight, NTxGraphics graphics) {
        final float ref = 1000f;
        Font refFont = baseFont.deriveFont(style, ref);
        FontMetrics fm = graphics.getFontMetrics(refFont);
        double lineRatio = (fm.getAscent() + fm.getDescent()) / (double) ref;
        double widthRatio = fm.charWidth('W') / (double) ref;
        double size = Double.MAX_VALUE;
        if (lineRatio > 0 && boxHeight > 0) {
            size = Math.min(size, boxHeight / lineRatio);
        }
        if (widthRatio > 0 && boxWidth > 0) {
            size = Math.min(size, boxWidth / widthRatio);
        }
        if (size == Double.MAX_VALUE || size <= 0 || Double.isNaN(size)) {
            size = 1;
        }
        return baseFont.deriveFont(style, (float) size);
    }
}
