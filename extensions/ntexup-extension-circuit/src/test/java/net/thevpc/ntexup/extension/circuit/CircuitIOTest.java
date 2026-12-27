package net.thevpc.ntexup.extension.circuit;

import net.thevpc.ntexup.extension.circuit.sim.Circuit;
import net.thevpc.ntexup.extension.circuit.sim.CircuitIO;
import net.thevpc.ntexup.extension.circuit.sim.Simulator;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** CIRC-06: netlists out and in. */
class CircuitIOTest {
    private static final String DECK = "* divider\nV1 in 0 DC 10\nR1 in out 1k\nR2 out 0 3k\nC1 out 0 100n\n.end\n";

    @Test
    void aSpiceDeckReadsAndSolves() {
        Circuit c = CircuitIO.parseSpice(DECK);
        assertEquals(4, c.elements.size());
        assertEquals(7.5, new Simulator(c).dc().v("out", 0), 1e-6);
    }

    @Test
    void spiceAndQucsExportsListEveryPartWithItsValue() {
        Circuit c = CircuitIO.parseSpice(DECK);
        String spice = CircuitIO.toSpice(c, "t", 1e-3);
        assertTrue(spice.contains("R1 in out 1k") && spice.contains("C1 out 0 100n") && spice.contains("V1 in 0 DC 10"), spice);
        assertTrue(spice.contains(".tran") && spice.trim().endsWith(".end"), spice);
        String qucs = CircuitIO.toQucs(c, 0);
        assertTrue(qucs.contains("R:R1 in out R=\"1k\"") && qucs.contains("C:C1 out gnd C=\"100n\"") && qucs.contains("Vdc:V1 in gnd U=\"10\""), qucs);
    }

    @Test
    void aSpiceSineSourceKeepsItsAmplitudeAndFrequency() {
        Circuit c = CircuitIO.parseSpice("V1 a 0 SIN(0 5 1k)\nR1 a 0 1k\n");
        double peak = c.find("V1").wave.at(0.25e-3);
        assertEquals(5, peak, 1e-9);
    }
}
