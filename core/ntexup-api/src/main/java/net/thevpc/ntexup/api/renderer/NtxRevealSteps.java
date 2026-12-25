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

    public NtxRevealSteps() {
        groups.add(0);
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

    public synchronized boolean next(long now) {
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
