package net.thevpc.ntexup.api.ink;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * The marks on one slide, with undo and redo. The slide is the unit: marks stay while the audience's view of the
 * slide changes (reveal clicks, back, replay), because they belong to the page and not to a step.
 * Each edit is one undo step; a new edit after an undo drops what could have been redone.
 */
public final class NTxInkPage {
    private List<NTxInkStroke> strokes = new ArrayList<>();
    private final Deque<List<NTxInkStroke>> undo = new ArrayDeque<>();
    private final Deque<List<NTxInkStroke>> redo = new ArrayDeque<>();
    private int version;

    public List<NTxInkStroke> strokes() {
        return List.copyOf(strokes);
    }

    public boolean isEmpty() {
        return strokes.isEmpty();
    }

    /** Increases on every change, undo and redo included: a view repaints when it differs from the last one it drew. */
    public int version() {
        return version;
    }

    private void checkpoint() {
        undo.push(new ArrayList<>(strokes));
        redo.clear();
        version++;
    }

    public void add(NTxInkStroke stroke) {
        checkpoint();
        strokes.add(stroke);
    }

    /** Puts a stroke back in place of the one with the same id (a move, a control point edit). */
    public boolean replace(NTxInkStroke stroke) {
        for (int i = 0; i < strokes.size(); i++) {
            if (strokes.get(i).id().equals(stroke.id())) {
                checkpoint();
                strokes.set(i, stroke);
                return true;
            }
        }
        return false;
    }

    /**
     * While a mark is being dragged each pointer move replaces it without a new undo step; call {@link #commit()}
     * with the state before the drag when it ends. See {@link #replaceTransient}.
     */
    public boolean replaceTransient(NTxInkStroke stroke) {
        for (int i = 0; i < strokes.size(); i++) {
            if (strokes.get(i).id().equals(stroke.id())) {
                strokes.set(i, stroke);
                version++;
                return true;
            }
        }
        return false;
    }

    /** Records the page as it was before a transient edit as one undo step. */
    public void commit(List<NTxInkStroke> before) {
        undo.push(new ArrayList<>(before));
        redo.clear();
        version++;
    }

    public boolean remove(String id) {
        for (int i = 0; i < strokes.size(); i++) {
            if (strokes.get(i).id().equals(id)) {
                checkpoint();
                strokes.remove(i);
                return true;
            }
        }
        return false;
    }

    /** Removes several marks as one undo step (the eraser dragged across a slide). */
    public int removeAll(java.util.Collection<String> ids) {
        List<NTxInkStroke> kept = new ArrayList<>();
        for (NTxInkStroke s : strokes) {
            if (!ids.contains(s.id())) {
                kept.add(s);
            }
        }
        int removed = strokes.size() - kept.size();
        if (removed > 0) {
            checkpoint();
            strokes = kept;
        }
        return removed;
    }

    public void clear() {
        if (strokes.isEmpty()) {
            return;
        }
        checkpoint();
        strokes = new ArrayList<>();
    }

    public boolean canUndo() {
        return !undo.isEmpty();
    }

    public boolean canRedo() {
        return !redo.isEmpty();
    }

    public boolean undo() {
        if (undo.isEmpty()) {
            return false;
        }
        redo.push(strokes);
        strokes = undo.pop();
        version++;
        return true;
    }

    public boolean redo() {
        if (redo.isEmpty()) {
            return false;
        }
        undo.push(strokes);
        strokes = redo.pop();
        version++;
        return true;
    }

    /** The topmost mark within {@code tolerance} (a fraction of the page height) of the point, or null. */
    public NTxInkStroke hit(double x, double y, double aspect, double tolerance) {
        for (int i = strokes.size() - 1; i >= 0; i--) {
            NTxInkStroke s = strokes.get(i);
            if (s.distance(x, y, aspect) <= tolerance + s.width() / 2) {
                return s;
            }
        }
        return null;
    }

    /** Replaces the whole content (loading a saved session); history starts again. */
    void load(List<NTxInkStroke> loaded) {
        strokes = new ArrayList<>(loaded);
        undo.clear();
        redo.clear();
        version++;
    }
}
