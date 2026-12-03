package net.thevpc.ntexup.cmdline.options;

import net.thevpc.nuts.io.NPath;

import java.util.ArrayList;
import java.util.List;

public class BuildRepoActionOptions extends ActionOptions {
    public List<NPath> paths = new ArrayList<>();
    /**
     * render thumbnails/cover.png and thumbnails/overview.png for every theme version
     */
    public boolean thumbnails = true;
    public BuildRepoActionOptions() {
        super(Action.BUILD_REPO);
    }

    public BuildRepoActionOptions addPath(NPath path) {
        paths.add(path);
        return this;
    }

}
