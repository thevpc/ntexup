package net.thevpc.ntexup.extension.antennas;

import net.thevpc.ntexup.extension.antennas.phys.ColorRamp;
import org.junit.Test;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

/** The engine's named colour maps can drive the field colour ramps. */
public class ColorRampMapTest {
    @Test
    public void aNamedMapGivesItsEndsAndAGammaBendsTheMiddle() {
        assertTrue(ColorRamp.isMap("viridis"));
        assertFalse(ColorRamp.isMap("nonsense"));
        ColorRamp r = ColorRamp.ofMap("gray", 1.0);
        assertEquals(0xFF000000, r.color(0));
        assertEquals(0xFFFFFFFF, r.color(1));
        int mid = r.color(0.5) & 255;
        assertTrue("middle gray " + mid, mid > 120 && mid < 136);
        int bent = ColorRamp.ofMap("gray", 2.0).color(0.5) & 255;
        assertTrue("gamma 2 darkens the middle: " + bent, bent < 80);
    }
}
