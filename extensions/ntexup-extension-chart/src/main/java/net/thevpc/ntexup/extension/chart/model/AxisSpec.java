package net.thevpc.ntexup.extension.chart.model;

public final class AxisSpec {
    public String label;
    public Double min;
    public Double max;
    /** linear, log, time or band (band is chosen automatically when categories are given) */
    public String scale = "linear";
    public boolean grid = true;
    public boolean visible = true;
    public int ticks = 6;
    /** keep zero in the domain (bars and areas always do) */
    public boolean includeZero;
    public boolean reverse;
    /** printf pattern for tick labels, e.g. {@code %.0f%%} or {@code $%,.0f}; value axes only */
    public String format;
}
