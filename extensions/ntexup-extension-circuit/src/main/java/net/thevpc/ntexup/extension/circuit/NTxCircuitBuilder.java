package net.thevpc.ntexup.extension.circuit;

import net.thevpc.ntexup.api.document.elem2d.NTxBounds2D;
import net.thevpc.ntexup.api.engine.NTxNodeBuilderContext;
import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.extension.NTxNodeBuilder;
import net.thevpc.ntexup.api.parser.NTxAllArgumentReader;
import net.thevpc.ntexup.api.renderer.NTxPageScratch;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.api.renderer.NTxReveal;
import net.thevpc.ntexup.extension.circuit.sim.Circuit;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NObjectElementBuilder;

import java.awt.Color;
import java.awt.geom.Rectangle2D;
import java.util.List;

/**
 * {@code circuit(name: "rc", tstop: 10ms) { resistor(name: "R1", value: "1k", at: (3, 2), nodes: ("in", "out")) ... }}: a schematic
 * that is also solved. Parts sit on a grid ({@code at} is the centre, pins one unit away), wires are drawn between the
 * pins that share a net name, the circuit is simulated, and current flows as dots along the wires, lamps glow,
 * switches close, meters read. See the user guide for the parts and the properties.
 */
public class NTxCircuitBuilder implements NTxNodeBuilder {
    public static final String CIRCUIT = "circuit";

    @Override
    public void build(NTxNodeBuilderContext builderContext) {
        builderContext.id(CIRCUIT)
                .parseParam().matchesAny().end()
                .processChildren(this::processChildren)
                .renderComponent(this::render);
    }

    private void processChildren(NTxAllArgumentReader info, NTxNodeBuilderContext buildContext) {
        info.node().setUserObject("circuit-def", CircuitModel.load(info.element()));
    }

    private static final class Cache {
        String signature;
        CircuitRun run;
    }

    private static double dbl(NTxRendererContext ctx, String name, double def) {
        NElement e = ctx.computePropertyValue(name).orNull();
        if (e == null) {
            return def;
        }
        e = ctx.evalExpression(e).orElse(e);
        try {
            return Circuit.parseElement(e);
        } catch (RuntimeException ex) {
            return def;
        }
    }

    private static boolean flag(NTxRendererContext ctx, String name, boolean def) {
        NElement e = ctx.computePropertyValue(name).orNull();
        return e == null ? def : NTxValue.of(e).asBoolean().orElse(true);
    }

    @SuppressWarnings("unchecked")
    private void render(NTxRendererContext ctx) {
        NTxBounds2D b = ctx.selfBounds2D();
        List<CircuitModel.Def> defs = (List<CircuitModel.Def>) ctx.node().getUserObject("circuit-def").orNull();
        if (b == null || defs == null || b.minX() == null || b.widthX() == null || b.widthX() < 30 || b.widthY() < 30) {
            return;
        }
        CircuitModel model = CircuitModel.build(ctx, defs);
        if (model.parts.isEmpty()) {
            return;
        }
        double tstop = dbl(ctx, "tstop", 0);
        double dt = dbl(ctx, "dt", tstop > 0 ? tstop / 1500 : 0);
        double play = dbl(ctx, "play", 6);
        boolean loop = flag(ctx, "loop", true);
        double staticAt = dbl(ctx, "static-at", -1);
        boolean uic = flag(ctx, "uic", true);
        String sig = signature(model, tstop, dt, play, loop, staticAt, uic);
        Cache cache = ctx.node().getAndSetRenderCache(Cache.class, false, Cache::new).get();
        if (!sig.equals(cache.signature)) {
            cache.run = new CircuitRun(model, tstop, dt, play, loop, staticAt, uic);
            cache.signature = sig;
        }
        CircuitRun run = cache.run;
        String name = NTxValue.of(ctx.computePropertyValue("name").orNull()).asStringOrName().orNull();
        if (name == null) {
            name = ctx.node().name();
        }
        NTxPageScratch.put(ctx.session(), "circuit:" + (name == null ? "" : name), run);
        NTxPageScratch.put(ctx.session(), "circuit:", run);
        double clock = ctx.isAnimate() && NTxReveal.motion(ctx) == NTxReveal.Motion.FULL ? ctx.pageElapsedSeconds() : 0;
        boolean animate = ctx.isAnimate() && NTxReveal.motion(ctx) == NTxReveal.Motion.FULL;
        double[] cues = times(ctx, "cues");
        int step = cues.length == 0 ? run.stepAt(clock, animate) : stepWithCues(ctx, run, cues, animate, clock);
        int clicksReached = 0;
        for (int i = 1; i <= cues.length && NTxReveal.reached(ctx, i); i++) {
            clicksReached = i;
        }
        ctx.renderDump().ifPresent(d -> {
            NObjectElementBuilder ob = NElement.ofObjectBuilder("circuit");
            ob.add("parts", NElement.ofInt(model.parts.size()));
            ob.add("nodes", NElement.ofInt(model.circuit.nodeCount()));
            ob.add("steps", NElement.ofInt(run.solution.steps()));
            d.dump(ctx, "circuit", ob.build());
        });
        if (ctx.isDry()) {
            return;
        }
        CircuitPainter.Look look = new CircuitPainter.Look();
        if (ctx.getForegroundColor(false) instanceof Color fg) {
            look.ink = fg;
        }
        NElement accent = ctx.node().getPropertyValue("color").orNull();
        Color ac = accent == null ? null : NTxValue.of(accent).asColor().orNull();
        if (ac != null) {
            look.accent = ac;
        } else {
            NElement dc = ctx.getVarValue("documentColors").orNull();
            if (dc != null && dc.isAnyArray() && !dc.asArray().get().children().isEmpty()) {
                Color c0 = NTxValue.of(dc.asArray().get().children().get(0)).asColor().orNull();
                if (c0 != null) {
                    look.accent = c0;
                }
            }
        }
        look.iec = "iec".equalsIgnoreCase(NTxValue.of(ctx.computePropertyValue("style").orNull()).asStringOrName().orElse("ansi"));
        look.showValues = flag(ctx, "values", true);
        look.showVoltages = flag(ctx, "show-voltages", false);
        look.colorByVoltage = "voltage".equalsIgnoreCase(NTxValue.of(ctx.computePropertyValue("wire-color").orNull()).asStringOrName().orElse("plain"));
        look.dots = flag(ctx, "current", true);
        look.fontScale = dbl(ctx, "font-scale", 1);
        look.highlight.addAll(strings(ctx, "highlight"));
        NElement ch = ctx.computePropertyValue("cue-highlight").orNull();
        if (ch != null && clicksReached > 0) {
            NElement ev = ctx.evalExpression(ch).orElse(ch);
            List<NElement> lists = ev.isAnyArray() ? ev.asArray().get().children() : List.of();
            if (clicksReached <= lists.size()) {
                NElement one = lists.get(clicksReached - 1);
                look.highlight.clear();
                for (NElement n : one.isAnyArray() ? one.asArray().get().children() : List.of(one)) {
                    look.highlight.add(NTxValue.of(n).asStringOrName().orElse(""));
                }
            }
        }
        new CircuitPainter(model, run, look).paint(ctx.graphics().graphics2D(), new Rectangle2D.Double(b.minX(), b.minY(), b.widthX(), b.widthY()), step, clock, animate);
        if (animate && (run.timed() || true)) {
            ctx.requestAnimationFrame(true);
        }
    }

