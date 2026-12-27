package net.thevpc.ntexup.extension.circuit;

import net.thevpc.ntexup.extension.circuit.sim.Circuit;
import net.thevpc.ntexup.extension.circuit.sim.Element;
import net.thevpc.ntexup.extension.circuit.sim.Element.Type;
import net.thevpc.ntexup.extension.circuit.sim.Simulator;
import net.thevpc.ntexup.extension.circuit.sim.Solution;
import net.thevpc.ntexup.extension.circuit.sim.Waveform;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** CIRC-03: textbook circuits against their analytic answers. */
class SimulatorTest {
    private static Element add(Circuit c, String name, Type t, double value, String... nodes) {
        int[] pins = new int[nodes.length];
        for (int i = 0; i < nodes.length; i++) {
            pins[i] = c.node(nodes[i]);
        }
        Element e = new Element(name, t, pins);
        e.value = value;
        return c.add(e);
    }

    private static Element source(Circuit c, String name, Waveform w, String p, String n) {
        Element e = add(c, name, Type.VSOURCE, 0, p, n);
        e.wave = w;
        return e;
    }

    @Test
    void valuesParseAndFormatInEngineeringNotation() {
        assertEquals(4700, Circuit.parseValue("4.7k"), 1e-9);
        assertEquals(100e-9, Circuit.parseValue("100n"), 1e-20);
        assertEquals(2e6, Circuit.parseValue("2meg"), 1e-3);
        assertEquals(5, Circuit.parseValue("5V"), 1e-12);
        assertEquals(1e-3, Circuit.parseValue("1e-3"), 1e-15);
        assertEquals(1e-6, Circuit.parseValue("1µF"), 1e-18);
        assertEquals("4.7k", Circuit.format(4700));
        assertEquals("100n", Circuit.format(100e-9));
        assertEquals("10", Circuit.format(10));
        assertEquals("2.2M", Circuit.format(2.2e6));
    }

    @Test
    void voltageDividerGivesTheRatio() {
        Circuit c = new Circuit();
        source(c, "V1", Waveform.dc(10), "in", "0");
        add(c, "R1", Type.RESISTOR, 1000, "in", "out");
        add(c, "R2", Type.RESISTOR, 3000, "out", "0");
        Solution s = new Simulator(c).dc();
        assertEquals(7.5, s.v("out", 0), 1e-6);
        assertEquals(10.0 / 4000, s.current("R1")[0], 1e-9);
        // KCL on the pins of the source: it delivers what the resistors take
        assertEquals(-10.0 / 4000, s.pinCurrent[0][0][0], 1e-9);
    }

    @Test
    void rcChargingFollowsTheExponential() {
        Circuit c = new Circuit();
        source(c, "V1", Waveform.step(0, 5, 0, 0), "in", "0");
        add(c, "R1", Type.RESISTOR, 1000, "in", "out");
        add(c, "C1", Type.CAPACITOR, 1e-6, "out", "0");
        Solution s = new Simulator(c).tran(5e-3, 5e-6, false);
        for (double t : new double[]{0.5e-3, 1e-3, 2e-3, 4e-3}) {
            int k = s.indexAt(t);
            assertEquals(5 * (1 - Math.exp(-s.time[k] / 1e-3)), s.v("out", k), 0.03, "t = " + s.time[k]);
        }
        // the capacitor current is the resistor current
        int k = s.indexAt(1e-3);
        assertEquals((5 - s.v("out", k)) / 1000, s.current("C1")[k], 2e-5);
    }

    @Test
    void aCapacitorStartedFromZeroChargesThroughASwitchThatCloses() {
        Circuit c = new Circuit();
        source(c, "V1", Waveform.dc(5), "in", "0");
        Element sw = add(c, "S1", Type.SWITCH, 0, "in", "a");
        sw.closed = false;
        sw.toggles = new double[]{1e-3};
        add(c, "R1", Type.RESISTOR, 1000, "a", "out");
        add(c, "C1", Type.CAPACITOR, 1e-6, "out", "0");
        Solution s = new Simulator(c).tran(6e-3, 5e-6, true);
        assertEquals(0, s.v("out", s.indexAt(0.9e-3)), 0.01, "open: nothing flows");
        assertEquals(5 * (1 - Math.exp(-1)), s.v("out", s.indexAt(2e-3)), 0.05, "one time constant after closing");
    }

