package net.thevpc.ntexup.cmdline.options;

import net.thevpc.nuts.io.NPath;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code portable} verifies that every resource of a deck lives inside the
 * project folder. It writes nothing and exits 1 when the deck is not portable.
 */
public class PortableActionOptions extends ActionOptions {
    public List<NPath> paths = new ArrayList<>();
    public boolean strict;

    public PortableActionOptions() {
        super(Action.PORTABLE);
    }

    public PortableActionOptions addPath(NPath path) {
        paths.add(path);
        return this;
    }
}
