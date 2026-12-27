package net.thevpc.ntexup.extension.chart.scale;

import java.util.ArrayList;
import java.util.List;

public class LinearScale implements Scale {
    private final double lo;
    private final double hi;

    public LinearScale(double lo, double hi) {
        if (!(hi > lo)) {
            hi = lo + 1;
        }
        this.lo = lo;
        this.hi = hi;
    }

    @Override
    public double ratio(double value) {
        return (value - lo) / (hi - lo);
    }

    @Override
    public List<Tick> ticks(int target) {
        double step = NiceTicks.niceStep(hi - lo, target);
        List<Tick> out = new ArrayList<>();
        for (double v : NiceTicks.values(lo, hi, target)) {
            out.add(new Tick(ratio(v), NiceTicks.format(v, step), true, v));
        }
        return out;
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
