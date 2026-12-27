package net.thevpc.ntexup.extension.circuit;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.renderer.NTxPageScratch;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.renderer.NTxReveal;
import net.thevpc.ntexup.extension.chart.NTxChartSupport;
import net.thevpc.ntexup.extension.chart.model.Annotation;
import net.thevpc.ntexup.extension.chart.model.ChartSeries;
import net.thevpc.ntexup.extension.chart.model.ChartSpec;
import net.thevpc.ntexup.extension.circuit.sim.Element;
import net.thevpc.ntexup.extension.circuit.sim.Simulator;
import net.thevpc.ntexup.extension.circuit.sim.Solution;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.text.NMsg;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * {@code scope(of: "rc", probes: ["out", "I(R1)", "V(a,b)"])}: traces of a {@code circuit} declared earlier on the page,
 * with a cursor at the instant the schematic is showing. {@code bode(of: "rc", probe: "out", from: 10, to: 1e5)}: its
 * small-signal gain (dB) and phase against frequency. Both are drawn with the chart layer.
 */
public class NTxScopeBuilder implements NTxNodeBuilder {
    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id("scope")
                .parseParam().matchesNamedPair("of", "probes", "title", "tstop").then()
                .parseParam().matchesStringOrName().storeName("of").ignoreDuplicates(true).then()
                .renderComponent(this::render);
    }

    static CircuitRun find(NTxRendererContext ctx) {
        String of = NTxValue.of(ctx.computePropertyValue("of").orNull()).asStringOrName().orElse("");
        CircuitRun r = NTxPageScratch.get(ctx.session(), "circuit:" + of, CircuitRun.class);
        if (r == null) {
            ctx.log(NMsg.ofC("circuit '%s' not found on this page before this node (declare the circuit first)", of).asWarning(), ctx.source());
        }
        return r;
    }

    private void render(NTxRendererContext ctx) {
        NTxBounds2D b = ctx.selfBounds2D();
        CircuitRun run = find(ctx);
        if (run == null || b == null || b.minX() == null || b.widthX() < 30 || ctx.isDry()) {
            return;
        }
        Solution s = run.solution;
        NElement pe = ctx.computePropertyValue("probes").orNull();
        List<String> probes = new ArrayList<>();
        if (pe != null) {
            NElement ev = ctx.evalExpression(pe).orElse(pe);
            List<NElement> items = ev.isAnyArray() ? ev.asArray().get().children() : List.of(ev);
            for (NElement i : items) {
                probes.add(NTxValue.of(i).asStringOrName().orElse(""));
            }
        }
        if (probes.isEmpty()) {
            for (int n = 1; n < s.circuit.nodeCount(); n++) {
                probes.add(s.circuit.nodeNames.get(n));
            }
        }
        double scale = run.tstop >= 1 ? 1 : run.tstop >= 1e-3 ? 1e3 : run.tstop >= 1e-6 ? 1e6 : 1e9;
        String unit = scale == 1 ? "s" : scale == 1e3 ? "ms" : scale == 1e6 ? "µs" : "ns";
        ChartSpec spec = new ChartSpec();
        spec.title = NTxValue.of(ctx.computePropertyValue("title").orNull()).asStringOrName().orNull();
        spec.x.label = "time (" + unit + ")";
        spec.legend = probes.size() > 1 ? "top" : "none";
        NTxChartSupport.applyLook(ctx, spec, b);
        int stride = Math.max(1, s.steps() / 900);
        for (String probe : probes) {
            double[] y = trace(s, probe);
            if (y == null) {
                ctx.log(NMsg.ofC("scope: unknown probe %s", probe).asWarning(), ctx.source());
                continue;
            }
            int n = (s.steps() + stride - 1) / stride;
            ChartSeries cs = new ChartSeries();
            cs.name = probe;
            cs.x = new double[n];
            cs.y = new double[n];
            for (int i = 0; i < n; i++) {
                cs.x[i] = s.time[Math.min(s.steps() - 1, i * stride)] * scale;
                cs.y[i] = y[Math.min(s.steps() - 1, i * stride)];
            }
            cs.marker = "none";
            spec.series.add(cs);
        }
        boolean animate = ctx.isAnimate() && NTxReveal.motion(ctx) == NTxReveal.Motion.FULL;
        double clock = animate ? ctx.pageElapsedSeconds() : 0;
        Annotation cursor = new Annotation();
        cursor.kind = Annotation.Kind.VLINE;
        cursor.a = run.timeAt(run.stepAt(clock, animate)) * scale;
        cursor.dash = "solid";
        cursor.color = new java.awt.Color(0xdc2626);
        spec.annotations.add(cursor);
        NTxChartSupport.paint(ctx, spec, "line", 1, b);
        if (animate) {
            ctx.requestAnimationFrame(true);
        }
    }

    /** {@code out}, {@code V(a)}, {@code V(a,b)} or {@code I(R1)} as a trace over the run. */
    static double[] trace(Solution s, String probe) {
        String p = probe.strip();
        String low = p.toLowerCase(Locale.ROOT);
        if (low.startsWith("i(") && low.endsWith(")")) {
            String name = p.substring(2, p.length() - 1).strip();
            return s.circuit.find(name) == null ? null : s.current(name);
        }
        if (low.startsWith("v(") && low.endsWith(")")) {
            String[] nodes = p.substring(2, p.length() - 1).split(",");
            double[] a = s.trace(nodes[0].strip());
            if (nodes.length < 2) {
                return a;
            }
            double[] bb = s.trace(nodes[1].strip());
            double[] d = new double[a.length];
            for (int i = 0; i < d.length; i++) {
                d[i] = a[i] - bb[i];
            }
            return d;
        }
        if (s.circuit.nodes.containsKey(p) || low.equals("0")) {
            return s.trace(p);
        }
        return null;
    }

    /** {@code bode(of:, probe:, from:, to:, points:)}. */
    public static class Bode implements NTxNodeBuilder {
        @Override
        public void build(NTxNodeBuilderContext builderContext) {
            builderContext.id("bode")
                    .parseParam().matchesNamedPair("of", "probe", "from", "to", "points", "title").then()
                    .parseParam().matchesStringOrName().storeName("of").ignoreDuplicates(true).then()
                    .renderComponent(this::render);
        }

        private static double num(NTxRendererContext ctx, String name, double def) {
            NElement e = ctx.computePropertyValue(name).orNull();
            if (e == null) {
                return def;
            }
            e = ctx.evalExpression(e).orElse(e);
            try {
                return net.thevpc.ntexup.extension.circuit.sim.Circuit.parseElement(e);
            } catch (RuntimeException ex) {
                return def;
            }
        }

        private void render(NTxRendererContext ctx) {
            NTxBounds2D b = ctx.selfBounds2D();
            CircuitRun run = find(ctx);
            if (run == null || b == null || b.minX() == null || b.widthX() < 30 || b.widthY() < 40 || ctx.isDry()) {
                return;
            }
            String probe = NTxValue.of(ctx.computePropertyValue("probe").orNull()).asStringOrName().orElse("out");
            double from = Math.max(1e-3, num(ctx, "from", 10)), to = Math.max(from * 2, num(ctx, "to", 1e5));
            int points = (int) Math.max(8, Math.min(400, num(ctx, "points", 80)));
            double[] f = new double[points];
            for (int i = 0; i < points; i++) {
                f[i] = from * Math.pow(to / from, (double) i / (points - 1));
            }
            var circuit = run.model.circuit;
            boolean anyAc = false;
            for (Element e : circuit.elements) {
                anyAc |= e.type == Element.Type.VSOURCE && e.acMag != 0;
            }
            if (!anyAc) {
                for (Element e : circuit.elements) {
                    if (e.type == Element.Type.VSOURCE) {
                        e.acMag = 1;
                        break;
                    }
                }
            }
            double[][] r = new Simulator(circuit).ac(probe, f);
            ChartSpec mag = new ChartSpec(), ph = new ChartSpec();
            mag.title = NTxValue.of(ctx.computePropertyValue("title").orNull()).asStringOrName().orNull();
            for (ChartSpec sp : new ChartSpec[]{mag, ph}) {
                sp.legend = "none";
                sp.x.scale = "log";
                NTxChartSupport.applyLook(ctx, sp, b);
            }
            mag.y.label = "gain (dB)";
            ph.y.label = "phase (°)";
            ph.x.label = "frequency (Hz)";
            ChartSeries ms = new ChartSeries(), ps = new ChartSeries();
            ms.x = f;
            ps.x = f;
            ms.y = new double[points];
            ps.y = new double[points];
            for (int i = 0; i < points; i++) {
                ms.y[i] = 20 * Math.log10(Math.max(1e-12, r[i][0]));
                ps.y[i] = r[i][1];
            }
            ms.marker = "none";
            ps.marker = "none";
            mag.series.add(ms);
            ph.series.add(ps);
            if (b.widthY() < 140) {
                // not enough height for two charts with their text: the gain alone
                mag.x.label = "frequency (Hz)";
                NTxChartSupport.paint(ctx, mag, "line", 1, b);
                return;
            }
            double half = b.widthY() / 2;
            NTxBounds2D top = NTxBounds2D.ofWidth(b.minX(), b.minY(), b.widthX(), half);
            NTxBounds2D bottom = NTxBounds2D.ofWidth(b.minX(), b.minY() + half, b.widthX(), half);
            NTxChartSupport.paint(ctx, mag, "line", 1, top);
            NTxChartSupport.paint(ctx, ph, "line", 1, bottom);
        }
    }
}
