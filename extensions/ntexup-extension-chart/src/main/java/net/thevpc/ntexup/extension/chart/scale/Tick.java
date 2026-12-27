package net.thevpc.ntexup.extension.chart.scale;

/** A tick position as a ratio on {@code [0, 1]} of the axis, its label, and whether it is a major tick. */
public record Tick(double position, String label, boolean major, double value) {
    public Tick(double position, String label, boolean major) {
        this(position, label, major, Double.NaN);
    }

}
