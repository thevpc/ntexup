package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.engine.NTxCompiledPage;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.renderer.NtxAnimationTimer;
import net.thevpc.ntexup.api.renderer.NtxPageLifecycle;
import net.thevpc.ntexup.api.renderer.NtxRevealSteps;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * MOTION-04: simultaneous, sequential and staggered reveals, nested groups, and table rows revealed in order from
 * a style without numbering each row. Page 600 x 400; the rectangles are 100 x 40 px at y 80..120.
 */
class TestRevealSequences {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private final DefaultNTxEngine engine = new DefaultNTxEngine();

    private NTxCompiledPage load(String source) {
        return engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8))).page(0).get();
    }

    private static String rect(int xPercent, String props) {
        return "rectangle(position: (" + xPercent + ", 20), origin: top-left, size: (100px, 40px), background-color: \"#ff0000\""
                + (props.isEmpty() ? "" : ", " + props) + ")";
    }

    private static String page(String groupProps, String children) {
        return "page(background-color: white) { group(position: (0, 0), size: (100, 100), origin: top-left"
                + (groupProps.isEmpty() ? "" : ", " + groupProps) + ") { " + children + " } }";
    }

    private static final int[] CENTERS = {110, 290, 470};

    private BufferedImage frame(NTxCompiledPage page, Clock clock) {
        return engine.renderImage(page, new NTxNodeRendererConfig(600, 400).withAnimate(true).withPrint(true)
                .setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE, clock));
    }

    /** Which of the three rectangles show, as a string like "X.X". */
    private static String shown(BufferedImage image) {
        StringBuilder sb = new StringBuilder();
        for (int x : CENTERS) {
            sb.append((image.getRGB(x, 100) & 0xffffff) == 0xff0000 ? 'X' : '.');
        }
        return sb.toString();
    }

    private String at(NTxCompiledPage page, Clock clock, long millis) {
        clock.elapsedMillis = millis;
        return shown(frame(page, clock));
    }

    @Test
    void simultaneousChildrenShareOneStep() {
        var page = load(page("", rect(10, "reveal-step: 1") + rect(40, "reveal-step: 1") + rect(70, "reveal-step: 2")));
        var clock = new Clock();
        assertEquals("...", at(page, clock, 0));
        clock.steps.next(0);
        assertEquals("XX.", at(page, clock, 10), "both children of group 1 on the first click");
        clock.steps.next(10);
        assertEquals("XXX", at(page, clock, 20));
    }

    @Test
    void aDelayContainerStaggersItsChildrenWithoutNumberingThem() {
        var page = load(page("reveal-children: delay, reveal-stagger: 1", rect(10, "") + rect(40, "") + rect(70, "")));
        var clock = new Clock();
        assertEquals("X..", at(page, clock, 0), "the first child has no offset");
        assertEquals("X..", at(page, clock, 900));
        assertEquals("XX.", at(page, clock, 1500));
        assertEquals("XXX", at(page, clock, 2500));
        assertEquals("XXX", at(page, clock, 90000));
    }

    @Test
    void theDefaultStaggerIsThreeTenthsOfASecond() {
        var page = load(page("reveal-children: delay", rect(10, "") + rect(40, "") + rect(70, "")));
        var clock = new Clock();
        assertEquals("X..", at(page, clock, 200));
        assertEquals("XX.", at(page, clock, 400));
        assertEquals("XXX", at(page, clock, 700));
    }

    @Test
    void aStepContainerGivesEachChildItsOwnClickAndBackwardRestoresThePriorFrame() {
        var page = load(page("reveal-children: step", rect(10, "") + rect(40, "") + rect(70, "")));
        var clock = new Clock();
        assertEquals("...", at(page, clock, 0), "initial frame");
        clock.steps.next(0);
        assertEquals("X..", at(page, clock, 10));
        clock.steps.next(10);
        assertEquals("XX.", at(page, clock, 20));
        clock.steps.next(20);
        assertEquals("XXX", at(page, clock, 30));
        clock.steps.previous();
        assertEquals("XX.", at(page, clock, 40), "back one click");
        clock.steps.previous();
        clock.steps.previous();
        assertEquals("...", at(page, clock, 50), "back to the initial frame");
        clock.steps.showLast();
        assertEquals("XXX", at(page, clock, 60), "entering from the next page shows the last build");
    }

    @Test
    void skipLeavesTheFirstChildrenShownAndAnExplicitStepOptsOut() {
        var page = load(page("reveal-children: step, reveal-skip: 1", rect(10, "") + rect(40, "") + rect(70, "reveal-step: 0")));
        var clock = new Clock();
        assertEquals("X.X", at(page, clock, 0), "the skipped child and the one that declares its own step show at once");
        clock.steps.next(0);
        assertEquals("XXX", at(page, clock, 10));
    }

    @Test
    void sequencesNestAndKeepOneOrderThroughTheDocument() {
        // order: first (1), the inner group (2), its two children (3, 4), last (5); the inner group paints nothing itself
        String inner = "group(position: (0, 0), size: (100, 100), origin: top-left, reveal-children: step) { "
                + rect(40, "") + rect(70, "") + " }";
        var page = load(page("reveal-children: step", rect(10, "") + inner));
        var clock = new Clock();
        assertEquals("...", at(page, clock, 0));
        clock.steps.next(0);
        assertEquals("X..", at(page, clock, 10), "click 1: the first child");
        clock.steps.next(10);
        assertEquals("X..", at(page, clock, 20), "click 2: the inner group arrives, with nothing of its own yet");
        clock.steps.next(20);
        assertEquals("XX.", at(page, clock, 30), "click 3: its first child");
        clock.steps.next(30);
        assertEquals("XXX", at(page, clock, 40), "click 4: its second child");
        assertTrue(!clock.steps.next(40), "and there is no click 5");
    }

    @Test
    void nestedDelaysAddUp() {
        String inner = "group(position: (0, 0), size: (100, 100), origin: top-left, reveal-children: delay, reveal-stagger: 0.5) { "
                + rect(40, "") + rect(70, "") + " }";
        // the inner group is the second child (offset 1 s); its children add 0 and 0.5 s
        var page = load(page("reveal-children: delay, reveal-stagger: 1", rect(10, "") + inner));
        var clock = new Clock();
        assertEquals("X..", at(page, clock, 500));
        assertEquals("XX.", at(page, clock, 1200), "first inner child at 1.0 s");
        assertEquals("XXX", at(page, clock, 1600), "second inner child at 1.5 s");
    }

    @Test
    void aStyleRevealsTableBodyRowsInOrderAndTheHeaderStaysPut() {
        // every row has a red background; the header is not part of the sequence, so it is the only red at the start
        String source = "styles {\n"
                + "  @lesson { reveal-children: step }\n"
                + "  table-row { background-color: \"#ff0000\" }\n"
                + "}\n"
                + "page(background-color: white) { table(class: lesson, columns: 1, position: (0, 0), origin: top-left, "
                + "header-data: [\"H\"], data: [[\"a\"], [\"b\"], [\"c\"]]) }";
        var page = load(source);
        var clock = new Clock();
        clock.elapsedMillis = 0;
        int header = red(frame(page, clock));
        assertTrue(header > 0, "the header row is shown from the start");
        int[] counts = new int[4];
        for (int click = 1; click <= 3; click++) {
            clock.steps.next(click * 10L);
            clock.elapsedMillis = click * 10L + 5;
            counts[click] = red(frame(page, clock)) - header;
        }
        assertTrue(counts[1] > 0, "the first click shows the first body row");
        assertEquals(2 * counts[1], counts[2], counts[1] * 0.05 + 40, "two rows after two clicks");
        assertEquals(3 * counts[1], counts[3], counts[1] * 0.05 + 60, "three rows after three clicks");
        var printed = engine.renderImage(page, new NTxNodeRendererConfig(600, 400).withAnimate(false).withPrint(true));
        assertEquals(counts[3] + header, red(printed), 10, "the printed frame has every row");
    }

    private static int red(BufferedImage image) {
        int n = 0;
        for (int y = 0; y < image.getHeight(); y++) {
            for (int x = 0; x < image.getWidth(); x++) {
                if ((image.getRGB(x, y) & 0xffffff) == 0xff0000) {
                    n++;
                }
            }
        }
        return n;
    }

    private static final class Clock implements NtxPageLifecycle {
        long elapsedMillis;
        final NtxRevealSteps steps = new NtxRevealSteps();

        @Override public NtxRevealSteps revealSteps() { return steps; }
        @Override public int pageIndex() { return 0; }
        @Override public boolean isShowing() { return true; }
        @Override public long showStartTime() { return System.currentTimeMillis() - elapsedMillis; }
        @Override public long showElapsedMillis() { return elapsedMillis; }
        @Override public void requestFrame() { }
        @Override public NtxAnimationTimer newTimer(Object owner, long periodMs, Runnable tick) { return NtxAnimationTimer.NONE; }
    }
}
