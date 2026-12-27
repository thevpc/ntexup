package net.thevpc.ntexup.extension.circuit.sim;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** A netlist: named nodes (ground is "0", "gnd" or "ground") and elements. */
public final class Circuit {
    public final Map<String, Integer> nodes = new LinkedHashMap<>();
    public final List<String> nodeNames = new ArrayList<>();
    public final List<Element> elements = new ArrayList<>();

    public Circuit() {
        nodes.put("0", 0);
        nodeNames.add("0");
    }

    public int node(String name) {
        String n = name == null ? "0" : name.strip();
        String low = n.toLowerCase(Locale.ROOT);
        if (low.equals("gnd") || low.equals("ground") || low.equals("0") || low.isEmpty()) {
            return 0;
        }
        Integer i = nodes.get(n);
        if (i == null) {
            i = nodeNames.size();
            nodes.put(n, i);
            nodeNames.add(n);
        }
        return i;
    }

    public Element add(Element e) {
        elements.add(e);
        return e;
    }

    public Element find(String name) {
        for (Element e : elements) {
            if (e.name.equals(name)) {
                return e;
            }
        }
        return null;
    }

    public int nodeCount() {
        return nodeNames.size();
    }

    // ---------------------------------------------------------------- engineering notation

    /** Parses {@code 4.7k}, {@code 100n}, {@code 2meg}, {@code 5V}, {@code 1e-3}; units after the multiplier are ignored. */
    public static double parseValue(String text) {
        if (text == null || text.isBlank()) {
            throw new NumberFormatException("empty value");
        }
        String s = text.strip().toLowerCase(Locale.ROOT).replace("µ", "u").replace("μ", "u");
        int i = 0;
        while (i < s.length() && (Character.isDigit(s.charAt(i)) || "+-.".indexOf(s.charAt(i)) >= 0
                || (s.charAt(i) == 'e' && i + 1 < s.length() && (Character.isDigit(s.charAt(i + 1)) || "+-".indexOf(s.charAt(i + 1)) >= 0)))) {
            i++;
        }
        double base = Double.parseDouble(s.substring(0, i));
        String rest = s.substring(i);
        double mul = 1;
        if (rest.startsWith("meg")) {
            mul = 1e6;
        } else if (!rest.isEmpty()) {
            mul = switch (rest.charAt(0)) {
                case 't' -> 1e12;
                case 'g' -> 1e9;
                case 'k' -> 1e3;
                case 'm' -> 1e-3;
                case 'u' -> 1e-6;
                case 'n' -> 1e-9;
                case 'p' -> 1e-12;
                case 'f' -> 1e-15;
                default -> 1;
            };
        }
        return base * mul;
    }

    /** Value of a TSON element: a number, or text or a number with a unit such as {@code 6ms}, {@code 1k}, {@code 4.7µF}. */
    public static double parseElement(net.thevpc.nuts.elem.NElement e) {
        String text = e.isAnyString() || e.isName() ? e.asStringValue().orElse("") : e.toString();
        text = text.replace("\"", "").strip();
        try {
            return parseValue(text);
        } catch (RuntimeException ex) {
            return e.asDoubleValue().orElseThrow(() -> ex);
        }
    }

    /** Compact engineering notation: 4700 gives {@code 4.7k}. */
    public static String format(double v) {
        if (v == 0) {
            return "0";
        }
        double a = Math.abs(v);
        String[] sfx = {"p", "n", "µ", "m", "", "k", "M", "G"};
        int e = (int) Math.floor(Math.log10(a) / 3);
        e = Math.max(-4, Math.min(3, e));
        double m = v / Math.pow(1000, e);
        String num = String.format(Locale.ROOT, Math.abs(m) >= 100 ? "%.0f" : Math.abs(m) >= 10 ? "%.1f" : "%.2f", m);
        if (num.contains(".")) {
            num = num.replaceAll("0+$", "").replaceAll("\\.$", "");
        }
        return num + sfx[e + 4];
    }
}
