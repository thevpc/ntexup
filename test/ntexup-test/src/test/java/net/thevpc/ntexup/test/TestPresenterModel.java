package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.presenter.NTxPresenterModel;
import net.thevpc.ntexup.api.renderer.NtxRevealSteps;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** PLAY-03: what the presenter's window says, apart from the pictures. */
class TestPresenterModel {
    @Test
    void theNextCueIsTheNextClickThenTheNextSlideThenTheEnd() {
        NTxPresenterModel m = new NTxPresenterModel(3);
        m.show(0, 2, 0, "Layout");
        assertEquals("slide 1 / 3", m.position());
        assertEquals("click 1 of 2 on this slide", m.nextCue());
        m.show(0, 2, 1, "Layout");
        assertEquals("click 2 of 2 on this slide", m.nextCue());
        m.show(0, 2, 2, "Layout");
        assertEquals("next slide: Layout", m.nextCue());
        m.show(1, 0, 0, null);
        assertEquals("next slide", m.nextCue(), "a slide that does not build goes straight on");
        m.show(2, 0, 0, null);
        assertTrue(m.isLastSlide());
        assertEquals("end of the talk", m.nextCue());
        m.show(2, 3, 1, null);
        assertEquals("click 2 of 3 on this slide", m.nextCue(), "the last slide still has its clicks");
    }

    @Test
    void outOfRangeValuesAreClamped() {
        NTxPresenterModel m = new NTxPresenterModel(2);
        m.show(9, 1, 7, "x");
        assertEquals("slide 2 / 2", m.position());
        assertEquals("end of the talk", m.nextCue());
    }

    @Test
    void theTimerCountsOnlyWhileRunningAndShowsTheOvertime() {
        NTxPresenterModel m = new NTxPresenterModel(1);
        m.setPlannedMinutes(20);
        assertEquals("00:00 / 20:00", m.clock(0));
        m.start(1_000);
        assertEquals("01:00 / 20:00", m.clock(61_000));
        m.pause(61_000);
        assertEquals("01:00 / 20:00", m.clock(900_000), "paused: it does not run");
        assertFalse(m.isRunning());
        m.toggle(900_000);
        assertTrue(m.isRunning());
        assertFalse(m.isOvertime(900_000 + 19 * 60_000));
        assertTrue(m.isOvertime(900_000 + 20 * 60_000));
        assertEquals("21:00 / 20:00  (over by 01:00)", m.clock(900_000 + 20 * 60_000));
        m.reset();
        assertEquals("00:00 / 20:00", m.clock(5_000_000));
    }

    @Test
    void withoutAPlanTheClockIsJustTheElapsedTime() {
        NTxPresenterModel m = new NTxPresenterModel(1);
        m.start(0);
        assertEquals("65:05".replace("65:05", "1:05:05"), m.clock(3_905_000), "an hour is shown as h:mm:ss");
        assertFalse(m.isOvertime(10_000_000_000L));
    }

    @Test
    void aPagesClicksAreCountedFromItsRevealSteps() {
        NtxRevealSteps s = new NtxRevealSteps();
        assertEquals(0, s.cueCount());
        assertEquals(0, s.cueIndex());
        s.elapsedMillis(1, 0);
        s.elapsedMillis(3, 0);
        s.elapsedMillis(7, 0);
        assertEquals(3, s.cueCount(), "groups 1, 3 and 7 are three clicks; gaps in the numbers do not count");
        assertEquals(0, s.cueIndex());
        s.next(0);
        assertEquals(1, s.cueIndex());
        s.next(0);
        s.next(0);
        assertEquals(3, s.cueIndex());
        s.previous();
        assertEquals(2, s.cueIndex());
        s.showLast();
        assertEquals(3, s.cueIndex(), "entering from the next slide shows the finished page");
    }
}
