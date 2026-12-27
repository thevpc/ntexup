package net.thevpc.ntexup.extension.chart;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.extension.chart.model.Annotation;
import net.thevpc.ntexup.extension.chart.model.AxisSpec;
import net.thevpc.ntexup.extension.chart.model.ChartSeries;
import net.thevpc.ntexup.extension.chart.model.ChartSpec;
import net.thevpc.ntexup.extension.chart.scale.TimeScale;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NObjectElement;
import net.thevpc.nuts.elem.NPairElement;
import net.thevpc.nuts.elem.NTupleElement;
import net.thevpc.nuts.expr.NExprContextBuilder;
import net.thevpc.nuts.expr.NExprMutableContext;
import net.thevpc.nuts.expr.NExprNode;
import net.thevpc.nuts.expr.NExprVar;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.nuts.util.NOptional;

import java.awt.Color;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** Reads the children of {@code chart} and turns them, with the node properties, into a {@link ChartSpec}. */
final class ChartDefs {
    private ChartDefs() {
    }

    /** One series child as written: its kind ({@code line}, {@code bar}...), its properties and an optional function. */
    static final class SeriesDef {
        String element;
        final Map<String, NElement> props = new LinkedHashMap<>();
        String fVar;
        NElement fExpr;
    }

    static List<SeriesDef> load(NElement element, NTxNodeBuilderContext buildContext) {
        List<SeriesDef> out = new ArrayList<>();
        net.thevpc.nuts.elem.NListContainerElement list = element.asListContainer().orNull();
        if (list == null || list.isAnyTuple()) {
            return out;
        }
        for (NElement child : list.children()) {
            String name = null;
            List<NElement> items = new ArrayList<>();
            if (child.isAnyObject()) {
                NObjectElement o = child.asObject().get();
                name = o.name().orNull();
                items.addAll(o.params().orElse(List.of()));
                items.addAll(o.children());
            } else if (child.isAnyTuple()) {
                NTupleElement t = child.asTuple().get();
                name = t.name().orNull();
                items.addAll(t.params());
            }
            if (name == null) {
                if (!child.isNamedPair()) {
                    buildContext.log(NMsg.ofC("unexpected chart child %s", child));
                }
                continue;
            }
            SeriesDef d = new SeriesDef();
            d.element = name.toLowerCase(Locale.ROOT).replace("_", "-");
            for (NElement e : items) {
                if (e.isNamedPair()) {
                    NPairElement p = e.asPair().get();
                    d.props.put(p.key().asStringValue().get(), p.value());
                } else if (e.isPair()) {
                    NPairElement p = e.asPair().get();
                    NElement k = p.key();
                    if (k.isNamedTuple("f")) {
                        NTupleElement t = k.asTuple().get();
                        if (t.params().size() == 1 && t.params().get(0).isName()) {
                            d.fVar = t.params().get(0).asNameValue().get();
                            d.fExpr = p.value();
                        }
                    }
                } else if (e.isName() || e.isAnyString()) {
                    String v = e.asStringValue().get();
                    if (!d.props.containsKey("name") && e.isAnyString()) {
                        d.props.put("name", e);
                    } else {
                        d.props.put(v, NElement.ofTrue());
                    }
                }
            }
            out.add(d);
        }
        return out;
    }

    // ---------------------------------------------------------------- evaluation helpers

    private static NElement prop(NTxRendererContext ctx, String name) {
        return ctx.computePropertyValue(name).orNull();
    }

    private static String str(NTxRendererContext ctx, String name, String def) {
        NElement e = prop(ctx, name);
        return e == null ? def : NTxValue.of(e).asStringOrName().orElse(def);
    }

    private static double dbl(NTxRendererContext ctx, String name, double def) {
        NElement e = prop(ctx, name);
        return e == null ? def : NTxValue.of(e).asDoubleOrNumber().orElse(def);
    }

    private static Double dblOrNull(NTxRendererContext ctx, String name) {
        NElement e = prop(ctx, name);
        return e == null ? null : NTxValue.of(e).asDoubleOrNumber().orNull();
    }

    private static boolean flag(NTxRendererContext ctx, String name, boolean def) {
        NElement e = prop(ctx, name);
        if (e == null) {
            return def;
        }
        return NTxValue.of(e).asBoolean().orElse(true);
    }

