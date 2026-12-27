package net.thevpc.ntexup.cmdline.options;

import net.thevpc.ntexup.engine.repo.NTxPortabilityTool;
import net.thevpc.nuts.io.NPath;

import java.util.ArrayList;
import java.util.List;

/**
 * {@code ntxn}/{@code ntxb} copies external assets/themes/includes into the
 * project and rewrites references. With {@code output == null} the project is
 * changed in place; otherwise a copy is written there. An output ending in
 * {@code .zip}, {@code .ntxb} or {@code .ntxn} produces an archive.
 */
public class NormalizeActionOptions extends ActionOptions {
    public List<NPath> paths = new ArrayList<>();
    public NPath output;
    public boolean force;
    public NTxPortabilityTool.Mode mode = NTxPortabilityTool.Mode.NORMALIZED;

    public NormalizeActionOptions() {
        super(Action.NORMALIZE);
    }

    public NormalizeActionOptions addPath(NPath path) {
        paths.add(path);
        return this;
    }
}
