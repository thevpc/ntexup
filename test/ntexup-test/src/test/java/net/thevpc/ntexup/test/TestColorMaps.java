package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.util.NTxColorMaps;
import org.junit.jupiter.api.Test;

import java.awt.Color;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TestColorMaps {
    @Test
    void endsAreTheFirstAndLastStopAndOutOfRangeIsClamped() {
        assertEquals(new Color(0x440154), NTxColorMaps.at("viridis", 0));
        assertEquals(new Color(0xfde725), NTxColorMaps.at("viridis", 1));
        assertEquals(NTxColorMaps.at("viridis", 0), NTxColorMaps.at("viridis", -3));
        assertEquals(NTxColorMaps.at("viridis", 1), NTxColorMaps.at("viridis", 9));
        assertEquals(NTxColorMaps.at("viridis", 0), NTxColorMaps.at("viridis", Double.NaN));
    }

    @Test
    void grayIsLinearAndValuesScaleBetweenMinAndMax() {
        assertEquals(new Color(128, 128, 128), NTxColorMaps.at("gray", 0.5));
        assertEquals(new Color(128, 128, 128), NTxColorMaps.at("gray", 15, 10, 20));
        assertEquals(new Color(128, 128, 128), NTxColorMaps.at("gray", 7, 3, 3), "a flat range gives the middle");
    }

    @Test
    void everyMapIsKnownAndDistinctAtItsEnds() {
        for (String n : NTxColorMaps.names()) {
            assertTrue(NTxColorMaps.exists(n), n);
            assertNotEquals(NTxColorMaps.at(n, 0), NTxColorMaps.at(n, 1), n);
        }
        assertEquals(NTxColorMaps.at("viridis", 0.3), NTxColorMaps.at("nonsense", 0.3), "unknown falls back");
    }
}
