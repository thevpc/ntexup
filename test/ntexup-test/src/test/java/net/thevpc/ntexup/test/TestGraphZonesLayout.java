package net.thevpc.ntexup.test;

import net.thevpc.ntexup.extension.shapes2d.graph.NTxGraphLayout;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** ARCH-02/03: zone members stay together in their own band; the star layout puts the hub in the middle. */
class TestGraphZonesLayout {
    @Test
    void zoneBandsNeverCoverAVertexOfAnotherZone() {
        // 0 pc(zone A) -> 1 dns(zone A), 0 -> 2 fw(no zone) -> 3 lb(zone B) -> 4 web(zone B), 2 -> 5 jump(no zone)
        int[] from = {0, 0, 2, 3, 2};
        int[] to = {1, 2, 3, 4, 5};
        int[] group = {0, 0, -1, 1, 1, -1};
        var r = NTxGraphLayout.layout(6, from, to, NTxGraphLayout.Mode.HIERARCHICAL, NTxGraphLayout.Direction.RIGHT, 10, 10, 4, 6, group);
        // the layout is zone-major: zones follow each other along the flow and share a rank across it, so what
        // must hold is that the box around a zone (its members, 10 x 10 each) covers no vertex of another zone
        for (int g = 0; g < 2; g++) {
            double loX = Double.POSITIVE_INFINITY, hiX = Double.NEGATIVE_INFINITY;
            double loY = Double.POSITIVE_INFINITY, hiY = Double.NEGATIVE_INFINITY;
            for (int v = 0; v < 6; v++) {
                if (group[v] == g) {
                    loX = Math.min(loX, r.x[v] - 5);
                    hiX = Math.max(hiX, r.x[v] + 5);
                    loY = Math.min(loY, r.y[v] - 5);
                    hiY = Math.max(hiY, r.y[v] + 5);
                }
            }
            for (int v = 0; v < 6; v++) {
                if (group[v] != g) {
                    boolean overlapsX = r.x[v] + 5 > loX + 1e-9 && r.x[v] - 5 < hiX - 1e-9;
                    boolean overlapsY = r.y[v] + 5 > loY + 1e-9 && r.y[v] - 5 < hiY - 1e-9;
                    assertTrue(!(overlapsX && overlapsY), "vertex " + v + " lies inside the box of zone " + g
                            + " x[" + loX + ", " + hiX + "] y[" + loY + ", " + hiY + "] at (" + r.x[v] + ", " + r.y[v] + ")");
                }
            }
        }
    }

    @Test
    void withoutZonesTheLayoutIsUnchanged() {
        int[] from = {0, 0, 1};
        int[] to = {1, 2, 3};
        var plain = NTxGraphLayout.layout(4, from, to, NTxGraphLayout.Mode.HIERARCHICAL, NTxGraphLayout.Direction.DOWN, 10, 10, 4, 6);
        var none = NTxGraphLayout.layout(4, from, to, NTxGraphLayout.Mode.HIERARCHICAL, NTxGraphLayout.Direction.DOWN, 10, 10, 4, 6, new int[]{-1, -1, -1, -1});
        for (int i = 0; i < 4; i++) {
            assertEquals(plain.x[i], none.x[i], 1e-9);
            assertEquals(plain.y[i], none.y[i], 1e-9);
        }
    }

    @Test
    void theStarPutsTheBusiestVertexInTheMiddle() {
        int[] from = {1, 1, 1, 1};
        int[] to = {0, 2, 3, 4};
        var r = NTxGraphLayout.layout(5, from, to, NTxGraphLayout.Mode.STAR, NTxGraphLayout.Direction.DOWN, 10, 10, 4, 6);
        double cx = (r.x[0] + r.x[2] + r.x[3] + r.x[4]) / 4, cy = (r.y[0] + r.y[2] + r.y[3] + r.y[4]) / 4;
        assertEquals(cx, r.x[1], 1e-6);
        assertEquals(cy, r.y[1], 1e-6);
        assertEquals(NTxGraphLayout.Mode.STAR, NTxGraphLayout.Mode.parse("hub-and-spoke"));
    }
}
