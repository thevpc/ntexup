package net.thevpc.ntexup.api.renderer.text;

import net.thevpc.nuts.util.NBlankable;

/**
 * Base direction of a paragraph. The {@code dir} property is {@code ltr} (the default),
 * {@code rtl} or {@code auto}; {@code auto} is resolved against the text itself.
 */
public enum NTxDirection {
    LTR,
    RTL;

    /** Resolve a {@code dir} value; null or blank is {@link #LTR}, {@code auto} follows {@code sample}. */
    public static NTxDirection resolve(String value, String sample) {
        if (NBlankable.isBlank(value)) {
            return LTR;
        }
        switch (value.trim().toLowerCase()) {
            case "rtl":
                return RTL;
            case "auto":
                return firstStrong(sample, LTR);
            default:
                return LTR;
        }
    }

    /** Direction of the first strongly directional character of {@code text}, else {@code def}. */
    public static NTxDirection firstStrong(String text, NTxDirection def) {
        if (text != null) {
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                i += Character.charCount(cp);
                byte d = Character.getDirectionality(cp);
                if (d == Character.DIRECTIONALITY_LEFT_TO_RIGHT) {
                    return LTR;
                }
                if (isRtl(d)) {
                    return RTL;
                }
            }
        }
        return def;
    }

    /** True when {@code text} holds at least one right-to-left character. */
    public static boolean containsRtl(String text) {
        if (text != null) {
            for (int i = 0; i < text.length(); ) {
                int cp = text.codePointAt(i);
                i += Character.charCount(cp);
                if (isRtl(Character.getDirectionality(cp))) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isRtl(byte d) {
        return d == Character.DIRECTIONALITY_RIGHT_TO_LEFT
                || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
                || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING
                || d == Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE;
    }
}
