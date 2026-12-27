package net.thevpc.ntexup.api.renderer;

import java.util.NavigableSet;
import java.util.TreeSet;

/**
 * One page visit's ordered reveal groups. The renderer reports the resolved
 * step during painting, after structural selectors have been applied. The
 * view or export clock advances between distinct groups, skipping gaps.
 */
public final class NtxRevealSteps {
    private final NavigableSet<Integer> groups = new TreeSet<>();
    private int current;
    private boolean enteringFromEnd;
    private long enteredAt;
    private boolean completed;
    /** False until the first paint of a visit has reported the groups; clicks before that are queued. */
    private boolean sealed = true;
    private int pending;

    public NtxRevealSteps() {
        groups.add(0);
    }

    /**
     * Steps of a visit whose groups are not known yet. Groups are found while the page is painted, so a click
     * that arrives before the first paint has nothing to advance to; it is queued instead of being taken for
     * "no more steps" (which would skip the page), and replayed by {@link #seal}.
     */
    public static NtxRevealSteps discovering() {
        NtxRevealSteps s = new NtxRevealSteps();
        s.sealed = false;
        return s;
    }

    /**
     * Called once the first paint of the visit has reported its groups. Queued clicks advance now, in order.
     *
     * @return the clicks left over because the page has fewer groups than clicks: the caller treats them as
     * clicks that go past the last step
     */
    public synchronized int seal(long now) {
        sealed = true;
        int surplus = 0;
        int queued = pending;
        pending = 0;
        for (int i = 0; i < queued; i++) {
            if (!advance(now)) {
                surplus++;
            }
        }
        return surplus;
    }

    /** Notes that a click group exists, without touching where the visit is. */
    public synchronized void register(int group) {
        groups.add(group);
    }

    /** The click groups found so far, in order; always starts with 0. */
    public synchronized java.util.List<Integer> groups() {
        return new java.util.ArrayList<>(groups);
    }

    /** Shows the settled state after the clicks up to {@code group}: what a static export of that step shows. */
    public synchronized void settleAt(int group) {
        groups.add(group);
        enteringFromEnd = false;
        current = group;
        completed = true;
    }

    /** Number of clicks the page has (its click groups above 0). */
    public synchronized int cueCount() {
        return groups.size() - 1;
    }

    /** How many clicks have been made: 0 before the first, {@link #cueCount()} on the finished page. */
    public synchronized int cueIndex() {
        return groups.headSet(current, true).size() - 1;
    }

    /** True once a paint has found a click group above 0. */
    public synchronized boolean hasSteps() {
        return groups.size() > 1;
    }

    public synchronized boolean isSealed() {
        return sealed;
    }

    /** Return negative while hidden, elapsed time while entering, or MAX_VALUE once complete. */
    public synchronized long elapsedMillis(int group, long now) {
        groups.add(group);
        if (enteringFromEnd) {
            current = groups.last();
        }
        if (group > current) {
            return -1;
        }
        return group < current || completed ? Long.MAX_VALUE : Math.max(0, now - enteredAt);
    }

    /** Milliseconds since the click group now showing became active; 0 while nothing has been entered. */
    public synchronized long currentElapsedMillis(long now) {
        return current <= 0 ? 0 : Math.max(0, now - enteredAt);
    }

    public synchronized boolean next(long now) {
        if (!sealed) {
            pending++;
            return true;
        }
        return advance(now);
    }

    private boolean advance(long now) {
        Integer next = groups.higher(current);
        if (next == null) {
            return false;
        }
        enteringFromEnd = false;
        current = next;
        enteredAt = now;
        completed = false;
        return true;
    }

    /** Back navigation restores the preceding group in its settled state. */
    public synchronized boolean previous() {
        if (!sealed && pending > 0) {
            // takes back a queued click
            pending--;
            return true;
        }
        Integer before = groups.lower(current);
        if (before == null) {
            return false;
        }
        enteringFromEnd = false;
        current = before;
        completed = true;
        return true;
    }

    /** Entering a prior page from the next one shows its final build. */
    public synchronized void showLast() {
        enteringFromEnd = true;
        current = groups.last();
        completed = true;
    }
}
