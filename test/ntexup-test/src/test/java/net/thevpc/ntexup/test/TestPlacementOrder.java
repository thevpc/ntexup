package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.log.NTxLogger;
import net.thevpc.ntexup.api.log.NTxMsg;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.renderer.NTxPlaced;
import net.thevpc.ntexup.api.renderer.NTxRenderSessionListener;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.text.NMsg;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.geom.Rectangle2D;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * LAYOUT-03: the order in which a grid resolves things. Spans come from the cascade (inline, class, role, type
 * rule) and are fixed before any child is placed; coordinate selectors run after placement and therefore cannot
 * change a span. A rule that tries is reported with its source location and ignored.
 */
class TestPlacementOrder {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static class Logs implements NTxLogger {
        final List<String> messages = new ArrayList<>();

        @Override
        public void log(NTxMsg msg) {
            messages.add(String.valueOf(msg.message()));
        }

        @Override
        public void log(NMsg message) {
            messages.add(String.valueOf(message));
        }

        @Override
        public void log(NMsg message, NTxSource source) {
            messages.add(String.valueOf(message) + (source == null ? "" : " @ " + source));
        }
    }

    private List<NTxPlaced> place(Logs logs, String styles, String grid) {
        NTxEngine e = new DefaultNTxEngine();
        e.addLog(logs);
        String d = styles + "\npage(background-color: white, size: (400px, 200px)) { " + grid + " }";
        var doc = e.loadDocument(new ByteArrayInputStream(d.getBytes(StandardCharsets.UTF_8)));
        List<NTxPlaced> placed = new ArrayList<>();
        var cfg = new NTxNodeRendererConfig(400, 200).withAnimate(false).withPrint(true);
        cfg.setCapability(NTxRenderSessionListener.CAPABILITY, (NTxRenderSessionListener) s -> placed.addAll(s.geometry().placed()));
        e.renderImage(doc.page(0).get(), cfg);
        return placed;
    }

    private static Rectangle2D r(List<NTxPlaced> placed, String name) {
        return placed.stream().filter(p -> name.equals(p.name)).findFirst().orElseThrow(() -> new AssertionError("no " + name)).outline().getBounds2D();
    }

    private static final String GRID = "grid(columns: 3, rows: 2, position: (0, 0), size: (100, 100), origin: top-left, class: g) { "
            + "rectangle(name: \"a\", class: wide) rectangle(name: \"b\") rectangle(name: \"c\") rectangle(name: \"d\") rectangle(name: \"e\") rectangle(name: \"f\") }";

    @Test
    void spansFromARoleAreResolvedBeforePlacement() {
        var p = place(new Logs(), "styles { @wide { colspan: 2 } }", GRID);
        assertEquals(266.67, r(p, "a").getWidth(), 0.01);
        assertEquals(266.67, r(p, "b").getX(), 0.01, "b follows the two-column a");
        assertEquals(0, r(p, "c").getX(), 0.01, "c starts the second row");
        assertEquals(133.33, r(p, "d").getX(), 0.01);
    }

    @Test
    void spansFromATypeRuleAndAnInlineValueAreResolvedBeforePlacement() {
        var p = place(new Logs(), "styles { rectangle { rowspan: 1 } }",
                "grid(columns: 3, rows: 2, position: (0, 0), size: (100, 100), origin: top-left) { "
                        + "rectangle(name: \"a\", colspan: 3) rectangle(name: \"b\") rectangle(name: \"c\") rectangle(name: \"d\") }");
        assertEquals(400, r(p, "a").getWidth(), 0.01);
        assertEquals(0, r(p, "b").getX(), 0.01);
        assertEquals(100, r(p, "b").getY(), 0.01);
    }

    @Test
    void coordinateSelectorsSeeThePlacementAfterSpansAreFixed() {
        // a spans two columns, so b sits in column 3 and the rule for column 3 reaches b, not c
        var p = place(new Logs(), "styles { @wide { colspan: 2 } @g { grid-cell(col: 3) { col-weight: 3 } } }", GRID);
        // columns weigh 1 / 1 / 3, so b (column 3) takes 3/5 of the width
        assertEquals(400 * 3 / 5.0, r(p, "b").getWidth(), 0.01);
        assertEquals(400 * 2 / 5.0, r(p, "b").getX(), 0.01);
    }

    @Test
    void aCoordinateRuleCannotSetASpanAndIsReportedWithItsSource() {
        Logs logs = new Logs();
        var p = place(logs, "styles { @g { grid-cell(col: 1, row: 1) { colspan: 2 } } }", GRID);
        // placement used the authored spans: a stays in one column
        assertEquals(133.33, r(p, "a").getWidth(), 0.01);
        assertEquals(133.33, r(p, "b").getX(), 0.01);
        assertTrue(logs.messages.stream().anyMatch(m -> m.contains("circular placement") && m.contains("colspan of child 1 (rectangle \"a\")")),
                "expected a circular placement report, got " + logs.messages.stream().filter(m -> m.contains("placement")).toList());
    }
}