    private static NElement ev(NTxRendererContext ctx, NElement e) {
        if (e == null) {
            return null;
        }
        return ctx.evalExpression(e).orElse(e);
    }

    static double[] doubles(NTxRendererContext ctx, NElement e, boolean time) {
        e = ev(ctx, e);
        if (e == null) {
            return null;
        }
        if (time) {
            String[] s = NTxValue.of(e).asStringArray().orNull();
            if (s != null) {
                double[] out = new double[s.length];
                for (int i = 0; i < s.length; i++) {
                    try {
                        out[i] = TimeScale.parse(s[i]);
                    } catch (Exception ex) {
                        out[i] = Double.NaN;
                    }
                }
                return out;
            }
        }
        double[] d = NTxValue.of(e).asDoubleArray().orNull();
        if (d != null) {
            return d;
        }
        return null;
    }

    static String[] strings(NTxRendererContext ctx, NElement e) {
        e = ev(ctx, e);
        return e == null ? null : NTxValue.of(e).asStringArray().orNull();
    }

    // ---------------------------------------------------------------- spec building

    static ChartSpec build(NTxRendererContext ctx, List<SeriesDef> defs, NTxBounds2D box) {
        ChartSpec spec = new ChartSpec();
        spec.title = str(ctx, "title", null);
        String defaultType = str(ctx, "type", "line").toLowerCase(Locale.ROOT);
        spec.legend = str(ctx, "legend", "top").toLowerCase(Locale.ROOT);
        if (prop(ctx, "legend") != null && NTxValue.of(prop(ctx, "legend")).asBoolean().orNull() == Boolean.FALSE) {
            spec.legend = "none";
        }
        spec.stack = str(ctx, "stack", "none").toLowerCase(Locale.ROOT);
        if (prop(ctx, "stack") != null && NTxValue.of(prop(ctx, "stack")).asBoolean().orNull() == Boolean.TRUE) {
            spec.stack = "stack";
        }
        spec.horizontal = flag(ctx, "horizontal", "barh".equals(defaultType) || "horizontal-bar".equals(defaultType));
        spec.dataLabels = flag(ctx, "data-labels", false);
        spec.labelFormat = str(ctx, "label-format", null);
        spec.bandGap = dbl(ctx, "bar-gap", 0.25);
        spec.colorMap = str(ctx, "color-map", "viridis");
        String[] cats = strings(ctx, prop(ctx, "categories"));
        if (cats != null && cats.length > 0) {
            spec.categories = List.of(cats);
        }
        axis(ctx, spec.x, "x");
        axis(ctx, spec.y, "y");
        axis(ctx, spec.y2, "y2");
        if (spec.categories != null && !spec.horizontal) {
            spec.x.scale = "band";
        }
        NTxChartSupport.applyLook(ctx, spec, box);
        // series
        boolean timeX = "time".equals(spec.x.scale);
        for (SeriesDef d : defs) {
            switch (d.element) {
                case "hline", "vline", "hband", "vband", "label", "trend", "moving-average", "reference" -> annotation(ctx, spec, d);
                default -> series(ctx, spec, d, defaultType, timeX);
            }
        }
        loadCsv(ctx, spec, defaultType, timeX);
        // property shorthand: chart(values: [...]) or chart(y: [...], x: [...]) with no children
        if (spec.series.isEmpty()) {
            SeriesDef d = new SeriesDef();
            d.element = defaultType;
            for (String k : new String[]{"values", "y", "x", "name"}) {
                NElement e = prop(ctx, k);
                if (e != null) {
                    d.props.put(k, e);
                }
            }
            if (!d.props.isEmpty()) {
                series(ctx, spec, d, defaultType, timeX);
            }
        }
        if ("histogram".equals(defaultType)) {
            histogram(ctx, spec);
        } else if ("waterfall".equals(defaultType)) {
            waterfall(ctx, spec);
        }
        return spec;
    }

