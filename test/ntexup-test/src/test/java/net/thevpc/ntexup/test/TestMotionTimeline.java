package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.renderer.NTxMotionTimeline;
import net.thevpc.ntexup.api.renderer.NTxMotionTimeline.Easing;
import net.thevpc.ntexup.api.renderer.NTxMotionTimeline.Effect;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.renderer.NtxAnimationTimer;
import net.thevpc.ntexup.api.renderer.NtxPageLifecycle;
import net.thevpc.ntexup.api.renderer.NtxRevealSteps;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;

import static org.junit.jupiter.api.Assertions.*;

/** MOTION-02: the timeline of enter, emphasis and exit effects. Specification: motion-timeline.md. */
class TestMotionTimeline {
    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static NTxMotionTimeline enter(int group, double delay, double duration, Easing easing) {
        return NTxMotionTimeline.enterOnly(new Effect(group, delay, duration, easing));
    }

    @Test
    void easingsMapZeroToZeroOneToOneAndHaveTheDocumentedMidpoints() {
        for (Easing e : Easing.values()) {
            assertEquals(0, e.apply(0), 1e-12, e.name());
            assertEquals(1, e.apply(1), 1e-12, e.name());
            assertEquals(0, e.apply(-3), 1e-12, "clamped below");
            assertEquals(1, e.apply(7), 1e-12, "clamped above");
        }
        assertEquals(0.5, Easing.LINEAR.apply(0.5), 1e-12);
        assertEquals(0.25, Easing.EASE_IN.apply(0.5), 1e-12);
        assertEquals(0.75, Easing.EASE_OUT.apply(0.5), 1e-12);
        assertEquals(0.5, Easing.EASE_IN_OUT.apply(0.5), 1e-12);
        assertEquals(0.125, Easing.EASE_IN_OUT.apply(0.25), 1e-12);
        assertEquals(0, Easing.STEP.apply(0.99), 1e-12);
        assertEquals(Easing.EASE_IN_OUT, Easing.parse("Ease_In_Out"));
        assertEquals(Easing.LINEAR, Easing.parse("nonsense"));
        assertEquals(Easing.LINEAR, Easing.parse(null));
    }

    @Test
    void anEnterWaitsForItsDelayRunsForItsDurationAndThenStays() {
        var t = enter(0, 1, 2, Easing.LINEAR);
        assertEquals(0, t.at(0, 0).enter());
        assertEquals(0, t.at(0, 1).enter(), "the delay is over but nothing has run yet");
        assertEquals(0.25, t.at(0, 1.5).enter(), 1e-12);
        assertEquals(0.5, t.at(0, 2).enter(), 1e-12);
        assertEquals(1, t.at(0, 3).enter());
        assertEquals(1, t.at(0, 300).enter());
        assertTrue(t.at(0, 1.5).animating());
        assertFalse(t.at(0, 3).animating());
        assertFalse(t.at(0, 0.5).animating(), "waiting is not animating");
    }

    @Test
    void aZeroDurationIsAnInstantJumpAtTheDelay() {
        var t = enter(0, 0.5, 0, Easing.EASE_IN);
        assertFalse(t.at(0, 0.49).visible());
        assertTrue(t.at(0, 0.5).visible());
        assertEquals(1, t.at(0, 0.5).enter());
    }

    @Test
    void theInitialFrameHidesEverythingThatHasNotStartedAndReservesItsSpace() {
        assertFalse(enter(1, 0, 0.5, Easing.LINEAR).initial().visible(), "a click group above 0");
        assertFalse(enter(0, 1, 0.5, Easing.LINEAR).initial().visible(), "a delay");
        assertFalse(enter(0, 0, 0.5, Easing.LINEAR).initial().visible(), "a wipe is at zero progress");
        assertTrue(enter(0, 0, 0, Easing.LINEAR).initial().visible(), "no effect: visible at once");
        assertTrue(new NTxMotionTimeline(null, null, null).initial().visible(), "no effects at all");
    }

    @Test
    void theClickGroupStartsTheClockOfItsOwnEffects() {
        var t = enter(2, 0.5, 1, Easing.EASE_IN);
        assertEquals(0, t.at(0, 100).enter(), "before the group, however long the page has been shown");
        assertEquals(0, t.at(1, 100).enter());
        assertEquals(0, t.at(2, 0.5).enter());
        assertEquals(0.25, t.at(2, 1.0).enter(), 1e-12);
        assertEquals(1, t.at(3, 0).enter(), "a later group finds it settled");
    }

    @Test
    void anExitHidesTheContentFromItsGroupAndStaysHidden() {
        var t = new NTxMotionTimeline(null, null, new Effect(2, 0, 1, Easing.LINEAR));
        assertTrue(t.at(1, 50).visible());
        assertTrue(t.at(2, 0.5).visible(), "leaving: still partly there");
        assertEquals(0.5, t.at(2, 0.5).exit(), 1e-12);
        assertFalse(t.at(2, 1).visible());
        assertFalse(t.at(3, 0).visible());
        assertFalse(t.settledAt(5).visible());
    }

