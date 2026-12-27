package net.thevpc.ntexup.extension.chart.model;

import java.awt.Color;
import java.util.ArrayList;
import java.util.List;

/** Everything needed to draw a chart: data, axes, annotations and the look. */
public final class ChartSpec {
    public String title;
    public final List<ChartSeries> series = new ArrayList<>();
    public final List<Annotation> annotations = new ArrayList<>();
    public final AxisSpec x = new AxisSpec();
    public final AxisSpec y = new AxisSpec();
    public final AxisSpec y2 = new AxisSpec();
    /** category names for a band x axis (or the value axis when {@link #horizontal}) */
    public List<String> categories;
    /** none, stack or percent: how bar and area series with the same group pile up */
    public String stack = "none";
    /** horizontal bars: categories on the vertical axis */
    public boolean horizontal;
    /** top, right, bottom or none */
    public String legend = "top";
    public boolean dataLabels;
    public String labelFormat;
    public double fontSize = 12;
    public List<Color> palette = new ArrayList<>();
    public Color text = new Color(0x1f2937);
    public Color gridColor = new Color(0, 0, 0, 40);
    public Color axisColor = new Color(0, 0, 0, 160);
    public Color background;
    /** gap between category groups as a share of the band, 0..1 */
    public double bandGap = 0.25;
    /** name of a colour map used for points that carry a colour value */
    public String colorMap = "viridis";
    public boolean smoothDefault;
}