    /** Replaces raw samples by bar counts over equal-width bins ({@code bins}, default by Sturges' rule). */
    private static void histogram(NTxRendererContext ctx, ChartSpec spec) {
        double lo = Double.POSITIVE_INFINITY, hi = Double.NEGATIVE_INFINITY;
        int total = 0;
        for (ChartSeries s : spec.series) {
            for (double v : s.y) {
                if (Double.isFinite(v)) {
                    lo = Math.min(lo, v);
                    hi = Math.max(hi, v);
                    total++;
                }
            }
        }
        if (total == 0) {
            return;
        }
        int bins = (int) dbl(ctx, "bins", Math.max(3, Math.ceil(Math.log(total) / Math.log(2) + 1)));
        bins = Math.max(1, Math.min(200, bins));
        if (hi == lo) {
            hi = lo + 1;
        }
        double w = (hi - lo) / bins;
        List<String> cats = new ArrayList<>();
        for (int i = 0; i < bins; i++) {
            cats.add(net.thevpc.ntexup.extension.chart.scale.NiceTicks.format(lo + i * w, w) + "–" + net.thevpc.ntexup.extension.chart.scale.NiceTicks.format(lo + (i + 1) * w, w));
        }
        for (ChartSeries s : spec.series) {
            double[] counts = new double[bins];
            for (double v : s.y) {
                if (Double.isFinite(v)) {
                    counts[Math.min(bins - 1, (int) ((v - lo) / w))]++;
                }
            }
            s.y = counts;
            s.x = null;
            s.kind = ChartSeries.Kind.BAR;
        }
        spec.categories = cats;
        spec.x.scale = "band";
        spec.bandGap = Math.min(spec.bandGap, 0.04);
        spec.y.includeZero = true;
    }

    /** Turns one series of deltas into floating bars: a hidden base plus up, down and total bars, stacked. */
    private static void waterfall(NTxRendererContext ctx, ChartSpec spec) {
        if (spec.series.isEmpty()) {
            return;
        }
        double[] deltas = spec.series.get(0).y;
        double[] totalsIdx = doubles(ctx, prop(ctx, "totals"), false);
        boolean[] isTotal = new boolean[deltas.length];
        if (totalsIdx != null) {
            for (double t : totalsIdx) {
                if (t >= 0 && t < isTotal.length) {
                    isTotal[(int) t] = true;
                }
            }
        }
        int n = deltas.length;
        double[] base = new double[n], up = new double[n], down = new double[n], tot = new double[n];
        double run = 0;
        for (int i = 0; i < n; i++) {
            if (isTotal[i]) {
                tot[i] = deltas[i] != 0 ? deltas[i] : run;
                run = tot[i];
            } else if (deltas[i] >= 0) {
                base[i] = run;
                up[i] = deltas[i];
                run += deltas[i];
            } else {
                run += deltas[i];
                base[i] = run;
                down[i] = -deltas[i];
            }
        }
        spec.series.clear();
        spec.stack = "stack";
        String[] names = {null, "increase", "decrease", "total"};
        double[][] data = {base, up, down, tot};
        Color[] cols = {new Color(0, 0, 0, 0), new Color(0x16a34a), new Color(0xdc2626), new Color(0x2563eb)};
        for (int k = 0; k < 4; k++) {
            ChartSeries s = new ChartSeries();
            s.name = names[k];
            s.kind = ChartSeries.Kind.BAR;
            s.y = data[k];
            s.color = cols[k];
            s.group = "waterfall";
            spec.series.add(s);
        }
        spec.legend = "none";
        spec.y.includeZero = true;
    }

