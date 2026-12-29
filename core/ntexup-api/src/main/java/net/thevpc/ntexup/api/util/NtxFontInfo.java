package net.thevpc.ntexup.api.util;

import net.thevpc.ntexup.api.document.elem2d.NTxSize;

import java.awt.*;

public class NtxFontInfo {
    public NTxSize size;
    public Font baseFont;
    public Boolean italic;
    public Boolean bold;
    public String family;
    /** extra space between letters, as a fraction of the font size (0.1 = 10% of an em) */
    public Double letterSpacing;
    /** multiplier applied to every resolved size (text-fit: shrink); null means 1 */
    public Double scale;
    /** families tried for characters {@link #family} cannot display; null means the defaults */
    public java.util.List<String> fallback;

    public NtxFontInfo() {
    }

    public NtxFontInfo(NTxSize size, Font baseFont, Boolean italic, Boolean bold, String family) {
        this.size = size;
        this.baseFont = baseFont;
        this.italic = italic;
        this.bold = bold;
        this.family = family;
    }

    public NtxFontInfo copy() {
        NtxFontInfo c = new NtxFontInfo(size, baseFont, italic, bold, family);
        c.letterSpacing = letterSpacing;
        c.scale = scale;
        c.fallback = fallback;
        return c;
    }

    public NtxFontInfo applyDefaults(NtxFontInfo defaultFont) {
        if (defaultFont != null) {
            if (this.size == null && defaultFont.size != null) {
                this.size = defaultFont.size;
            }
            if (this.baseFont == null && defaultFont.baseFont != null) {
                this.baseFont = defaultFont.baseFont;
            }
            if (this.italic == null && defaultFont.italic != null) {
                this.italic = defaultFont.italic;
            }
            if (this.bold == null && defaultFont.bold != null) {
                this.bold = defaultFont.bold;
            }
            if (this.letterSpacing == null && defaultFont.letterSpacing != null) {
                this.letterSpacing = defaultFont.letterSpacing;
            }
            if (this.fallback == null && defaultFont.fallback != null) {
                this.fallback = defaultFont.fallback;
            }
            if (this.family == null && defaultFont.family != null) {
                this.family = defaultFont.family;
            }
        }
        return this;
    }
}
