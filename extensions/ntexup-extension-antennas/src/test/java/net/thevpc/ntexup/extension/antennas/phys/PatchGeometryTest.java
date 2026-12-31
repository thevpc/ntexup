package net.thevpc.ntexup.extension.antennas.phys;

import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class PatchGeometryTest {
    private static PatchGeometry.Builder fr4() {
        return PatchGeometry.builder().design(2.4e9, 4.4, 1.6e-3);
    }

    @Test
    public void theDesignFormulasGiveAPlausibleFr4Patch() {
        PatchGeometry g = fr4().build();
        assertEquals(0.038, g.w, 0.001);
        assertEquals(0.029, g.l, 0.001);
        // and the length really resonates at the requested frequency
        assertEquals(2.4e9, PatchAntennaMath.resonantFrequency(g.w, g.l, g.h, g.er), 2.4e9 * 0.002);
    }

    @Test
    public void anInsetFeedCutsANotchAndRunsTheLineIntoIt() {
        PatchGeometry g = fr4().feed(PatchGeometry.Feed.INSET).inset(0.010, 0.006, 0).feedLine(0.003, 0).build();
        assertEquals(0.010, g.insetDepth, 1e-12);
        assertEquals(0.006, g.insetW, 1e-12);
        assertEquals((0.006 - 0.003) / 2, (g.insetW - g.feedW) / 2, 1e-12);
        // outline: (0,0) notch of 4 points (0,0)->w,(0,0) ... the notch spans the middle of the bottom edge
        double cx = g.w / 2;
        boolean hasNotchBottomLeft = g.outline.stream().anyMatch(p -> Math.abs(p[0] - (cx - 0.003)) < 1e-12 && Math.abs(p[1]) < 1e-12);
        boolean hasNotchTop = g.outline.stream().anyMatch(p -> Math.abs(p[0] - (cx - 0.003)) < 1e-12 && Math.abs(p[1] - 0.010) < 1e-12);
        assertTrue(hasNotchBottomLeft && hasNotchTop);
        // the notch removes copper: area is w*l minus insetW*depth
        assertEquals(g.w * g.l - 0.006 * 0.010, g.patchArea(), 1e-9);
        // the feed line ends at the bottom of the notch
        PatchGeometry.Rect line = g.feedLines.get(0);
        assertEquals(0.010, line.y1, 1e-12);
        assertEquals(-g.feedL, line.y0, 1e-12);
    }

    @Test
    public void otherFeedsHaveNoNotch() {
        for (PatchGeometry.Feed f : new PatchGeometry.Feed[]{PatchGeometry.Feed.EDGE, PatchGeometry.Feed.TRANSFORMER, PatchGeometry.Feed.PROBE}) {
            PatchGeometry g = fr4().feed(f).inset(0.010, 0.006, 0).build();
            assertEquals(f.name(), 0.0, g.insetDepth, 0.0);
            assertEquals(f.name(), g.w * g.l, g.patchArea(), 1e-12);
            assertEquals(f.name(), 4, g.outline.size());
        }
    }

    @Test
    public void aTransformerFeedHasTwoLinesAndAQuarterWaveSection() {
        PatchGeometry g = fr4().feed(PatchGeometry.Feed.TRANSFORMER).build();
        assertEquals(2, g.feedLines.size());
        assertTrue(g.trW < g.feedW);
        assertTrue("the line is longer than the section", g.feedL >= g.trL * 1.5 - 1e-12);
        // a quarter of the guided wavelength is of the order of a few centimetres at 2.4 GHz
        assertTrue(g.trL > 0.005 && g.trL < 0.03);
    }

    @Test
    public void aProbeFeedHasNoLineAndASubstrateWithoutALongTail() {
        PatchGeometry g = fr4().feed(PatchGeometry.Feed.PROBE).probe(0.002, 0.008, 0).build();
        assertTrue(g.feedLines.isEmpty());
        assertEquals(0.008, g.probeY, 1e-12);
        assertTrue(g.probeD > 0);
        assertTrue(g.substrate.y0 > -g.l * 0.5);
    }

    @Test
    public void truncatedCornersAndASlotChangeTheCopper() {
        PatchGeometry plain = fr4().feed(PatchGeometry.Feed.EDGE).build();
        PatchGeometry cut = fr4().feed(PatchGeometry.Feed.EDGE).trim(0.004).slot(0.001, 0.012).build();
        assertEquals(plain.outline.size() + 2, cut.outline.size());
        assertNotNull(cut.slot);
        assertNull(plain.slot);
        // two corner triangles of 4 mm legs and one slot
        assertEquals(plain.w * plain.l - 2 * 0.5 * 0.004 * 0.004 - 0.001 * 0.012, cut.patchArea(), 1e-9);
    }

    @Test
    public void aGroundSmallerThanTheSubstrateIsCentredOnIt() {
        PatchGeometry g = fr4().ground(0.05, 0.06).build();
        assertEquals(0.05, g.ground.width(), 1e-12);
        assertEquals(0.06, g.ground.height(), 1e-12);
        assertEquals((g.substrate.x0 + g.substrate.x1) / 2, (g.ground.x0 + g.ground.x1) / 2, 1e-12);
    }

    @Test
    public void feedNamesAreParsedWithAliases() {
        assertEquals(PatchGeometry.Feed.TRANSFORMER, PatchGeometry.Feed.parse("quarter-wave"));
        assertEquals(PatchGeometry.Feed.PROBE, PatchGeometry.Feed.parse("Coax"));
        assertEquals(PatchGeometry.Feed.INSET, PatchGeometry.Feed.parse(null));
        assertEquals(PatchGeometry.Feed.INSET, PatchGeometry.Feed.parse("whatever"));
    }
}
