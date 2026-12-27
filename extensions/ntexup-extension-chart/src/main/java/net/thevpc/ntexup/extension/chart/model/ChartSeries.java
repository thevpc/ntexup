package net.thevpc.ntexup.extension.chart.model;

import java.awt.Color;

/** One data series: its values and how it is drawn. Arrays are parallel (same index = same point). */
public final class ChartSeries {
    public enum Kind {LINE, STEP, SMOOTH, AREA, BAR, SCATTER, BOX, CANDLE}

    public String name;
    public Kind kind = Kind.LINE;
    /** x values; for a category axis the category index (0..n-1). May be null: then the index is used. */
    public double[] x;
    public double[] y;
    /** optional per point: marker size (bubble), symmetric error, colour value for the colour map */
    public double[] size;
    public double[] error;
    public double[] colorValue;
    /** BOX: y is the median; CANDLE: y is the close. low/high are the whiskers, q1/q3 the box, open the candle's open */
    public double[] low, high, q1, q3, open;
    public String[] pointLabels;
    public Color color;
    public double width = 2;
    /** circle, square, diamond, triangle, cross or none */
    public String marker;
    /** {@code left} or {@code right} value axis */
    public String axis = "left";
    /** series with the same non-null group stack on each other when the chart is stacked */
    public String group;
    public double opacity = Double.NaN;
    /** dash pattern name: solid, dashed, dotted */
    public String dash = "solid";

    public int size() {
        return y == null ? 0 : y.length;
    }

    public double x(int i) {
        return x == null || i >= x.length ? i : x[i];
    }
}
