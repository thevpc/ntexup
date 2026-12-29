package net.thevpc.ntexup.api.util;

import java.awt.Font;
import java.util.List;

/**
 * Picks a font able to display a text when the requested one cannot (for instance Latin-only
 * fonts and Arabic). Java draws a missing glyph as an empty box without any notice.
 */
public final class NTxFontFallback {
    public static final List<String> DEFAULT_FAMILIES = List.of("Noto Sans Arabic", "DejaVu Sans", "SansSerif");

    private NTxFontFallback() {
    }

    /** Result of {@link #pick}: the font to use and the first character no candidate could display (or -1). */
    public static final class Result {
        public final Font font;
        public final int missingCodePoint;

        Result(Font font, int missingCodePoint) {
            this.font = font;
            this.missingCodePoint = missingCodePoint;
        }
    }

    public static Result pick(Font base, String text, List<String> families) {
        if (text == null || text.isEmpty()) {
            return new Result(base, -1);
        }
        int bad = base.canDisplayUpTo(text);
        if (bad < 0) {
            return new Result(base, -1);
        }
        float size = base.getSize2D();
        // the style is tried as asked, then without italic (Arabic has none), then plain
        int[] styles = {base.getStyle(), base.getStyle() & ~Font.ITALIC, Font.PLAIN};
        for (String family : families == null || families.isEmpty() ? DEFAULT_FAMILIES : families) {
            for (int style : styles) {
                Font f = new Font(family, style, 1).deriveFont(size);
                if (isFamily(f, family) && f.canDisplayUpTo(text) < 0) {
                    return new Result(f, -1);
                }
            }
        }
        return new Result(base, text.codePointAt(bad));
    }

    /** {@code new Font(name)} silently answers "Dialog" for an unknown family. */
    private static boolean isFamily(Font f, String requested) {
        return f.getFamily().equalsIgnoreCase(requested) || f.getName().equalsIgnoreCase(requested);
    }
}
