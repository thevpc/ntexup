package net.thevpc.ntexup.extension.antennas;

import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;

import java.awt.*;

/**
 * Small typed property readers shared by all antenna components.
 *
 * Every component property is read through the renderer context so that values set on
 * parent styles / templates are honored. Missing properties fall back to the default
 * passed by the caller.
 */
final class Props {

    private Props() {
    }

    static double fontSize(NTxRendererContext ctx, double def) {
        return net.thevpc.ntexup.extension.rf.chart.ChartProps.fontSize(ctx, def);
    }

    static double dbl(NTxRendererContext ctx, String name, double def) {
        return NTxValue.of(ctx.computePropertyValue(name).orNull()).asDouble().orElse(def);
    }

    /**
     * A length in metres. A plain number is metres; a unit suffix is honoured ({@code 38mm}, {@code 35um}, {@code 1.6e-3}).
     */
    static double length(NTxRendererContext ctx, String name, double defMeters) {
        net.thevpc.nuts.elem.NElement e = ctx.computePropertyValue(name).orNull();
        if (e == null || !e.isNumber()) {
            return defMeters;
        }
        return net.thevpc.ntexup.api.util.NTxNumberUtils.toMeter(e).orElse(defMeters);
    }

    static int integer(NTxRendererContext ctx, String name, int def) {
        return NTxValue.of(ctx.computePropertyValue(name).orNull()).asInt().orElse(def);
    }

    static boolean bool(NTxRendererContext ctx, String name, boolean def) {
        return NTxValue.of(ctx.computePropertyValue(name).orNull()).asBoolean().orElse(def);
    }

    /**
     * The text of a message key for this node. {@code lang} (the older property) and {@code locale} both
     * pick the language; without either, the deck's locale applies. Messages are in
     * {@code META-INF/ntexup/i18n/antennas.<language>.tson}.
     */
    static String msg(NTxRendererContext ctx, String key, Object... args) {
        String lang = string(ctx, "lang", null);
        String locale = lang != null ? lang : net.thevpc.ntexup.api.i18n.NTxMessages.locale(ctx);
        return net.thevpc.ntexup.api.i18n.NTxMessages.text(ctx, locale, key, args);
    }

    static String string(NTxRendererContext ctx, String name, String def) {
        return NTxValue.of(ctx.computePropertyValue(name).orNull()).asStringOrName().orElse(def);
    }

    /**
     * Reads a list-valued property (explicit amplitude / phase lists, axis ranges, ...).
     */
    static double[] dblArray(NTxRendererContext ctx, String name) {
        return NTxValue.of(ctx.computePropertyValue(name).orNull()).asDoubleArray().orNull();
    }

    /**
     * Reads a color property with a theme-dependent fallback (see {@link PanelTheme}).
     */
    static Color color(NTxRendererContext ctx, String name, Color dark, Color light) {
        return PanelTheme.color(ctx, name, dark, light);
    }
}