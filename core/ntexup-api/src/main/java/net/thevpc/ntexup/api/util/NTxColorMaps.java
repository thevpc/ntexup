package net.thevpc.ntexup.api.util;

import java.awt.Color;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Named colour maps shared by charts, heat maps and field plots (PALETTE-01). A map is a list of colour
 * stops evenly spaced over {@code [0, 1]}; values in between are interpolated in sRGB. Deterministic, no
 * dependency on the platform.
 */
public final class NTxColorMaps {
    private static final Map<String, int[]> MAPS = new LinkedHashMap<>();

    static {
        MAPS.put("viridis", new int[]{0x440154, 0x472d7b, 0x3b528b, 0x2c728e, 0x21918c, 0x28ae80, 0x5ec962, 0xaadc32, 0xfde725});
        MAPS.put("plasma", new int[]{0x0d0887, 0x5402a3, 0x8b0aa5, 0xb83289, 0xdb5c68, 0xf48849, 0xfebd2a, 0xf0f921});
        MAPS.put("magma", new int[]{0x000004, 0x2c115f, 0x721f81, 0xb73779, 0xf1605d, 0xfeaf77, 0xfcfdbf});
        MAPS.put("inferno", new int[]{0x000004, 0x320a5a, 0x781c6d, 0xbb3754, 0xed6925, 0xfbb61a, 0xfcffa4});
        MAPS.put("coolwarm", new int[]{0x3b4cc0, 0x7b9ff9, 0xc0d4f5, 0xf2f2f2, 0xf2cbb7, 0xee8468, 0xb40426});
        MAPS.put("rdbu", new int[]{0xb2182b, 0xef8a62, 0xfddbc7, 0xf7f7f7, 0xd1e5f0, 0x67a9cf, 0x2166ac});
        MAPS.put("turbo", new int[]{0x30123b, 0x4662d7, 0x36aaf9, 0x1ae4b6, 0x72fe5e, 0xc7ef34, 0xfabb21, 0xf56919, 0x7a0403});
        MAPS.put("gray", new int[]{0x000000, 0xffffff});
        MAPS.put("grey", new int[]{0x000000, 0xffffff});
        MAPS.put("heat", new int[]{0x000000, 0x7f0000, 0xff4500, 0xffd700, 0xffffff});
    }

    private NTxColorMaps() {
    }

    public static List<String> names() {
        return Collections.unmodifiableList(new java.util.ArrayList<>(MAPS.keySet()));
    }

    public static boolean exists(String name) {
        return name != null && MAPS.containsKey(name.strip().toLowerCase());
    }

    /** Colour of the map at {@code t}, clamped to {@code [0, 1]}; an unknown map falls back to viridis. */
    public static Color at(String name, double t) {
        int[] stops = MAPS.get(name == null ? "viridis" : name.strip().toLowerCase());
        if (stops == null) {
            stops = MAPS.get("viridis");
        }
        if (Double.isNaN(t)) {
            t = 0;
        }
        t = Math.max(0, Math.min(1, t));
        double x = t * (stops.length - 1);
        int i = Math.min(stops.length - 2, (int) Math.floor(x));
        return mix(stops[i], stops[i + 1], x - i);
    }

    /** {@code value} scaled between {@code min} and {@code max}; a flat range gives the middle of the map. */
    public static Color at(String name, double value, double min, double max) {
        return at(name, max > min ? (value - min) / (max - min) : 0.5);
    }

    private static Color mix(int a, int b, double f) {
        int r = (int) Math.round(((a >> 16) & 255) * (1 - f) + ((b >> 16) & 255) * f);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - f) + ((b >> 8) & 255) * f);
        int bl = (int) Math.round((a & 255) * (1 - f) + (b & 255) * f);
        return new Color(r, g, bl);
    }
}
