package net.thevpc.ntexup.extension.chart.scale;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Base-10 logarithmic scale; the domain is clamped to positive values. */
public class LogScale implements Scale {
    private final double lo;
    private final double hi;
    private final double logLo;
    private final double logHi;

    public LogScale(double lo, double hi) {
        if (!(lo > 0)) {
            lo = hi > 0 ? hi / 1000 : 1;
        }
        if (!(hi > lo)) {
            hi = lo * 10;
        }
        this.lo = lo;
        this.hi = hi;
        this.logLo = Math.log10(lo);
        this.logHi = Math.log10(hi);
    }

    @Override
    public double ratio(double value) {
        if (!(value > 0)) {
            return Double.NEGATIVE_INFINITY;
        }
        return (Math.log10(value) - logLo) / (logHi - logLo);
    }

    @Override
    public List<Tick> ticks(int target) {
        List<Tick> out = new ArrayList<>();
        int firstDecade = (int) Math.floor(logLo + 1e-9);
        int lastDecade = (int) Math.ceil(logHi - 1e-9);
        boolean minor = lastDecade - firstDecade <= Math.max(2, target / 3);
        for (int d = firstDecade; d <= lastDecade; d++) {
            double base = Math.pow(10, d);
            for (int m : minor ? new int[]{1, 2, 5} : new int[]{1}) {
                double v = base * m;
                if (v < lo * (1 - 1e-9) || v > hi * (1 + 1e-9)) {
                    continue;
                }
                out.add(new Tick(ratio(v), label(v), m == 1, v));
            }
        }
        return out;
    }

    private static String label(double v) {
        if (v >= 1e4 || v < 1e-2) {
            int e = (int) Math.round(Math.log10(v));
            double mant = v / Math.pow(10, e);
            return Math.abs(mant - 1) < 1e-9 ? "1e" + e : String.format(Locale.ROOT, "%.0fe%d", mant, e);
        }
        return NiceTicks.format(v, v >= 1 ? 1 : v);
    }

    @Override
    public double min() {
        return lo;
    }

    @Override
    public double max() {
        return hi;
    }
}
