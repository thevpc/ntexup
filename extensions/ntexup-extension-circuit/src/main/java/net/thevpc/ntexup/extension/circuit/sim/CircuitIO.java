package net.thevpc.ntexup.extension.circuit.sim;

import java.util.Locale;

/** Netlist text: SPICE and Qucs export, and a reader for the simple SPICE subset (R C L V I D, DC and SIN sources). */
public final class CircuitIO {
    private CircuitIO() {
    }

    private static String n(Circuit c, int node) {
        return node == 0 ? "0" : c.nodeNames.get(node);
    }

    private static String num(double v) {
        return Circuit.format(v).replace("µ", "u").replace("M", "meg").replace("G", "g");
    }

    /** A SPICE deck: one line per element, models for the semiconductors, and a .tran line when {@code tstop > 0}. */
    public static String toSpice(Circuit c, String title, double tstop) {
        StringBuilder sb = new StringBuilder("* ").append(title == null ? "ntexup circuit" : title).append('\n');
        StringBuilder models = new StringBuilder();
        for (Element e : c.elements) {
            String nm = e.name;
            switch (e.type) {
                case RESISTOR, LAMP, POT -> sb.append(prefix(nm, "R")).append(' ').append(n(c, e.pins[0])).append(' ').append(n(c, e.pins[1])).append(' ').append(num(e.value)).append('\n');
                case CAPACITOR -> sb.append(prefix(nm, "C")).append(' ').append(n(c, e.pins[0])).append(' ').append(n(c, e.pins[1])).append(' ').append(num(e.value)).append('\n');
                case INDUCTOR -> sb.append(prefix(nm, "L")).append(' ').append(n(c, e.pins[0])).append(' ').append(n(c, e.pins[1])).append(' ').append(num(e.value)).append('\n');
                case VSOURCE -> sb.append(prefix(nm, "V")).append(' ').append(n(c, e.pins[0])).append(' ').append(n(c, e.pins[1])).append(" DC ").append(num(e.wave == null ? e.value : e.wave.at(0)))
                        .append(e.acMag != 0 ? " AC " + num(e.acMag) : "").append('\n');
                case ISOURCE -> sb.append(prefix(nm, "I")).append(' ').append(n(c, e.pins[0])).append(' ').append(n(c, e.pins[1])).append(" DC ").append(num(e.value)).append('\n');
                case DIODE, LED, ZENER -> {
                    sb.append(prefix(nm, "D")).append(' ').append(n(c, e.pins[0])).append(' ').append(n(c, e.pins[1])).append(" M").append(e.type.name()).append('\n');
                    models.append(".model M").append(e.type.name()).append(" D(IS=").append(String.format(Locale.ROOT, "%g", e.param("is", e.type == Element.Type.LED ? 1e-18 : 1e-14)))
                            .append(" N=").append(e.param("n", e.type == Element.Type.LED ? 2.0 : 1.0)).append(e.type == Element.Type.ZENER ? " BV=" + e.param("vz", 5.1) : "").append(")\n");
                }
                case NPN, PNP -> {
                    sb.append(prefix(nm, "Q")).append(' ').append(n(c, e.pins[0])).append(' ').append(n(c, e.pins[1])).append(' ').append(n(c, e.pins[2])).append(" M").append(e.type.name()).append('\n');
                    models.append(".model M").append(e.type.name()).append(' ').append(e.type.name()).append("(IS=").append(String.format(Locale.ROOT, "%g", e.param("is", 1e-15))).append(" BF=").append(e.param("bf", 100)).append(")\n");
                }
                case NMOS, PMOS -> {
                    sb.append(prefix(nm, "M")).append(' ').append(n(c, e.pins[0])).append(' ').append(n(c, e.pins[1])).append(' ').append(n(c, e.pins[2])).append(' ').append(n(c, e.pins[2])).append(" M").append(e.type.name()).append('\n');
                    models.append(".model M").append(e.type.name()).append(' ').append(e.type == Element.Type.NMOS ? "NMOS" : "PMOS").append("(LEVEL=1 VTO=").append(e.param("vth", 2.0)).append(" KP=").append(String.format(Locale.ROOT, "%g", e.param("k", 2e-3))).append(")\n");
                }
                case SWITCH -> sb.append("* switch ").append(nm).append(' ').append(n(c, e.pins[0])).append(' ').append(n(c, e.pins[1])).append(e.closed ? " (closed)" : " (open)").append('\n');
                case OPAMP -> sb.append("* opamp ").append(nm).append(" out=").append(n(c, e.pins[0])).append(" +=").append(n(c, e.pins[1])).append(" -=").append(n(c, e.pins[2])).append('\n');
                default -> sb.append("* ").append(e.type).append(' ').append(nm).append('\n');
            }
        }
        sb.append(models);
        sb.append(tstop > 0 ? ".tran " + num(tstop / 1000) + " " + num(tstop) + "\n" : ".op\n").append(".end\n");
        return sb.toString();
    }

    private static String prefix(String name, String letter) {
        return name.toUpperCase(Locale.ROOT).startsWith(letter) ? name : letter + name;
    }

