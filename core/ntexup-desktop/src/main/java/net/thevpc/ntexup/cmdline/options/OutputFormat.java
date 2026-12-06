package net.thevpc.ntexup.cmdline.options;

public enum OutputFormat {
    PDF, IMAGE, HTML_STATIC, NTXP,
    /** live html export (the {@code html} command) */
    HTML,
    /** rendered primitives (tson), for debugging and golden tests */
    DUMP,
    /** render every page in memory (low resolution) to surface errors, write nothing */
    CHECK,
    /** raw source archive, nothing rewritten ({@code zip}) */
    ZIP,
    /** source archive with external assets/images/includes vendored but versioned themes kept ({@code ntxb}) */
    BUNDLE,
    /** source archive with every external resource vendored, themes included ({@code ntxn}) */
    NORMALIZED
}
