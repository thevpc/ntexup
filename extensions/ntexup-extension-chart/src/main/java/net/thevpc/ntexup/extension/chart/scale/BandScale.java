package net.thevpc.ntexup.extension.chart.scale;

import java.util.ArrayList;
import java.util.List;

/** Category axis: category {@code i} sits in the middle of band {@code i}; values are indexes {@code 0..n-1}. */
public class BandScale implements Scale {
    private final List<String> categories;

    public BandScale(List<String> categories) {
        this.categories = new ArrayList<>(categories);
        if (this.categories.isEmpty()) {
            this.categories.add("");
        }
    }

    public List<String> categories() {
        return categories;
    }

    @Override
    public double ratio(double index) {
        return (index + 0.5) / categories.size();
    }

    @Override
    public List<Tick> ticks(int target) {
        List<Tick> out = new ArrayList<>();
        int n = categories.size();
        int every = Math.max(1, (int) Math.ceil((double) n / Math.max(1, target)));
        for (int i = 0; i < n; i += every) {
            out.add(new Tick(ratio(i), categories.get(i), true));
        }
        return out;
    }

    @Override
    public double min() {
        return -0.5;
    }

    @Override
    public double max() {
        return categories.size() - 0.5;
    }

    @Override
    public boolean isBand() {
        return true;
    }

    @Override
    public double bandRatio() {
        return 1.0 / categories.size();
    }
}
