package net.thevpc.ntexup.engine.renderer.screen;

import net.thevpc.ntexup.api.ink.NTxInkPage;
import net.thevpc.ntexup.api.ink.NTxInkSession;
import net.thevpc.ntexup.api.ink.NTxInkStroke;

/** Brings the marks of a loaded slide into the running session, as edits the presenter can undo. */
final class NTxInkPageCopy {
    private NTxInkPageCopy() {
    }

    static void copy(NTxInkSession from, NTxInkSession into, int slide) {
        NTxInkPage target = into.page(slide);
        target.clear();
        for (NTxInkStroke s : from.page(slide).strokes()) {
            target.add(new NTxInkStroke(into.newId(), s.kind(), s.argb(), s.width(), s.points()));
        }
    }
}
