package net.thevpc.ntexup.extension.chart.scale;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** "Nice" tick values (1, 2, 5 times a power of ten) and number formatting. */
public final class NiceTicks {
    private NiceTicks() {
    }

    /** A step among 1, 2, 5, 10 times a power of ten so that {@code range / step} is close to {@code target}. */
    public static double niceStep(double range, int target) {
        if (!(range > 0) || target < 1) {
            return 1;
        }
        double raw = range / target;
        double pow = Math.pow(10, Math.floor(Math.log10(raw)));
        double f = raw / pow;
        double nice = f < 1.5 ? 1 : f < 3.5 ? 2 : f < 7.5 ? 5 : 10;
        return nice * pow;
    }

    /** Tick values inside {@code [lo, hi]} on multiples of the nice step. */
    public static List<Double> values(double lo, double hi, int target) {
        List<Double> out = new ArrayList<>();
        if (!(hi > lo)) {
            out.add(lo);
            return out;
        }
        double step = niceStep(hi - lo, target);
        double first = Math.ceil(lo / step - 1e-9) * step;
        for (int i = 0; i < 1000; i++) {
            double v = first + i * step;
            if (v > hi + step * 1e-9) {
                break;
            }
            out.add(Math.abs(v) < step * 1e-9 ? 0.0 : v);
        }
        return out;
    }

    /** Widens {@code [lo, hi]} to multiples of the nice step, for axes that should end on a tick. */
    public static double[] extend(double lo, double hi, int target) {
        if (!(hi > lo)) {
            return new double[]{lo - 1, hi + 1};
        }
        double step = niceStep(hi - lo, target);
        return new double[]{Math.floor(lo / step + 1e-9) * step, Math.ceil(hi / step - 1e-9) * step};
    }

    /** Label with only the digits the step needs, and engineering suffixes for very large or small values. */
    public static String format(double v, double step) {
        if (v == 0) {
            return "0";
        }
        double a = Math.abs(v);
        if (a >= 1e6 || a < 1e-3) {
            String s = String.format(Locale.ROOT, "%.3g", v);
            return s.replace("e+0", "e").replace("e-0", "e-").replace("e+", "e");
        }
        int decimals = step >= 1 ? 0 : (int) Math.min(6, Math.ceil(-Math.log10(step) - 1e-9));
        String s = String.format(Locale.ROOT, "%." + decimals + "f", v);
        return s;
    }
}