    /** {@code csv: "text"} or {@code csv-file: "path"}: first column is x (or the categories), the others are series. */
    private static void loadCsv(NTxRendererContext ctx, ChartSpec spec, String defaultType, boolean timeX) {
        CsvData fromOther = anySource(ctx);
        if (fromOther == null) {
            fromOther = jsonOrTable(ctx);
        }
        String text = null;
        NElement inline = ev(ctx, prop(ctx, "csv"));
        if (inline != null) {
            text = NTxValue.of(inline).asString().orNull();
        }
        NElement file = prop(ctx, "csv-file");
        if (text == null && file != null) {
            try {
                text = ctx.resolvePath(ev(ctx, file)).readString();
            } catch (Exception ex) {
                ctx.log(NMsg.ofC("chart: cannot read %s: %s", file, ex.getMessage()));
            }
        }
        if (text == null && fromOther == null) {
            return;
        }
        CsvData csv = fromOther != null ? fromOther : CsvData.parse(text);
        if (csv.header.size() < 2 || csv.rows.isEmpty()) {
            return;
        }
        boolean xNumeric = csv.numericColumn(0) && !"band".equals(spec.x.scale);
        double[] xs = null;
        if (spec.categories == null && !xNumeric && !timeX) {
            List<String> cats = new ArrayList<>();
            for (int r = 0; r < csv.rows.size(); r++) {
                cats.add(csv.cell(r, 0));
            }
            spec.categories = cats;
            if (!spec.horizontal) {
                spec.x.scale = "band";
            }
        } else if (timeX) {
            xs = new double[csv.rows.size()];
            for (int r = 0; r < xs.length; r++) {
                try {
                    xs[r] = TimeScale.parse(csv.cell(r, 0));
                } catch (Exception ex) {
                    xs[r] = Double.NaN;
                }
            }
        } else {
            xs = new double[csv.rows.size()];
            for (int r = 0; r < xs.length; r++) {
                xs[r] = csv.number(r, 0);
            }
        }
        List<String> only = null;
        String[] cols = strings(ctx, prop(ctx, "columns"));
        if (cols != null) {
            only = List.of(cols);
        }
        for (int c = 1; c < csv.header.size(); c++) {
            if (only != null && !only.contains(csv.header.get(c))) {
                continue;
            }
            ChartSeries s = new ChartSeries();
            s.name = csv.header.get(c);
            s.kind = kindOf(defaultType);
            s.y = new double[csv.rows.size()];
            for (int r = 0; r < s.y.length; r++) {
                s.y[r] = csv.number(r, c);
            }
            s.x = xs;
            spec.series.add(s);
        }
    }

    /**
     * {@code json: "[{...}, ...]"} / {@code json-file:} (an array of objects: the first key is the x axis or the categories,
     * the other keys are series) or {@code table: [[header...], [row...], ...]}.
     */
    private static CsvData jsonOrTable(NTxRendererContext ctx) {
        return jsonOrTableImpl(ctx);
    }

    /**
     * One property for every source: {@code file:}, {@code source:}, {@code csv:}, {@code json:}, {@code table:} (and the older
     * {@code csv-file:}, {@code json-file:}) take either the data itself or the path of a file (relative to the document);
     * the format comes from the key or the extension ({@code .json}, {@code .csv}, {@code .tsv}, {@code .txt}) or the content.
     */
    private static CsvData anySource(NTxRendererContext ctx) {
        for (String key : new String[]{"file", "source", "csv", "json", "table", "csv-file", "json-file", "data-file"}) {
            NElement e = ev(ctx, prop(ctx, key));
            if (e == null || !(e.isAnyString() || e.isName())) {
                continue; // arrays (inline tables) are handled by jsonOrTable
            }
            String value = e.asStringValue().orElse("").strip();
            if (value.isEmpty()) {
                continue;
            }
            String text = value;
            String name = key;
            boolean inline = value.indexOf('\n') >= 0 || value.startsWith("[") || value.startsWith("{");
            if (!inline) {
                try {
                    var path = ctx.resolvePath(e);
                    text = path.readString();
                    name = path.name().toLowerCase(Locale.ROOT);
                } catch (Exception ex) {
                    if (key.equals("csv") || key.equals("json")) {
                        // a short inline csv such as "a,b" is not a path: fall through to the old readers
                        continue;
                    }
                    ctx.log(NMsg.ofC("chart: cannot read %s: %s", value, ex.getMessage()).asWarning(), ctx.source());
                    continue;
                }
            }
            boolean json = name.endsWith(".json") || key.startsWith("json") || text.stripLeading().startsWith("[") || text.stripLeading().startsWith("{");
            if (json) {
                CsvData d = parseJson(ctx, text);
                if (d != null) {
                    return d;
                }
            } else {
                return CsvData.parse(text.replace('\t', ','));
            }
        }
        return null;
    }