    private static List<String> strings(NTxRendererContext ctx, String name) {
        NElement e = ctx.computePropertyValue(name).orNull();
        List<String> out = new java.util.ArrayList<>();
        if (e != null) {
            NElement ev = ctx.evalExpression(e).orElse(e);
            for (NElement i : ev.isAnyArray() ? ev.asArray().get().children() : List.of(ev)) {
                out.add(NTxValue.of(i).asStringOrName().orElse(""));
            }
        }
        return out;
    }

    private static double[] times(NTxRendererContext ctx, String name) {
        NElement e = ctx.computePropertyValue(name).orNull();
        if (e == null) {
            return new double[0];
        }
        NElement ev = ctx.evalExpression(e).orElse(e);
        List<NElement> items = ev.isAnyArray() ? ev.asArray().get().children() : ev.isAnyTuple() ? ev.asTuple().get().params() : List.of(ev);
        double[] out = new double[items.size()];
        for (int i = 0; i < out.length; i++) {
            try {
                out[i] = Circuit.parseElement(items.get(i));
            } catch (RuntimeException ex) {
                out[i] = 0;
            }
        }
        return out;
    }

    /**
     * {@code cues: [2ms, 5ms]}: the run is cut into segments, each played after a click: the first from 0 to 2 ms
     * (as the page shows), the next on the first click from 2 to 5 ms, then on the second click from 5 ms to {@code tstop}.
     * Still output shows the busiest instant as usual.
     */
    private static int stepWithCues(NTxRendererContext ctx, CircuitRun run, double[] cues, boolean animate, double clock) {
        if (!animate) {
            return run.stepAt(0, false);
        }
        int n = cues.length;
        int j = 0;
        for (int i = 1; i <= n && NTxReveal.reached(ctx, i); i++) {
            j = i;
        }
        double start = j == 0 ? 0 : cues[j - 1];
        double end = j == n ? run.tstop : cues[j];
        double segPlay = run.play / (n + 1);
        double elapsed;
        var life = ctx.pageLifecycle().orNull();
        if (j == 0) {
            elapsed = clock;
        } else {
            var steps = life == null ? null : life.revealSteps();
            long ms = steps == null ? Long.MAX_VALUE : steps.elapsedMillis(j, life.showElapsedMillis());
            elapsed = ms == Long.MAX_VALUE ? Double.MAX_VALUE : ms / 1000.0;
        }
        double t = start + Math.min(1, elapsed / segPlay) * (end - start);
        return run.solution.indexAt(t);
    }

    private static String signature(CircuitModel m, double tstop, double dt, double play, boolean loop, double staticAt, boolean uic) {
        StringBuilder sb = new StringBuilder();
        for (Part p : m.parts) {
            sb.append(p.kind).append(p.name).append(p.valueText).append(String.join(",", p.nets)).append(p.closed).append(java.util.Arrays.toString(p.toggles)).append(p.rot).append(p.x).append(p.y).append(';');
        }
        for (var e : m.circuit.elements) {
            sb.append(e.name).append(e.value).append(e.acMag).append(e.params).append(e.wave == null ? 0 : e.wave.at(0.000123)).append(e.wave == null ? 0 : e.wave.at(0.00987)).append(';');
        }
        return sb.append(tstop).append('/').append(dt).append('/').append(play).append(loop).append(staticAt).append(uic).toString();
    }
}
