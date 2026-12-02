package net.thevpc.ntexup.api.engine;

import java.util.Objects;

/**
 * A named, ordered location that themes (and starter layouts) are resolved from.
 * <p>
 * A repository location may be a local folder or a git location such as
 * {@code github://thevpc/ntexup-templates}. The reserved alias {@code default}
 * points at the official GitHub template repository when no explicit location is
 * given.
 */
public final class NTxRepository {
    public static final String DEFAULT_NAME = "default";
    public static final String DEFAULT_LOCATION = "github://thevpc/ntexup-templates";

    private final String name;
    private final String location;

    public NTxRepository(String name, String location) {
        String n = strip(name);
        String l = strip(location);
        if ((l == null || l.isEmpty()) && (n == null || n.isEmpty() || DEFAULT_NAME.equalsIgnoreCase(n))) {
            n = DEFAULT_NAME;
            l = DEFAULT_LOCATION;
        }
        if (n == null || n.isEmpty()) {
            throw new IllegalArgumentException("missing repository name");
        }
        if (l == null || l.isEmpty()) {
            throw new IllegalArgumentException("missing repository location for '" + n + "'");
        }
        this.name = n;
        this.location = l;
    }

    public static NTxRepository defaultRepository() {
        return new NTxRepository(DEFAULT_NAME, DEFAULT_LOCATION);
    }

    /**
     * Parses a plain entry of a {@code repositories(...)} declaration.
     * <ul>
     *     <li>{@code default} → the official GitHub repository</li>
     *     <li>any other value → a location, with a generated {@code repo-N} alias</li>
     * </ul>
     */
    public static NTxRepository parse(String spec, int index) {
        String s = strip(spec);
        if (s == null || s.isEmpty()) {
            throw new IllegalArgumentException("empty repository");
        }
        if (DEFAULT_NAME.equalsIgnoreCase(s)) {
            return defaultRepository();
        }
        return new NTxRepository("repo-" + index, s);
    }

    public String name() {
        return name;
    }

    public String location() {
        return location;
    }

    public boolean isDefault() {
        return DEFAULT_NAME.equalsIgnoreCase(name) && DEFAULT_LOCATION.equals(location);
    }

    public boolean isRemote() {
        String l = location.toLowerCase();
        return l.startsWith("github://")
                || l.startsWith("git@")
                || l.startsWith("https://")
                || l.startsWith("http://");
    }

    @Override
    public String toString() {
        return name + "=" + location;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof NTxRepository)) return false;
        NTxRepository that = (NTxRepository) o;
        return name.equals(that.name) && location.equals(that.location);
    }

    @Override
    public int hashCode() {
        return Objects.hash(name, location);
    }

    private static String strip(String s) {
        return s == null ? null : s.trim();
    }
}