    @Test
    void anEmphasisIsAPulseThatReturnsToRest() {
        var t = new NTxMotionTimeline(null, new Effect(1, 0, 2, Easing.LINEAR), null);
        assertEquals(0, t.at(0, 9).emphasis());
        assertEquals(0, t.at(1, 0).emphasis());
        assertEquals(0.5, t.at(1, 0.5).emphasis(), 1e-12);
        assertEquals(1, t.at(1, 1).emphasis(), 1e-12);
        assertEquals(0.5, t.at(1, 1.5).emphasis(), 1e-12);
        assertEquals(0, t.at(1, 2).emphasis());
        assertEquals(0, t.at(2, 0).emphasis(), "settled: at rest");
        assertTrue(t.at(1, 1).visible(), "an emphasis never changes visibility");
    }

    @Test
    void enterEmphasisAndExitCompose() {
        var t = new NTxMotionTimeline(new Effect(0, 0, 1, Easing.LINEAR), new Effect(1, 0, 1, Easing.LINEAR),
                new Effect(2, 0.5, 1, Easing.LINEAR));
        assertEquals(0.5, t.at(0, 0.5).enter(), 1e-12);
        assertEquals(1, t.at(1, 0).enter());
        assertEquals(1, t.at(1, 0.5).emphasis(), 1e-12);
        assertTrue(t.at(2, 0.4).visible(), "the exit waits for its delay");
        assertEquals(0, t.at(2, 0.4).exit());
        assertFalse(t.at(2, 1.5).visible());
    }

    @Test
    void thePrintableFrameShowsEverythingAndAppliesNoExit() {
        var t = new NTxMotionTimeline(new Effect(3, 5, 5, Easing.EASE_IN), new Effect(1, 0, 1, Easing.LINEAR),
                new Effect(4, 0, 1, Easing.LINEAR));
        var p = t.printable();
        assertTrue(p.visible());
        assertEquals(1, p.enter());
        assertEquals(0, p.emphasis());
        assertEquals(0, p.exit());
        assertFalse(p.animating());
        assertFalse(t.settledAt(4).visible(), "while the printable frame ignores exits, a played deck hides them");
    }

    @Test
    void aFrameIsAPureFunctionOfGroupAndTimeSoBackwardAndReplayRepeatIt() {
        var t = new NTxMotionTimeline(new Effect(1, 0.2, 0.8, Easing.EASE_IN_OUT), new Effect(2, 0, 1, Easing.EASE_OUT),
                new Effect(3, 0, 0.5, Easing.STEP));
        double[] times = {0, 0.1, 0.2, 0.6, 1.0, 1.4, 9};
        for (int g = 0; g <= 4; g++) {
            for (double s : times) {
                assertEquals(t.at(g, s), t.at(g, s), "group " + g + " at " + s);
            }
            assertEquals(t.at(g, 1e6), t.settledAt(g), "settled state of group " + g);
        }
        // moving back one group shows the earlier group's settled frame, which has no memory of the later one
        assertEquals(t.settledAt(1), t.at(1, 1e6));
        assertTrue(t.settledAt(1).enter() == 1 && t.settledAt(1).emphasis() == 0 && t.settledAt(1).exit() == 0);
        // enter progress never decreases as time advances
        double last = 0;
        for (double s = 0; s <= 2; s += 0.05) {
            double now = t.at(1, s).enter();
            assertTrue(now >= last - 1e-12, "monotone at " + s);
            last = now;
        }
    }

    private static final String LESSON = """
            styles {
                @answer { reveal-after: 0, wipe-duration: 1, reveal-easing: ease-in }
            }
            page(background-color: white) {
                rectangle(class: answer, size: (100px, 40px), background-color: "#ff0000")
                rectangle(class: answer, position: (60, 70), size: (100px, 40px), background-color: "#ff0000", reveal-easing: linear)
            }
            """;

    @Test
    void easingComesFromTheCascadeAndAnInlineValueOverridesIt() {
        var engine = new DefaultNTxEngine();
        var doc = engine.loadDocument(new ByteArrayInputStream(LESSON.getBytes(StandardCharsets.UTF_8)));
        var page = doc.page(0).get();
        var clock = new Clock();
        var cfg = new NTxNodeRendererConfig(600, 400).withAnimate(true).withPrint(true)
                .setCapability(NtxPageLifecycle.CAPABILITY_PAGE_LIFECYCLE, clock);
        clock.elapsedMillis = 0;
        assertEquals(0, red(engine, page, cfg), "the initial frame");
        clock.elapsedMillis = 500;
        // ease-in at half way is a quarter (1000 px of 4000), linear is a half (2000 px)
        assertEquals(3000, red(engine, page, cfg), 120);
        clock.elapsedMillis = 5000;
        assertEquals(8000, red(engine, page, cfg), 120, "the settled frame");
        var printed = engine.renderImage(page, new NTxNodeRendererConfig(600, 400).withAnimate(false).withPrint(true));
        assertEquals(8000, countRed(printed.getRGB(0, 0, 600, 400, null, 0, 600)), 120, "the printable frame");
    }

    private static int red(DefaultNTxEngine engine, net.thevpc.ntexup.api.engine.NTxCompiledPage page, NTxNodeRendererConfig cfg) {
        var img = engine.renderImage(page, cfg);
        return countRed(img.getRGB(0, 0, img.getWidth(), img.getHeight(), null, 0, img.getWidth()));
    }

    private static int countRed(int[] pixels) {
        int n = 0;
        for (int p : pixels) {
            if ((p & 0xffffff) == 0xff0000) {
                n++;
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
