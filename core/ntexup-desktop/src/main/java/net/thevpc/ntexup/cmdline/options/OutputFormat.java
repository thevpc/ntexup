package net.thevpc.ntexup.cmdline.options;

public enum OutputFormat {
    PDF, IMAGE, HTML_STATIC, NTXP,
    /** live html export (the {@code html} command) */
    HTML,
    /** rendered primitives (tson), for debugging and golden tests */
    DUMP,
    /** render every page in memory (low resolution) to surface errors, write nothing */
    CHECK
}