    private static CsvData jsonOrTableImpl(NTxRendererContext ctx) {
        NElement table = ev(ctx, prop(ctx, "table"));
        if (table != null && table.isAnyArray()) {
            CsvData d = new CsvData();
            boolean first = true;
            for (NElement row : table.asArray().get().children()) {
                List<NElement> cells = row.isAnyArray() ? row.asArray().get().children() : row.isAnyTuple() ? row.asTuple().get().params() : List.of();
                List<String> cs = new ArrayList<>();
                for (NElement c : cells) {
                    cs.add(c.isAnyString() || c.isName() ? c.asStringValue().orElse("") : c.toString().replace("\"", ""));
                }
                if (first) {
                    d.header.addAll(cs);
                    first = false;
                } else {
                    d.rows.add(cs);
                }
            }
            return d;
        }
        String text = null;
        NElement inline = ev(ctx, prop(ctx, "json"));
        if (inline != null) {
            text = NTxValue.of(inline).asString().orNull();
        }
        NElement file = prop(ctx, "json-file");
        if (text == null && file != null) {
            try {
                text = ctx.resolvePath(ev(ctx, file)).readString();
            } catch (Exception ex) {
                ctx.log(NMsg.ofC("chart: cannot read %s: %s", file, ex.getMessage()).asWarning(), ctx.source());
            }
        }
        if (text == null) {
            return null;
        }
        return parseJson(ctx, text);
    }

    private static CsvData parseJson(NTxRendererContext ctx, String text) {
        try {
            NElement root = net.thevpc.nuts.elem.NElementReader.ofTson().read(text);
            if (!root.isAnyArray()) {
                return null;
            }
            CsvData d = new CsvData();
            for (NElement item : root.asArray().get().children()) {
                if (!item.isAnyObject()) {
                    continue;
                }
                List<NPairElement> pairs = new ArrayList<>();
                for (NElement c : item.asObject().get().children()) {
                    if (c.isPair()) {
                        pairs.add(c.asPair().get());
                    }
                }
                if (d.header.isEmpty()) {
                    for (NPairElement p : pairs) {
                        d.header.add(p.key().asStringValue().orElse(p.key().toString().replace("\"", "")));
                    }
                }
                List<String> row = new ArrayList<>();
                for (NPairElement p : pairs) {
                    NElement v = p.value();
                    row.add(v.isAnyString() ? v.asStringValue().orElse("") : v.toString());
                }
                d.rows.add(row);
            }
            return d.header.size() >= 2 ? d : null;
        } catch (RuntimeException ex) {
            ctx.log(NMsg.ofC("chart: cannot parse json: %s", ex.getMessage()).asWarning(), ctx.source());
            return null;
        }
    }

    private static void axis(NTxRendererContext ctx, AxisSpec a, String name) {
        a.label = str(ctx, name + "-label", null);
        a.min = dblOrNull(ctx, name + "-min");
        a.max = dblOrNull(ctx, name + "-max");
        a.scale = str(ctx, name + "-scale", a.scale).toLowerCase(Locale.ROOT);
        a.grid = flag(ctx, name + "-grid", flag(ctx, "grid", true));
        a.ticks = (int) dbl(ctx, name + "-ticks", 6);
        a.includeZero = flag(ctx, name + "-zero", false);
        a.reverse = flag(ctx, name + "-reverse", false);
        a.format = str(ctx, name + "-format", null);
    }

    private static ChartSeries.Kind kindOf(String s) {
        return switch (s) {
            case "bar", "column", "barh" -> ChartSeries.Kind.BAR;
            case "area" -> ChartSeries.Kind.AREA;
            case "scatter", "bubble", "points" -> ChartSeries.Kind.SCATTER;
            case "box", "boxplot" -> ChartSeries.Kind.BOX;
            case "candle", "candlestick", "ohlc" -> ChartSeries.Kind.CANDLE;
            case "step" -> ChartSeries.Kind.STEP;
            case "smooth", "spline" -> ChartSeries.Kind.SMOOTH;
            default -> ChartSeries.Kind.LINE;
        };
    }

