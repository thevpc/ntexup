package net.thevpc.ntexup.engine.renderer.screen;

import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.nuts.Nuts;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.lang.reflect.Field;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import static org.junit.jupiter.api.Assertions.*;

/**
 * MOTION-05: a page visit starts clean. Clicks made before the first paint are not lost, an old timer or an old
 * render cannot change the page shown now, and replaying a page does not flash its finished state. The view runs
 * headless; its render pool and Swing timers are the real ones.
 */
class PageViewVisitTest {
    private static final String STEPPED = "page(background-color: white) { "
            + "rectangle(position: (20, 20), origin: top-left, size: (100px, 80px), background-color: \"#ff0000\", reveal-step: 1) "
            + "rectangle(position: (60, 20), origin: top-left, size: (100px, 80px), background-color: \"#0000ff\", reveal-step: 2) }";
    private static final String PLAIN = "page(background-color: white) { "
            + "rectangle(position: (20, 20), origin: top-left, size: (100px, 80px), background-color: \"#ff0000\") }";

    @BeforeAll
    static void initialize() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    private static PageView view(String source) {
        var engine = new DefaultNTxEngine();
        NTxCompiledDocument doc = engine.loadDocument(new ByteArrayInputStream(source.getBytes(StandardCharsets.UTF_8)));
        PageView v = new PageView(doc, doc.page(0).get(), engine);
        v.setSize(600, 400);
        return v;
    }

    private static BufferedImage image(PageView v) throws Exception {
        Field f = PageView.class.getDeclaredField("pageImage");
        f.setAccessible(true);
        return (BufferedImage) f.get(v);
    }

    private static boolean until(BooleanSupplier condition) throws InterruptedException {
        for (int i = 0; i < 300; i++) {
            if (condition.getAsBoolean()) {
                return true;
            }
            Thread.sleep(20);
        }
        return condition.getAsBoolean();
    }

    private static int rgb(PageView v, int x, int y) throws Exception {
        BufferedImage img = image(v);
        return img == null ? -1 : img.getRGB(x, y) & 0xffffff;
    }

    // red box x 120..220, blue box x 360..460, both y 80..160
    private static final int RED_X = 170, BLUE_X = 410, Y = 120;

    @Test
    void aClickBeforeTheFirstPaintIsKeptAndAdvancesTheFirstStep() throws Exception {
        PageView v = view(STEPPED);
        v.onShow(false);
        assertTrue(v.navigateReveal(true), "taken as a step, not as 'no more steps'");
        assertTrue(until(() -> {
            try {
                return rgb(v, RED_X, Y) == 0xff0000;
            } catch (Exception e) {
                return false;
            }
        }), "the queued click revealed step 1 once the page had reported its steps");
        assertEquals(0xffffff, rgb(v, BLUE_X, Y), "step 2 is still hidden");
        v.discard();
    }

    @Test
    void clicksBeyondTheLastStepGoOnToTheNextPage() throws Exception {
        PageView v = view(PLAIN);
        AtomicInteger surplus = new AtomicInteger();
        v.setSurplusClicks(surplus::addAndGet);
        v.onShow(false);
        assertTrue(v.navigateReveal(true));
        assertTrue(v.navigateReveal(true));
        assertTrue(until(() -> surplus.get() == 2), "both queued clicks had nothing to reveal and move on, got " + surplus.get());
        v.discard();
    }

    @Test
    void replayingAPageStartsFromItsInitialFrameNotItsFinishedOne() throws Exception {
        PageView v = view(STEPPED);
        v.onShow(false);
        assertTrue(until(() -> {
            try {
                return image(v) != null;
            } catch (Exception e) {
                return false;
            }
        }));
        v.navigateReveal(true);
        v.navigateReveal(true);
        assertTrue(until(() -> {
            try {
                return rgb(v, BLUE_X, Y) == 0x0000ff;
            } catch (Exception e) {
                return false;
            }
        }), "finished state reached");
        BufferedImage finished = image(v);
        v.onHide();
        v.onShow(false);
        assertNotSame(finished, image(v), "the finished image is not shown again");
        assertTrue(until(() -> {
            try {
                return image(v) != null && rgb(v, RED_X, Y) == 0xffffff && rgb(v, BLUE_X, Y) == 0xffffff;
            } catch (Exception e) {
                return false;
            }
        }), "the replay starts with both steps hidden");
        v.discard();
    }

    @Test
    void anOldTimerStopsWhenThePageIsHiddenAndCannotTickAfterItIsDiscarded() throws Exception {
        PageView v = view(PLAIN);
        AtomicInteger ticks = new AtomicInteger();
        v.onShow(false);
        var timer = v.lifecycle().newTimer(new Object(), 10, ticks::incrementAndGet);
        assertTrue(until(() -> ticks.get() >= 3), "ticks while shown");
        v.onHide();
        Thread.sleep(80);
        int atHide = ticks.get();
        Thread.sleep(200);
        assertTrue(ticks.get() <= atHide + 1, "no ticks while hidden: " + atHide + " -> " + ticks.get());
        v.onShow(false);
        assertTrue(until(() -> ticks.get() > atHide + 2), "ticks resume when the page is shown again");
        v.discard();
        Thread.sleep(80);
        int atDiscard = ticks.get();
        Thread.sleep(200);
        assertTrue(ticks.get() <= atDiscard + 1, "a discarded page never ticks again");
        assertFalse(timer.isRunning());
    }

    @Test
    void aPageShownLaterIsNotTouchedByTheTimersOfThePageBeforeIt() throws Exception {
        PageView first = view(PLAIN);
        PageView second = view(PLAIN);
        AtomicInteger firstTicks = new AtomicInteger();
        AtomicInteger secondTicks = new AtomicInteger();
        first.onShow(false);
        first.lifecycle().newTimer(new Object(), 10, firstTicks::incrementAndGet);
        assertTrue(until(() -> firstTicks.get() >= 3));
        first.onHide();
        second.onShow(false);
        second.lifecycle().newTimer(new Object(), 10, secondTicks::incrementAndGet);
        Thread.sleep(80);
        int before = firstTicks.get();
        assertTrue(until(() -> secondTicks.get() >= 5));
        assertTrue(firstTicks.get() <= before + 1, "the first page stays quiet while the second shows");
        first.discard();
        second.discard();
    }

    @Test
    void aPageArrivedAtByATransitionStartsItsOwnClockWhenTheTransitionEnds() throws Exception {
        PageView v = view(PLAIN);
        v.onShow(false);
        v.holdClock();
        Thread.sleep(150);
        assertEquals(0, v.lifecycle().showElapsedMillis(), "held: the page's effects have not started");
        v.releaseClock();
        Thread.sleep(150);
        long elapsed = v.lifecycle().showElapsedMillis();
        assertTrue(elapsed >= 100 && elapsed < 1000, "released: the clock runs from the release, got " + elapsed);
        long before = v.lifecycle().showStartTime();
        v.releaseClock();
        assertEquals(before, v.lifecycle().showStartTime(), "a late release of an old transition does not restart the clock");
        v.discard();
    }
}
