package net.thevpc.ntexup.extension.architecture;

import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.geom.Rectangle2D;
import java.awt.image.BufferedImage;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ArchTest {
    @Test
    void aliasesResolveToKindsAndEveryKindHasACategory() {
        assertEquals("database", ArchIcons.canonical("DB"));
        assertEquals("load-balancer", ArchIcons.canonical("lb"));
        assertEquals("firewall", ArchIcons.canonical("FW"));
        assertEquals("gateway", ArchIcons.canonical("api gateway"));
        assertTrue(ArchIcons.kinds().size() >= 30);
        for (String k : ArchIcons.kinds()) {
            assertTrue(ArchIcons.known(k), k);
            assertNotEquals(null, ArchIcons.accent(k));
        }
        assertFalse(ArchIcons.known("banana"));
    }

    private static BufferedImage draw(String kind, String state) {
        BufferedImage img = new BufferedImage(120, 120, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setColor(Color.WHITE);
        g.fillRect(0, 0, 120, 120);
        NTxArchNodeBuilder.paint(g, new Rectangle2D.Double(0, 0, 120, 120), kind, "node", null, null, false, state, ArchIcons.accent(kind), Color.BLACK, Color.WHITE);
        g.dispose();
        return img;
    }

    private static int[] px(BufferedImage i) {
        return i.getRGB(0, 0, 120, 120, null, 0, 120);
    }

    @Test
    void everyStencilDrawsAndEveryStateLooksDifferent() {
        int[] blank = px(draw("server", "up"));
        for (String k : ArchIcons.kinds()) {
            assertFalse(java.util.Arrays.equals(blank, px(draw(k, "up"))) && !k.equals("server"), k + " differs from the server tile");
        }
        int[] up = px(draw("server", "up"));
        for (String s : List.of("active", "degraded", "down", "blocked", "unknown")) {
            assertFalse(java.util.Arrays.equals(up, px(draw("server", s))), s);
        }
        assertArrayEquals(px(draw("firewall", "down")), px(draw("firewall", "down")), "deterministic");
    }

    @Test
    void topologyParsingBuildsChainsParallelNodesAndGuessesKinds() {
        var p = NTxTopologyBuilder.parse("client -> cdn -> lb -> app1, app2 -> db | monitor:log -> app1");
        assertEquals(List.of("client", "cdn", "lb", "app1", "app2", "db", "monitor"), List.copyOf(p.nodes().keySet()));
        assertEquals("user", p.nodes().get("client"));
        assertEquals("cdn", p.nodes().get("cdn"));
        assertEquals("load-balancer", p.nodes().get("lb"));
        assertEquals("server", p.nodes().get("app1"));
        assertEquals("database", p.nodes().get("db"));
        assertEquals("log", p.nodes().get("monitor"), "explicit kind wins");
        assertEquals(7, p.links().size(), "client-cdn, cdn-lb, lb-app1, lb-app2, app1-db, app2-db, monitor-app1: " + p.links().size());
        assertEquals(5, p.layers());
        assertEquals(2, p.widest());
    }
}
