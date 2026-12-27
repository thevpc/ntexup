package net.thevpc.ntexup.test;

import net.thevpc.ntexup.api.renderer.NtxRevealSteps;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/** MOTION-05: the click state of one page visit under rapid clicks, reverse navigation, jumps and replay. */
class TestRevealNavigation {
    private static final long RUNNING = 0, SETTLED = Long.MAX_VALUE, HIDDEN = -1;

    /** Steps of a page that has already been painted and reported groups 1 to 3. */
    private static NtxRevealSteps painted() {
        NtxRevealSteps s = new NtxRevealSteps();
        for (int g = 1; g <= 3; g++) {
            s.elapsedMillis(g, 0);
        }
        return s;
    }

    /** 'h' hidden, 'r' running, 's' settled, for groups 1..3 at the given clock. */
    private static String state(NtxRevealSteps s, long now) {
        StringBuilder sb = new StringBuilder();
        for (int g = 1; g <= 3; g++) {
            long e = s.elapsedMillis(g, now);
            sb.append(e < 0 ? 'h' : e == SETTLED ? 's' : 'r');
        }
        return sb.toString();
    }

    @Test
    void rapidClicksSettleEveryEarlierGroupAtOnce() {
        var s = painted();
        assertEquals("hhh", state(s, 0));
        s.next(100);
        s.next(110);
        assertEquals("srh", state(s, 120), "group 1 does not finish its entrance, it settles, group 2 starts at 110");
        assertEquals(10, s.elapsedMillis(2, 120), "group 2 time counts from its own click");
        s.next(130);
        assertEquals("ssr", state(s, 135));
        assertFalse(s.next(140), "a click past the last group is not a step");
        assertEquals("ssr", state(s, 150));
    }

    @Test
    void backwardShowsThePriorGroupSettledAndForwardReplaysItsEntrance() {
        var s = painted();
        s.next(0);
        s.next(1000);
        s.next(2000);
        assertEquals("ssr", state(s, 2100));
        assertTrue(s.previous());
        assertEquals("ssh", state(s, 2200), "group 2 is the current one again, settled, group 3 hidden");
        assertEquals(SETTLED, s.elapsedMillis(2, 2200), "going back shows the settled frame, with no replayed entrance");
        assertEquals(HIDDEN, s.elapsedMillis(3, 2200));
        assertTrue(s.next(3000));
        assertEquals(50, s.elapsedMillis(3, 3050), "going forward again replays the entrance from the new click");
        assertTrue(s.previous());
        assertTrue(s.previous());
        assertTrue(s.previous());
        assertFalse(s.previous(), "at the start there is nothing to go back to");
        assertEquals("hhh", state(s, 4000));
    }

    @Test
    void backAndForwardAreExactInversesWhateverTheClicks() {
        var s = painted();
        String[] seen = new String[4];
        for (int i = 0; i <= 3; i++) {
            seen[i] = state(s, 1_000_000L * (i + 1)).replace('r', 's');
            s.next(1_000_000L * (i + 1));
        }
        // walk back: each earlier frame, settled, equals what was shown on the way forward
        assertEquals("sss", state(s, 9_000_000).replace('r', 's'));
        for (int i = 3; i >= 1; i--) {
            assertTrue(s.previous());
            assertEquals(seen[i - 1], state(s, 9_000_001).replace('r', 's'), "after going back from " + i);
        }
    }

    @Test
    void enteringFromTheNextPageShowsTheLastBuildAndGoesBackFromThere() {
        var s = painted();
        s.showLast();
        assertEquals("sss", state(s, 0));
        assertFalse(s.next(10), "already on the last step");
        assertTrue(s.previous());
        assertEquals("ssh", state(s, 20));
    }

    @Test
    void aNewVisitIsACleanReplayAndNothingOfTheOldOneLeaksIn() {
        var first = painted();
        first.next(0);
        first.next(10);
        var second = painted();
        assertEquals("hhh", state(second, 5000), "the replay starts hidden whatever the old visit did");
        assertEquals("srh", state(first, 5000), "and the old visit keeps its own state");
        second.next(5000);
        assertEquals("rhh", state(second, 5001));
        assertEquals("srh", state(first, 5001));
    }

    @Test
    void clicksBeforeThePaintAreQueuedAndReplayedInOrderOnceTheGroupsAreKnown() {
        var s = NtxRevealSteps.discovering();
        assertTrue(s.next(0), "taken");
        assertTrue(s.next(5), "taken");
        assertFalse(s.isSealed());
        // the first paint reports the groups
        for (int g = 1; g <= 3; g++) {
            s.elapsedMillis(g, 0);
        }
        assertEquals(0, s.seal(50), "two clicks, three groups: nothing left over");
        assertEquals("srh", state(s, 60));
        assertEquals(10, s.elapsedMillis(2, 60), "queued clicks advance at the moment they are replayed");
    }

    @Test
    void clicksPastTheLastGroupAreHandedBack() {
        var s = NtxRevealSteps.discovering();
        s.next(0);
        s.next(0);
        s.next(0);
        s.elapsedMillis(1, 0);
        assertEquals(2, s.seal(10), "one group, three queued clicks: two go past the last step");
        var plain = NtxRevealSteps.discovering();
        plain.next(0);
        assertEquals(1, plain.seal(10), "a page with no groups gives the click back");
    }

    @Test
    void aBackClickBeforeThePaintTakesBackAQueuedClickOrDoesNothing() {
        var s = NtxRevealSteps.discovering();
        assertFalse(s.previous(), "nothing to go back to");
        s.next(0);
        assertTrue(s.previous(), "cancels the queued click");
        s.elapsedMillis(1, 0);
        assertEquals(0, s.seal(10));
        assertEquals(HIDDEN, s.elapsedMillis(1, 20), "no click is left to replay");
    }

    @Test
    void anOrdinaryVisitIsSealedFromTheStart() {
        assertTrue(new NtxRevealSteps().isSealed());
        assertFalse(new NtxRevealSteps().hasSteps());
        assertTrue(painted().hasSteps());
    }
}