    @Test
    void rlCurrentRises() {
        Circuit c = new Circuit();
        source(c, "V1", Waveform.step(0, 10, 0, 0), "in", "0");
        add(c, "R1", Type.RESISTOR, 100, "in", "mid");
        add(c, "L1", Type.INDUCTOR, 0.1, "mid", "0");
        Solution s = new Simulator(c).tran(5e-3, 2e-6, false);
        double tau = 0.1 / 100;
        for (double t : new double[]{0.5e-3, 1e-3, 3e-3}) {
            int k = s.indexAt(t);
            assertEquals(0.1 * (1 - Math.exp(-s.time[k] / tau)), s.current("L1")[k], 5e-4, "t = " + s.time[k]);
        }
    }

    @Test
    void anUnderdampedRlcRingsAtItsNaturalFrequencyWithTheExpectedOvershoot() {
        Circuit c = new Circuit();
        source(c, "V1", Waveform.step(0, 1, 0, 0), "in", "0");
        add(c, "R1", Type.RESISTOR, 10, "in", "a");
        add(c, "L1", Type.INDUCTOR, 1e-3, "a", "out");
        add(c, "C1", Type.CAPACITOR, 1e-6, "out", "0");
        Solution s = new Simulator(c).tran(1e-3, 1e-7, false);
        double[] v = s.trace("out");
        int peak = 0;
        for (int i = 0; i < v.length; i++) {
            if (v[i] > v[peak]) {
                peak = i;
            }
        }
        double zeta = 10 / 2 * Math.sqrt(1e-6 / 1e-3);
        double overshoot = Math.exp(-Math.PI * zeta / Math.sqrt(1 - zeta * zeta));
        assertEquals(1 + overshoot, v[peak], 0.02);
        double wd = Math.sqrt(1 / (1e-3 * 1e-6)) * Math.sqrt(1 - zeta * zeta);
        assertEquals(Math.PI / wd, s.time[peak], 6e-6, "the first peak is half a damped period after the step");
    }

    @Test
    void aHalfWaveRectifierClipsTheNegativeHalf() {
        Circuit c = new Circuit();
        source(c, "V1", Waveform.sine(0, 5, 1000, 0), "in", "0");
        add(c, "D1", Type.DIODE, 0, "in", "out");
        add(c, "R1", Type.RESISTOR, 1000, "out", "0");
        Solution s = new Simulator(c).tran(2e-3, 2e-6, false);
        double[] v = s.trace("out");
        double min = 1e9, max = -1e9;
        for (double x : v) {
            min = Math.min(min, x);
            max = Math.max(max, x);
        }
        assertTrue(min > -0.01, "no negative output: " + min);
        assertTrue(max > 4.1 && max < 4.6, "peak is the source minus a diode drop: " + max);
    }

    @Test
    void anInvertingAmplifierHasMinusRatioGain() {
        Circuit c = new Circuit();
        source(c, "V1", Waveform.dc(0.5), "in", "0");
        add(c, "R1", Type.RESISTOR, 1000, "in", "inv");
        add(c, "R2", Type.RESISTOR, 10000, "inv", "out");
        add(c, "U1", Type.OPAMP, 0, "out", "0", "inv"); // out, +, -
        Solution s = new Simulator(c).dc();
        assertEquals(-5.0, s.v("out", 0), 0.01);
    }

    @Test
    void theOpAmpSaturatesAtItsRails() {
        Circuit c = new Circuit();
        source(c, "V1", Waveform.dc(2), "in", "0");
        add(c, "R1", Type.RESISTOR, 1000, "in", "inv");
        add(c, "R2", Type.RESISTOR, 10000, "inv", "out");
        Element u = add(c, "U1", Type.OPAMP, 0, "out", "0", "inv");
        u.params.put("vsat", 9.0);
        assertEquals(-9.0, new Simulator(c).dc().v("out", 0), 0.05);
    }

