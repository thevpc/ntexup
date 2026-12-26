package net.thevpc.ntexup.engine.renderer.image;

import java.awt.geom.Rectangle2D;

/**
 * One finding of the layout check, with enough context to locate and judge it: the page, the component and its
 * path, the file it is written in (and the call site when it comes from a reusable component), the expected and the
 * measured bounds and which edges are off. {@link #text()} is the single-line form that the text report shows;
 * {@link #toJson()} is the structured form that {@code --diagnostics} writes.
 */
public final class NTxLayoutIssue {
    public enum Kind {
        PAGE_EDGE("crosses-page-edge"),
        TEXT_OVERFLOW("text-overflow"),
        CELL_OVERFLOW("cell-overflow"),
        OVERLAP("overlap");

        private final String id;

        Kind(String id) {
            this.id = id;
        }

        public String id() {
            return id;
        }
    }

    private final Kind kind;
    private final int page;
    private final String component;
    private final String type;
    private final String name;
    private final String path;
    private final String file;
    private final String calledFrom;
    private final Integer line;
    private final Rectangle2D expected;
    private final Rectangle2D measured;
    private final String excess;
    private final String message;
    private final String other;

    NTxLayoutIssue(Kind kind, int page, String component, String type, String name, String path, String file,
                   String calledFrom, Integer line, Rectangle2D expected, Rectangle2D measured, String excess,
                   String message, String other) {
        this.kind = kind;
        this.page = page;
        this.component = component;
        this.type = type;
        this.name = name;
        this.path = path;
        this.file = file;
        this.calledFrom = calledFrom;
        this.line = line;
        this.expected = expected;
        this.measured = measured;
        this.excess = excess;
        this.message = message;
        this.other = other;
    }

    public Kind kind() {
        return kind;
    }

    /** 1-based page number; 0 until the renderer assigns it. */
    public int page() {
        return page;
    }

    NTxLayoutIssue onPage(int page) {
        return new NTxLayoutIssue(kind, page, component, type, name, path, file, calledFrom, line, expected, measured, excess, message, other);
    }

    /** Component label as the text report prints it, e.g. {@code text 'Total'}. */
    public String component() {
        return component;
    }

    /** Component path from the page, e.g. {@code page > grid > text[3] 'Total'}. */
    public String path() {
        return path;
    }

    /** File the component is written in, or null for an anonymous source. */
    public String file() {
        return file;
    }

    /** Where a reusable component was called from, or null. */
    public String calledFrom() {
        return calledFrom;
    }

    /**
     * Best effort 1-based line in {@link #file()}: the only line that mentions the component's name or text.
     * Null when the file cannot be read or the match is not unique (the parser keeps no positions).
     */
    public Integer line() {
        return line;
    }

    public Rectangle2D expected() {
        return expected;
    }

    public Rectangle2D measured() {
        return measured;
    }

    /** Edges that are off and by how much, e.g. {@code 3 px right}; empty when not applicable. */
    public String excess() {
        return excess;
    }

    /** The message of the report without the location block. */
    public String message() {
        return message;
    }

    /** Single line text report: the message followed by where and by how much. */
    public String text() {
        StringBuilder sb = new StringBuilder(message);
        sb.append(" {path: ").append(path);
        if (file != null) {
            sb.append("; file: ").append(file);
            if (line != null) {
                sb.append(':').append(line);
            }
        }
        if (calledFrom != null) {
            sb.append("; called from: ").append(calledFrom);
        }
        if (expected != null) {
            sb.append("; expected: ").append(box(expected));
        }
        sb.append("; measured: ").append(box(measured));
        return sb.append('}').toString();
    }

    public String toJson() {
        StringBuilder sb = new StringBuilder("{");
        sb.append("\"kind\": ").append(q(kind.id()));
        sb.append(", \"page\": ").append(page);
        sb.append(", \"component\": ").append(q(component));
        sb.append(", \"type\": ").append(q(type));
        if (name != null) {
            sb.append(", \"name\": ").append(q(name));
        }
        sb.append(", \"path\": ").append(q(path));
        if (file != null) {
            sb.append(", \"file\": ").append(q(file));
        }
        if (line != null) {
            sb.append(", \"line\": ").append(line);
        }
        if (calledFrom != null) {
            sb.append(", \"calledFrom\": ").append(q(calledFrom));
        }
        if (expected != null) {
            sb.append(", \"expected\": ").append(json(expected));
        }
        sb.append(", \"measured\": ").append(json(measured));
        if (excess != null && !excess.isEmpty()) {
            sb.append(", \"excess\": ").append(q(excess));
        }
        if (other != null) {
            sb.append(", \"overlaps\": ").append(q(other));
        }
        return sb.append('}').toString();
    }

    private static String box(Rectangle2D b) {
        return "(x=" + Math.round(b.getX()) + ", y=" + Math.round(b.getY())
                + ", width=" + Math.round(b.getWidth()) + ", height=" + Math.round(b.getHeight()) + " px)";
    }

    private static String json(Rectangle2D b) {
        return "{\"x\": " + Math.round(b.getX()) + ", \"y\": " + Math.round(b.getY())
                + ", \"width\": " + Math.round(b.getWidth()) + ", \"height\": " + Math.round(b.getHeight()) + "}";
    }

    static String q(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : String.valueOf(s).toCharArray()) {
            switch (c) {
                case '"':
                    sb.append("\\\"");
                    break;
                case '\\':
                    sb.append("\\\\");
                    break;
                case '\n':
                    sb.append("\\n");
                    break;
                case '\r':
                    sb.append("\\r");
                    break;
                case '\t':
                    sb.append("\\t");
                    break;
                default:
                    if (c < 0x20) {
                        sb.append(String.format("\\u%04x", (int) c));
                    } else {
                        sb.append(c);
                    }
            }
        }
        return sb.append('"').toString();
    }
}
