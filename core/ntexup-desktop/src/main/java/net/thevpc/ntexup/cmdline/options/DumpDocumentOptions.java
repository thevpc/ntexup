package net.thevpc.ntexup.cmdline.options;

/**
 * {@code dump} given outside of any render target : dumps the engine (extensions,
 * services, ...) instead of a document. Inside a target, {@code dump} turns that
 * target into a rendered primitives dump ({@link OutputFormat#DUMP}).
 */
public class DumpDocumentOptions extends ActionOptions {

    public DumpDocumentOptions() {
        super(Action.DUMP);
    }
}
