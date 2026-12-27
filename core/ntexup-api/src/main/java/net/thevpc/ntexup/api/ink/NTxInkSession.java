package net.thevpc.ntexup.api.ink;

import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementReader;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;

/**
 * The marks of a presentation session: one {@link NTxInkPage} per slide, kept by the slide's 1-based number. The
 * session lives in memory while presenting and is written only when asked ({@link #toJson()}, a sidecar file
 * beside the deck), so a clean export of the deck and an annotated copy can both be made from the same deck.
 */
public final class NTxInkSession {
    public static final int FORMAT = 1;

    private final Map<Integer, NTxInkPage> pages = new TreeMap<>();
    private final Map<Integer, String> titles = new TreeMap<>();
    private int saved = 0;
    private int nextId = 1;

    /** The marks of a slide, created on first use. */
    public NTxInkPage page(int slideNumber) {
        return pages.computeIfAbsent(slideNumber, k -> new NTxInkPage());
    }

    public boolean has(int slideNumber) {
        NTxInkPage p = pages.get(slideNumber);
        return p != null && !p.isEmpty();
    }

    public List<Integer> annotatedSlides() {
        List<Integer> result = new ArrayList<>();
        for (var e : pages.entrySet()) {
            if (!e.getValue().isEmpty()) {
                result.add(e.getKey());
            }
        }
        return result;
    }

    /** The slide title written beside its marks, so a changed deck can be noticed when a session is loaded. */
    public void setTitle(int slideNumber, String title) {
        if (title != null) {
            titles.put(slideNumber, title);
        }
    }

    public String title(int slideNumber) {
        return titles.get(slideNumber);
    }

    public String newId() {
        return "s" + nextId++;
    }

    private int stamp() {
        int sum = 0;
        for (var e : pages.entrySet()) {
            int v = e.getValue().version();
            sum = sum * 31 + (v == 0 ? 0 : e.getKey() * 7919 + v);
        }
        return sum;
    }

    /** True when something changed since the last {@link #markSaved()} (or the load). */
    public boolean isDirty() {
        return stamp() != saved;
    }

    public void markSaved() {
        saved = stamp();
    }

    // ---- json ----

    public String toJson() {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n  \"format\": ").append(FORMAT).append(",\n  \"slides\": {");
        boolean firstPage = true;
        for (var e : pages.entrySet()) {
            if (e.getValue().isEmpty()) {
                continue;
            }
            sb.append(firstPage ? "\n" : ",\n");
            firstPage = false;
            sb.append("    \"").append(e.getKey()).append("\": {");
            String title = titles.get(e.getKey());
            if (title != null) {
                sb.append("\"title\": ").append(quote(title)).append(", ");
            }
            sb.append("\"strokes\": [");
            boolean first = true;
            for (NTxInkStroke s : e.getValue().strokes()) {
                sb.append(first ? "\n" : ",\n");
                first = false;
                sb.append("      {\"id\": ").append(quote(s.id())).append(", \"kind\": \"").append(s.kind().name().toLowerCase(Locale.ROOT))
                        .append("\", \"color\": \"").append(String.format("#%08x", s.argb())).append("\", \"width\": ").append(number(s.width()))
                        .append(", \"points\": [");
                for (int i = 0; i < s.pointCount() * 2; i++) {
                    sb.append(i == 0 ? "" : ", ").append(number(i % 2 == 0 ? s.x(i / 2) : s.y(i / 2)));
                }
                sb.append("]}");
            }
            sb.append("\n    ]}");
        }
        sb.append(firstPage ? "}\n}\n" : "\n  }\n}\n");
        return sb.toString();
    }

    private static String number(double v) {
        return String.format(Locale.ROOT, "%.5f", v).replaceAll("0+$", "").replaceAll("\\.$", ".0");
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (char c : s.toCharArray()) {
            switch (c) {
                case '"': sb.append("\\\""); break;
                case '\\': sb.append("\\\\"); break;
                case '\n': sb.append("\\n"); break;
                case '\r': sb.append("\\r"); break;
                case '\t': sb.append("\\t"); break;
                default: sb.append(c < 0x20 ? String.format("\\u%04x", (int) c) : String.valueOf(c));
            }
        }
        return sb.append('"').toString();
    }

    public static NTxInkSession read(java.nio.file.Path file) {
        try {
            return fromJson(java.nio.file.Files.readString(file, java.nio.charset.StandardCharsets.UTF_8));
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
    }

    /** Writes the session to a sidecar file and marks it saved. */
    public void write(java.nio.file.Path file) {
        try {
            java.nio.file.Files.writeString(file, toJson(), java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException ex) {
            throw new java.io.UncheckedIOException(ex);
        }
        markSaved();
    }

    /** Replaces the session with the saved one. Unknown or malformed entries are skipped. */
    public static NTxInkSession fromJson(String json) {
        NTxInkSession session = new NTxInkSession();
        NElement root = NElementReader.ofJson().read(json);
        NElement slides = field(root, "slides");
        if (slides == null || slides.asListContainer().isEmpty()) {
            return session;
        }
        int max = 0;
        for (NElement entry : slides.asListContainer().get().children()) {
            if (!entry.isNamedPair()) {
                continue;
            }
            var pair = entry.asPair().get();
            int number;
            try {
                number = Integer.parseInt(pair.key().asStringValue().orElse("").trim());
            } catch (NumberFormatException ex) {
                continue;
            }
            String title = str(field(pair.value(), "title"));
            if (title != null) {
                session.titles.put(number, title);
            }
            NElement strokes = field(pair.value(), "strokes");
            List<NTxInkStroke> loaded = new ArrayList<>();
            if (strokes != null && strokes.asArray().isPresent()) {
                for (NElement s : strokes.asArray().get()) {
                    NTxInkStroke stroke = stroke(s);
                    if (stroke != null) {
                        loaded.add(stroke);
                        max = Math.max(max, idNumber(stroke.id()));
                    }
                }
            }
            session.page(number).load(loaded);
        }
        session.nextId = max + 1;
        session.markSaved();
        return session;
    }

    private static int idNumber(String id) {
        try {
            return id.startsWith("s") ? Integer.parseInt(id.substring(1)) : 0;
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    private static NTxInkStroke stroke(NElement e) {
        String id = str(field(e, "id"));
        String kind = str(field(e, "kind"));
        String color = str(field(e, "color"));
        NElement width = field(e, "width");
        NElement points = field(e, "points");
        if (id == null || kind == null || color == null || width == null || points == null || points.asArray().isEmpty()) {
            return null;
        }
        NTxInkStroke.Kind k;
        try {
            k = NTxInkStroke.Kind.valueOf(kind.toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return null;
        }
        List<Double> values = new ArrayList<>();
        for (NElement p : points.asArray().get()) {
            values.add(p.asDoubleValue().orElse(0.0));
        }
        if (values.size() < 2 || values.size() % 2 != 0) {
            return null;
        }
        double[] pts = new double[values.size()];
        for (int i = 0; i < pts.length; i++) {
            pts[i] = values.get(i);
        }
        int argb;
        try {
            argb = (int) Long.parseLong(color.replace("#", ""), 16);
        } catch (NumberFormatException ex) {
            return null;
        }
        return new NTxInkStroke(id, k, argb, width.asDoubleValue().orElse(0.005), pts);
    }

    private static NElement field(NElement e, String name) {
        return e == null ? null : e.asListContainer().flatMap(c -> c.get(name)).orNull();
    }

    private static String str(NElement e) {
        return e == null ? null : e.asStringValue().orNull();
    }
}
