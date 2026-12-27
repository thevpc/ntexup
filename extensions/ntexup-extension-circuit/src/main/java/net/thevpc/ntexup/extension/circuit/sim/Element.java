package net.thevpc.ntexup.extension.circuit.sim;

import java.util.HashMap;
import java.util.Map;

/**
 * One circuit element. Pins are node indexes (0 is ground); the pin order is the one of the symbol:
 * two-terminal parts a, b (current is positive from a through the part to b); bjt c, b, e; mosfet d, g, s;
 * opamp out, +, -; transformer p1, p2, s1, s2.
 */
public final class Element {
    public enum Type {RESISTOR, CAPACITOR, INDUCTOR, VSOURCE, ISOURCE, SWITCH, DIODE, LED, ZENER, NPN, PNP, NMOS, PMOS, OPAMP, TRANSFORMER, LAMP, POT}

    public final String name;
    public final Type type;
    public final int[] pins;
    /** ohm, farad, henry, ... depending on the type */
    public double value;
    public Waveform wave;
    /** AC magnitude and phase (degrees) for sources, used by the small-signal analysis */
    public double acMag, acPhase;
    public final Map<String, Double> params = new HashMap<>();
    /** switches: times at which the state flips, starting from {@code closed} */
    public boolean closed;
    public double[] toggles = new double[0];
    /** what-if: from each time on, the element has the paired value (resistors, sources, potentiometers, lamps) */
    public double[] changeTimes = new double[0];
    public double[] changeValues = new double[0];

    /** The element's value at time {@code t}, after any what-if change. */
    public double valueAt(double t) {
        double v = value;
        for (int i = 0; i < changeTimes.length; i++) {
            if (t >= changeTimes[i]) {
                v = changeValues[i];
            }
        }
        return v;
    }

    public Element(String name, Type type, int... pins) {
        this.name = name;
        this.type = type;
        this.pins = pins;
    }

    public double param(String key, double def) {
        return params.getOrDefault(key, def);
    }

    /** Switch state at time t. */
    public boolean closedAt(double t) {
        boolean s = closed;
        for (double x : toggles) {
            if (t >= x) {
                s = !s;
            }
        }
        return s;
    }
}
