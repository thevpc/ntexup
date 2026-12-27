package net.thevpc.ntexup.extension.circuit;

import net.thevpc.ntexup.api.eval.NTxValue;
import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.extension.circuit.sim.Circuit;
import net.thevpc.ntexup.extension.circuit.sim.Element;
import net.thevpc.ntexup.extension.circuit.sim.Waveform;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NObjectElement;
import net.thevpc.nuts.elem.NPairElement;
import net.thevpc.nuts.elem.NTupleElement;
import net.thevpc.nuts.text.NMsg;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** The drawn parts of a {@code circuit} and the solver netlist built from them. */
final class CircuitModel {
    final List<Part> parts = new ArrayList<>();
    final Circuit circuit = new Circuit();

    /** One child as written: kind and properties (values still unevaluated). */
    static final class Def {
        String kind;
        final Map<String, NElement> props = new LinkedHashMap<>();
    }

    static List<Def> load(NElement element) {
        List<Def> out = new ArrayList<>();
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
                continue;
            }
            Def d = new Def();
            d.kind = Symbols.canonical(name);
            for (NElement e : items) {
                if (e.isNamedPair()) {
                    NPairElement p = e.asPair().get();
                    d.props.put(p.key().asStringValue().get(), p.value());
                } else if ((e.isAnyString() || e.isName()) && !d.props.containsKey("name")) {
                    d.props.put("name", e);
                } else if (e.isName()) {
                    d.props.put(e.asStringValue().get(), NElement.ofTrue());
                }
            }
            out.add(d);
        }
        return out;
    }

    private static NElement ev(NTxRendererContext ctx, NElement e) {
        return e == null ? null : ctx.evalExpression(e).orElse(e);
    }

    private static String str(NTxRendererContext ctx, Def d, String key) {
        NElement e = ev(ctx, d.props.get(key));
        if (e == null) {
            return null;
        }
        return NTxValue.of(e).asStringOrName().orElse(e.isNumber() ? String.valueOf(e.asDoubleValue().orElse(0.0)) : null);
    }

    private static double num(NTxRendererContext ctx, Def d, String key, double def) {
        NElement e = ev(ctx, d.props.get(key));
        if (e == null) {
            return def;
        }
        try {
            return Circuit.parseElement(e);
        } catch (RuntimeException ex) {
            return def;
        }
    }

    private static List<Double> numbers(NTxRendererContext ctx, Def d, String key) {
        NElement e = ev(ctx, d.props.get(key));
        if (e == null) {
            return null;
        }
        List<NElement> items = e.isAnyTuple() ? e.asTuple().get().params() : e.isAnyArray() ? e.asArray().get().children() : List.of(e);
        List<Double> out = new ArrayList<>();
        for (NElement i : items) {
            double v;
            try {
                v = Circuit.parseElement(i);
            } catch (RuntimeException ex) {
                v = 0.0;
            }
            out.add(v);
        }
        return out;
    }

    static CircuitModel build(NTxRendererContext ctx, List<Def> defs) {
        CircuitModel m = new CircuitModel();
        int auto = 0;
        for (Def d : defs) {
            if (!Symbols.KINDS.contains(d.kind) && !d.kind.equals("xnor")) {
                ctx.log(NMsg.ofC("circuit: unknown part '%s'", d.kind).asWarning(), ctx.source());
                continue;
            }
            Part p = new Part();
            p.kind = d.kind;
            p.name = str(ctx, d, "name");
            if (p.name == null) {
                p.name = (d.kind.equals("ground") ? "GND" : d.kind.substring(0, 1).toUpperCase(Locale.ROOT)) + (++auto);
            }
            p.valueText = str(ctx, d, "value");
            p.label = str(ctx, d, "label");
            List<Double> at = numbers(ctx, d, "at");
            if (at == null || at.size() < 2) {
                ctx.log(NMsg.ofC("circuit: %s needs at: (x, y)", p.name).asWarning(), ctx.source());
                continue;
            }
            p.x = at.get(0);
            p.y = at.get(1);
            p.rot = (int) num(ctx, d, "rot", d.props.containsKey("vertical") ? 90 : 0);
            String nodesText = null;
            NElement ne = ev(ctx, d.props.get("nodes"));
            List<String> nets = new ArrayList<>();
            if (ne != null) {
                List<NElement> items = ne.isAnyTuple() ? ne.asTuple().get().params() : ne.isAnyArray() ? ne.asArray().get().children() : List.of(ne);
                for (NElement i : items) {
                    nets.add(NTxValue.of(i).asStringOrName().orElse(i.isNumber() ? String.valueOf((int) (double) i.asDoubleValue().get()) : "?"));
                }
            }
            double[][] pins = p.pins();
            if (d.kind.equals("ground")) {
                nets.clear();
                nets.add("0");
            }
            if (nets.size() != pins.length) {
                ctx.log(NMsg.ofC("circuit: %s needs %s nodes, got %s", p.name, pins.length, nets.size()).asWarning(), ctx.source());
                continue;
            }
            p.nets = nets.toArray(new String[0]);
            p.state = str(ctx, d, "state");
            m.addElement(ctx, d, p);
            m.parts.add(p);
        }
        return m;
    }

    private void addElement(NTxRendererContext ctx, Def d, Part p) {
        Element.Type type = switch (p.kind) {
            case "resistor" -> Element.Type.RESISTOR;
            case "capacitor" -> Element.Type.CAPACITOR;
            case "inductor" -> Element.Type.INDUCTOR;
            case "vsource", "battery", "vsine" -> Element.Type.VSOURCE;
            case "isource" -> Element.Type.ISOURCE;
            case "switch" -> Element.Type.SWITCH;
            case "diode" -> Element.Type.DIODE;
            case "led" -> Element.Type.LED;
            case "zener" -> Element.Type.ZENER;
            case "npn" -> Element.Type.NPN;
            case "pnp" -> Element.Type.PNP;
            case "nmos" -> Element.Type.NMOS;
            case "pmos" -> Element.Type.PMOS;
            case "opamp" -> Element.Type.OPAMP;
            case "transformer" -> Element.Type.TRANSFORMER;
            case "lamp", "motor" -> Element.Type.LAMP;
            case "fuse" -> Element.Type.RESISTOR;
            case "pot" -> Element.Type.POT;
            case "voltmeter" -> Element.Type.RESISTOR; // very high resistance
            case "ammeter" -> Element.Type.RESISTOR; // very low resistance
            default -> null;
        };
        if (type == null) {
            return; // drawing only
        }
        int[] pins = new int[p.nets.length];
        for (int i = 0; i < pins.length; i++) {
            pins[i] = circuit.node(p.nets[i]);
        }
        Element e = new Element(p.name, type, pins);
        double def = switch (p.kind) {
            case "resistor" -> 1000;
            case "capacitor" -> 1e-6;
            case "inductor" -> 1e-3;
            case "vsource", "battery" -> 5;
            case "vsine" -> 0;
            case "isource" -> 1e-3;
            case "lamp" -> 50;
            case "motor" -> 20;
            case "fuse" -> 0.01;
            case "pot" -> 10000;
            case "voltmeter" -> 1e9;
            case "ammeter" -> 1e-6;
            case "transformer" -> 1;
            default -> 0;
        };
        e.value = num(ctx, d, "value", def);
        if (p.kind.equals("switch")) {
            e.closed = NTxValue.of(ev(ctx, d.props.get("closed"))).asBoolean().orElse(false);
            double close = num(ctx, d, "close-at", Double.NaN), open = num(ctx, d, "open-at", Double.NaN);
            List<Double> t = new ArrayList<>();
            if (!Double.isNaN(close)) {
                t.add(close);
            }
            if (!Double.isNaN(open)) {
                t.add(open);
            }
            java.util.Collections.sort(t);
            e.toggles = t.stream().mapToDouble(Double::doubleValue).toArray();
            p.closed = e.closed;
            p.toggles = e.toggles;
        }
        double thenAt = num(ctx, d, "then-at", Double.NaN);
        if (!Double.isNaN(thenAt) && d.props.containsKey("then-value")) {
            e.changeTimes = new double[]{thenAt};
            e.changeValues = new double[]{num(ctx, d, "then-value", e.value)};
            p.valueText = (p.valueText == null ? Circuit.format(e.value) : p.valueText) + " → " + Circuit.format(e.changeValues[0]) + " @" + Circuit.format(thenAt) + "s";
        }
        e.wave = wave(ctx, d, e.value);
        e.acMag = num(ctx, d, "ac", 0);
        for (String key : new String[]{"is", "n", "vz", "bf", "br", "k", "vth", "lambda", "gain", "vsat", "ron", "roff"}) {
            if (d.props.containsKey(key)) {
                e.params.put(key, num(ctx, d, key, 0));
            }
        }
        if (p.kind.equals("vsine") && e.acMag == 0) {
            List<Double> s = numbers(ctx, d, "sine");
            if (s != null && !s.isEmpty()) {
                e.acMag = s.get(0);
            }
        }
        p.element = circuit.elements.size();
        p.type = type;
        circuit.add(e);
    }

    /** {@code sine: (amp, freq[, offset[, phase]])}, {@code square: (low, high, freq[, duty])}, {@code pulse: (...)}, {@code step: (v1, v2, delay[, rise])}. */
    private static Waveform wave(NTxRendererContext ctx, Def d, double dc) {
        List<Double> s = numbers(ctx, d, "sine");
        if (s != null && s.size() >= 2) {
            return Waveform.sine(s.size() > 2 ? s.get(2) : 0, s.get(0), s.get(1), s.size() > 3 ? s.get(3) : 0);
        }
        List<Double> q = numbers(ctx, d, "square");
        if (q != null && q.size() >= 3) {
            return Waveform.square(q.get(0), q.get(1), q.get(2), q.size() > 3 ? q.get(3) : 0.5);
        }
        List<Double> p = numbers(ctx, d, "pulse");
        if (p != null && p.size() >= 7) {
            return Waveform.pulse(p.get(0), p.get(1), p.get(2), p.get(3), p.get(4), p.get(5), p.get(6));
        }
        List<Double> st = numbers(ctx, d, "step");
        if (st != null && st.size() >= 3) {
            return Waveform.step(st.get(0), st.get(1), st.get(2), st.size() > 3 ? st.get(3) : 0);
        }
        return Waveform.dc(dc);
    }
}