    /** A Qucs netlist ({@code .net}); parts Qucs has no direct equivalent for are left as comments. */
    public static String toQucs(Circuit c, double tstop) {
        StringBuilder sb = new StringBuilder("# Qucs netlist written by ntexup\n");
        for (Element e : c.elements) {
            String a = q(c, e.pins[0]), b = e.pins.length > 1 ? q(c, e.pins[1]) : "gnd";
            switch (e.type) {
                case RESISTOR, LAMP, POT -> sb.append("R:").append(e.name).append(' ').append(a).append(' ').append(b).append(" R=\"").append(num(e.value)).append("\" Temp=\"26.85\"\n");
                case CAPACITOR -> sb.append("C:").append(e.name).append(' ').append(a).append(' ').append(b).append(" C=\"").append(num(e.value)).append("\"\n");
                case INDUCTOR -> sb.append("L:").append(e.name).append(' ').append(a).append(' ').append(b).append(" L=\"").append(num(e.value)).append("\"\n");
                case VSOURCE -> sb.append("Vdc:").append(e.name).append(' ').append(a).append(' ').append(b).append(" U=\"").append(num(e.wave == null ? e.value : e.wave.at(0))).append("\"\n");
                case ISOURCE -> sb.append("Idc:").append(e.name).append(' ').append(a).append(' ').append(b).append(" I=\"").append(num(e.value)).append("\"\n");
                case DIODE, LED, ZENER -> sb.append("Diode:").append(e.name).append(' ').append(a).append(' ').append(b).append(" Is=\"").append(String.format(Locale.ROOT, "%g", e.param("is", 1e-14))).append("\" N=\"").append(e.param("n", 1.0)).append("\"\n");
                case NPN, PNP -> sb.append("BJT:").append(e.name).append(' ').append(q(c, e.pins[1])).append(' ').append(q(c, e.pins[0])).append(' ').append(q(c, e.pins[2])).append(" gnd Type=\"").append(e.type == Element.Type.NPN ? "npn" : "pnp").append("\"\n");
                case NMOS, PMOS -> sb.append("MOSFET:").append(e.name).append(' ').append(q(c, e.pins[0])).append(' ').append(q(c, e.pins[1])).append(' ').append(q(c, e.pins[2])).append(' ').append(q(c, e.pins[2])).append(" Type=\"").append(e.type == Element.Type.NMOS ? "nfet" : "pfet").append("\"\n");
                case OPAMP -> sb.append("OpAmp:").append(e.name).append(' ').append(q(c, e.pins[1])).append(' ').append(q(c, e.pins[2])).append(' ').append(a).append(" G=\"").append(num(e.param("gain", 1e5))).append("\"\n");
                default -> sb.append("# ").append(e.type).append(' ').append(e.name).append('\n');
            }
        }
        sb.append(tstop > 0 ? ".TR:TR1 Type=\"lin\" Start=\"0\" Stop=\"" + num(tstop) + "\" Points=\"1000\"\n" : ".DC:DC1\n");
        return sb.toString();
    }

    private static String q(Circuit c, int node) {
        return node == 0 ? "gnd" : c.nodeNames.get(node);
    }

    /** Reads {@code R C L V I D} lines (and DC / SIN sources); other lines are ignored. */
    public static Circuit parseSpice(String text) {
        Circuit c = new Circuit();
        for (String raw : text.split("\\R")) {
            String line = raw.strip();
            if (line.isEmpty() || line.startsWith("*") || line.startsWith(".")) {
                continue;
            }
            String[] t = line.split("\\s+");
            if (t.length < 3) {
                continue;
            }
            char k = Character.toUpperCase(t[0].charAt(0));
            switch (k) {
                case 'R', 'C', 'L' -> {
                    Element e = new Element(t[0], k == 'R' ? Element.Type.RESISTOR : k == 'C' ? Element.Type.CAPACITOR : Element.Type.INDUCTOR, c.node(t[1]), c.node(t[2]));
                    e.value = Circuit.parseValue(t[3]);
                    c.add(e);
                }
                case 'D' -> c.add(new Element(t[0], Element.Type.DIODE, c.node(t[1]), c.node(t[2])));
                case 'V', 'I' -> {
                    Element e = new Element(t[0], k == 'V' ? Element.Type.VSOURCE : Element.Type.ISOURCE, c.node(t[1]), c.node(t[2]));
                    String rest = line.substring(line.indexOf(t[2]) + t[2].length()).strip();
                    String low = rest.toLowerCase(Locale.ROOT);
                    if (low.startsWith("sin")) {
                        String[] a = rest.substring(rest.indexOf('(') + 1, rest.indexOf(')')).trim().split("[\\s,]+");
                        double off = Circuit.parseValue(a[0]), amp = Circuit.parseValue(a[1]), f = Circuit.parseValue(a[2]);
                        e.wave = Waveform.sine(off, amp, f, 0);
                        e.acMag = amp;
                    } else {
                        String v = low.startsWith("dc") ? rest.substring(2).strip().split("\\s+")[0] : rest.split("\\s+")[0];
                        e.value = Circuit.parseValue(v);
                        e.wave = Waveform.dc(e.value);
                    }
                    c.add(e);
                }
                default -> {
                }
            }
        }
        return c;
    }
}