    private static void series(NTxRendererContext ctx, ChartSpec spec, SeriesDef d, String defaultType, boolean timeX) {
        ChartSeries s = new ChartSeries();
        String type = d.element.equals("series") ? ev(ctx, d.props.get("type")) == null ? defaultType : NTxValue.of(ev(ctx, d.props.get("type"))).asStringOrName().orElse(defaultType) : d.element;
        s.kind = kindOf(type.toLowerCase(Locale.ROOT));
        if (s.kind == ChartSeries.Kind.LINE && spec.smoothDefault) {
            s.kind = ChartSeries.Kind.SMOOTH;
        }
        NElement nameE = ev(ctx, d.props.containsKey("name") ? d.props.get("name") : d.props.get("title"));
        s.name = nameE == null ? null : NTxValue.of(nameE).asString().orNull();
        s.y = doubles(ctx, firstOf(d, "values", "y", "median", "close"), false);
        s.low = doubles(ctx, d.props.get("low"), false);
        s.high = doubles(ctx, d.props.get("high"), false);
        s.q1 = doubles(ctx, d.props.get("q1"), false);
        s.q3 = doubles(ctx, d.props.get("q3"), false);
        s.open = doubles(ctx, d.props.get("open"), false);
        s.x = doubles(ctx, d.props.get("x"), timeX);
        s.size = doubles(ctx, firstOf(d, "size", "sizes"), false);
        s.error = doubles(ctx, firstOf(d, "error", "err"), false);
        s.colorValue = doubles(ctx, firstOf(d, "color-values", "color-value"), false);
        s.pointLabels = strings(ctx, firstOf(d, "labels", "point-labels"));
        if (d.fExpr != null) {
            sampleFunction(ctx, spec, s, d, timeX);
        }
        String csv = null;
        NElement csvE = ev(ctx, d.props.get("csv"));
        if (csvE != null) {
            csv = NTxValue.of(csvE).asString().orNull();
        }
        if (s.y == null && csv == null) {
            return;
        }
        if (s.y == null) {
            return;
        }
        if (s.x != null && s.x.length > s.y.length) {
            s.x = java.util.Arrays.copyOf(s.x, s.y.length);
        }
        NElement c = ev(ctx, d.props.get("color"));
        s.color = c == null ? null : NTxValue.of(c).asColor().orNull();
        s.width = numberOr(ctx, d, "width", numberOr(ctx, d, "line-width", 2));
        NElement m = ev(ctx, d.props.get("marker"));
        s.marker = m == null ? null : NTxValue.of(m).asStringOrName().orNull();
        NElement axis = ev(ctx, d.props.get("axis"));
        s.axis = axis == null ? "left" : NTxValue.of(axis).asStringOrName().orElse("left").toLowerCase(Locale.ROOT);
        NElement g = ev(ctx, d.props.get("group"));
        s.group = g == null ? null : NTxValue.of(g).asStringOrName().orNull();
        NElement dash = ev(ctx, d.props.get("dash"));
        s.dash = dash == null ? "solid" : NTxValue.of(dash).asStringOrName().orElse("solid");
        s.opacity = numberOr(ctx, d, "opacity", Double.NaN);
        spec.series.add(s);
    }

    private static NElement firstOf(SeriesDef d, String... names) {
        for (String n : names) {
            if (d.props.containsKey(n)) {
                return d.props.get(n);
            }
        }
        return null;
    }

    private static double numberOr(NTxRendererContext ctx, SeriesDef d, String name, double def) {
        NElement e = ev(ctx, d.props.get(name));
        return e == null ? def : NTxValue.of(e).asDoubleOrNumber().orElse(def);
    }

    private static void sampleFunction(NTxRendererContext ctx, ChartSpec spec, ChartSeries s, SeriesDef d, boolean timeX) {
        double lo = -5, hi = 5;
        int n = 200;
        double[] range = doubles(ctx, firstOf(d, "range", "domain"), false);
        if (range == null) {
            NElement e = prop(ctx, "x-range");
            range = e == null ? null : doubles(ctx, e, false);
        }
        if (range != null && range.length >= 2) {
            lo = range[0];
            hi = range[1];
        }
        n = (int) numberOr(ctx, d, "samples", dbl(ctx, "samples", 200));
        n = Math.max(2, Math.min(5000, n));
        NExprMutableContext ex = NExprContextBuilder.of().declareBuiltins().declareMathConstants().declareMathFunctions().buildMutable();
        String text = d.fExpr.isAnyString() ? d.fExpr.asStringValue().get() : d.fExpr.toString();
        NOptional<NExprNode> parsed = ex.parse(text);
        if (!parsed.isPresent()) {
            ctx.log(NMsg.ofC("chart: cannot parse %s", text));
            return;
        }
        double[] xs = new double[n];
        double[] ys = new double[n];
        for (int i = 0; i < n; i++) {
            double x = lo + (hi - lo) * i / (n - 1);
            xs[i] = x;
            final double xv = x;
            NOptional<Object> r = parsed.get().eval(ex.childContext().declareVar(NExprVar.ofVar(d.fVar, xv)).build());
            ys[i] = NTxValue.of(r.orNull()).asDoubleOrNumber().orElse(Double.NaN);
        }
        s.x = xs;
        s.y = ys;
        if (s.marker == null) {
            s.marker = "none";
        }
    }