    @Test
    void aBipolarTransistorSwitchSaturates() {
        Circuit c = new Circuit();
        source(c, "VCC", Waveform.dc(5), "vcc", "0");
        source(c, "VIN", Waveform.dc(5), "in", "0");
        add(c, "RB", Type.RESISTOR, 10000, "in", "b");
        add(c, "RC", Type.RESISTOR, 1000, "vcc", "c");
        add(c, "Q1", Type.NPN, 0, "c", "b", "0");
        Solution s = new Simulator(c).dc();
        assertTrue(s.v("c", 0) < 0.3, "collector pulled low: " + s.v("c", 0));
        assertTrue(s.v("b", 0) > 0.6 && s.v("b", 0) < 0.85, "base sits near a diode drop: " + s.v("b", 0));
        // and off with the input low
        Circuit off = new Circuit();
        source(off, "VCC", Waveform.dc(5), "vcc", "0");
        source(off, "VIN", Waveform.dc(0), "in", "0");
        add(off, "RB", Type.RESISTOR, 10000, "in", "b");
        add(off, "RC", Type.RESISTOR, 1000, "vcc", "c");
        add(off, "Q1", Type.NPN, 0, "c", "b", "0");
        assertEquals(5.0, new Simulator(off).dc().v("c", 0), 0.01);
    }

    @Test
    void aMosfetInSaturationFollowsTheSquareLaw() {
        Circuit c = new Circuit();
        source(c, "VDD", Waveform.dc(10), "vdd", "0");
        source(c, "VG", Waveform.dc(4), "g", "0");
        add(c, "RD", Type.RESISTOR, 1000, "vdd", "d");
        Element m = add(c, "M1", Type.NMOS, 0, "d", "g", "0");
        m.params.put("k", 2e-3);
        m.params.put("vth", 2.0);
        Solution s = new Simulator(c).dc();
        double id = 2e-3 / 2 * (4 - 2) * (4 - 2);
        assertEquals(10 - 1000 * id, s.v("d", 0), 0.01);
    }

    @Test
    void anIdealTransformerScalesTheVoltage() {
        Circuit c = new Circuit();
        source(c, "V1", Waveform.dc(5), "p", "0");
        add(c, "T1", Type.TRANSFORMER, 2, "p", "0", "s", "0");
        add(c, "RL", Type.RESISTOR, 100, "s", "0");
        assertEquals(10.0, new Simulator(c).dc().v("s", 0), 0.01);
    }

    @Test
    void anRcLowPassIsDownThreeDecibelsAtItsCornerWithMinus45Degrees() {
        Circuit c = new Circuit();
        Element v = source(c, "V1", Waveform.dc(0), "in", "0");
        v.acMag = 1;
        add(c, "R1", Type.RESISTOR, 1000, "in", "out");
        add(c, "C1", Type.CAPACITOR, 1e-6, "out", "0");
        double fc = 1 / (2 * Math.PI * 1000 * 1e-6);
        double[][] r = new Simulator(c).ac("out", new double[]{fc / 100, fc, fc * 100});
        assertEquals(1.0, r[0][0], 1e-3);
        assertEquals(Math.sqrt(0.5), r[1][0], 1e-3);
        assertEquals(-45, r[1][1], 0.1);
        assertEquals(0.01, r[2][0], 1e-3);
        assertEquals(-89.4, r[2][1], 0.2);
    }

    @Test
    void aLedConductsOnlyForwardAndLightsFromItsCurrent() {
        Circuit c = new Circuit();
        source(c, "V1", Waveform.dc(5), "in", "0");
        add(c, "R1", Type.RESISTOR, 330, "in", "a");
        add(c, "D1", Type.LED, 0, "a", "0");
        Solution s = new Simulator(c).dc();
        double id = s.current("D1")[0];
        assertTrue(id > 3e-3 && id < 15e-3, "a few milliamps: " + id);
        assertTrue(s.v("a", 0) > 1.4 && s.v("a", 0) < 2.6, "LED drop " + s.v("a", 0));
    }

    @Test
    void aResistorThatChangesAtATimeMovesTheDivider() {
        Circuit c = new Circuit();
        source(c, "V1", Waveform.dc(10), "in", "0");
        add(c, "R1", Type.RESISTOR, 1000, "in", "out");
        Element r2 = add(c, "R2", Type.RESISTOR, 1000, "out", "0");
        r2.changeTimes = new double[]{1e-3};
        r2.changeValues = new double[]{3000};
        Solution s = new Simulator(c).tran(2e-3, 1e-5, false);
        assertEquals(5.0, s.v("out", s.indexAt(0.5e-3)), 1e-6);
        assertEquals(7.5, s.v("out", s.indexAt(1.5e-3)), 1e-6);
    }
}
