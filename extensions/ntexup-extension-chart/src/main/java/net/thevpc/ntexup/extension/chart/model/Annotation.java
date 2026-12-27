package net.thevpc.ntexup.extension.chart.model;

import java.awt.Color;

/** Reference lines and bands, point callouts and derived lines drawn over the plot. */
public final class Annotation {
    public enum Kind {HLINE, VLINE, HBAND, VBAND, LABEL, TREND, MOVING_AVERAGE}

    public Kind kind;
    /** HLINE/VLINE: a; bands: a..b; LABEL: x=a, y=b; TREND/MOVING_AVERAGE: a = series index, b = window */
    public double a;
    public double b;
    public String text;
    public Color color;
    public String dash = "dashed";
}