    private static void annotation(NTxRendererContext ctx, ChartSpec spec, SeriesDef d) {
        Annotation a = new Annotation();
        NElement text = ev(ctx, firstOf(d, "text", "label", "title"));
        a.text = text == null ? null : NTxValue.of(text).asString().orNull();
        NElement c = ev(ctx, d.props.get("color"));
        a.color = c == null ? null : NTxValue.of(c).asColor().orNull();
        NElement dash = ev(ctx, d.props.get("dash"));
        a.dash = dash == null ? "dashed" : NTxValue.of(dash).asStringOrName().orElse("dashed");
        double v = numberOr(ctx, d, "at", numberOr(ctx, d, "value", numberOr(ctx, d, "y", numberOr(ctx, d, "x", 0))));
        switch (d.element) {
            case "hline" -> {
                a.kind = Annotation.Kind.HLINE;
                a.a = v;
            }
            case "vline" -> {
                a.kind = Annotation.Kind.VLINE;
                a.a = numberOr(ctx, d, "at", numberOr(ctx, d, "x", 0));
            }
            case "hband" -> {
                a.kind = Annotation.Kind.HBAND;
                a.a = numberOr(ctx, d, "from", numberOr(ctx, d, "min", 0));
                a.b = numberOr(ctx, d, "to", numberOr(ctx, d, "max", 0));
            }
            case "vband" -> {
                a.kind = Annotation.Kind.VBAND;
                a.a = numberOr(ctx, d, "from", numberOr(ctx, d, "min", 0));
                a.b = numberOr(ctx, d, "to", numberOr(ctx, d, "max", 0));
            }
            case "label" -> {
                a.kind = Annotation.Kind.LABEL;
                a.a = numberOr(ctx, d, "x", 0);
                a.b = numberOr(ctx, d, "y", 0);
            }
            case "trend" -> {
                a.kind = Annotation.Kind.TREND;
                a.a = numberOr(ctx, d, "series", 0);
            }
            case "moving-average" -> {
                a.kind = Annotation.Kind.MOVING_AVERAGE;
                a.a = numberOr(ctx, d, "series", 0);
                a.b = numberOr(ctx, d, "window", 3);
            }
            default -> {
                return;
            }
        }
        spec.annotations.add(a);
    }

    // ---------------------------------------------------------------- dump

    static NElement toDump(ChartSpec spec) {
        net.thevpc.nuts.elem.NObjectElementBuilder ob = NElement.ofObjectBuilder();
        if (spec.title != null) {
            ob.add("title", NElement.of(spec.title));
        }
        net.thevpc.nuts.elem.NArrayElementBuilder series = NElement.ofArrayBuilder();
        for (ChartSeries s : spec.series) {
            net.thevpc.nuts.elem.NObjectElementBuilder o = NElement.ofObjectBuilder();
            if (s.name != null) {
                o.add("name", NElement.of(s.name));
            }
            o.add("kind", NElement.of(s.kind.name().toLowerCase(Locale.ROOT)));
            o.add("count", NElement.of(s.size()));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < Math.min(s.size(), 512); i++) {
                if (i > 0) {
                    sb.append(' ');
                }
                sb.append(num(s.x(i))).append(',').append(num(s.y[i]));
            }
            o.add("points", NElement.of(sb.toString()));
            series.add(o.build());
        }
        ob.add("series", series.build());
        ob.add("annotations", NElement.of(spec.annotations.size()));
        return ob.build();
    }

    private static String num(double v) {
        double r = Math.round(v * 1e6) / 1e6;
        return r == Math.rint(r) && Math.abs(r) < 1e15 ? String.valueOf((long) r) : String.valueOf(r);
    }
}
