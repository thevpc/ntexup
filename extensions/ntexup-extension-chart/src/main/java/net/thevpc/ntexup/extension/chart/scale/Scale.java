package net.thevpc.ntexup.extension.chart.scale;

import java.util.List;

/** Maps data values to a ratio on {@code [0, 1]} along an axis and produces its ticks. */
public interface Scale {
    /** Position of {@code value} on the axis, 0 at the start, 1 at the end (may fall outside for values off the domain). */
    double ratio(double value);

    /** Ticks for roughly {@code target} labels. */
    List<Tick> ticks(int target);

    double min();

    double max();

    /** True for scales whose values are category indexes ({@code 0..n-1}), where marks sit in a band. */
    default boolean isBand() {
        return false;
    }

    /** Width of one band as a ratio of the axis; 0 for continuous scales. */
    default double bandRatio() {
        return 0;
    }
}
