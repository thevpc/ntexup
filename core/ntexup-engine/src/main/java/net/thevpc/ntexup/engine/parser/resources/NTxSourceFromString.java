package net.thevpc.ntexup.engine.parser.resources;

import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.util.NOptional;

/**
 * In-memory source associated with a logical path, so relative includes and
 * compiler declaration paths keep working for unsaved editor buffers.
 */
public class NTxSourceFromString implements NTxSource {
    private final NPath path;
    private final String content;

    public NTxSourceFromString(NPath path, String content) {
        this.path = path;
        this.content = content == null ? "" : content;
    }

    @Override
    public NOptional<NPath> path() {
        return NOptional.of(path);
    }

    @Override
    public void save() {
        // read-only editor snapshot
    }

    @Override
    public boolean changed() {
        return false;
    }

    @Override
    public String shortName() {
        return path == null ? "new" : String.valueOf(path.name());
    }

    @Override
    public String toString() {
        return shortName();
    }

    public String content() {
        return content;
    }
}
