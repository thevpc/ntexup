package net.thevpc.ntexup.api.renderer;

import java.util.HashMap;
import java.util.Map;
import java.util.WeakHashMap;

/**
 * Small per-page notebook that components use to tell later components about themselves: a graph registers its
 * traces and vertices, a sequence diagram further down the page reads them. Keyed by the render session, so it is
 * empty at the start of every page render and released with it. Only what rendered earlier on the page is visible.
 */
public final class NTxPageScratch {
    private static final Map<NTxRenderSession, Map<String, Object>> NOTES = new WeakHashMap<>();

    private NTxPageScratch() {
    }

    public static synchronized void put(NTxRenderSession session, String key, Object value) {
        if (session != null) {
            NOTES.computeIfAbsent(session, k -> new HashMap<>()).put(key, value);
        }
    }

    public static synchronized <T> T get(NTxRenderSession session, String key, Class<T> type) {
        Map<String, Object> m = session == null ? null : NOTES.get(session);
        Object v = m == null ? null : m.get(key);
        return type.isInstance(v) ? type.cast(v) : null;
    }
}
