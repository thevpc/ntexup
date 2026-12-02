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
     * Parses a plain entry of a {@code theme-repositories(...)} declaration.
     * <ul>
     *     <li>{@code default} → the official GitHub repository</li>
     *     <li>any other value → a location whose name is derived from the location</li>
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
        String name = deriveName(s);
        if (name == null || name.isEmpty() || ".".equals(name) || "..".equals(name)) {
            name = "repo-" + index;
        }
        return new NTxRepository(name, s);
    }

    /**
     * Derives a readable repository name from its location:
     * {@code github://thevpc/ntexup-templates} → {@code ntexup-templates},
     * {@code /data/themes} → {@code themes}.
     */
    public static String deriveName(String location) {
        String s = strip(location);
        if (s == null || s.isEmpty()) {
            return null;
        }
        if (DEFAULT_NAME.equalsIgnoreCase(s)) {
            return DEFAULT_NAME;
        }
        if (s.startsWith("github://")) {
            String rest = s.substring("github://".length());
            String[] parts = rest.split("/");
            return parts.length >= 2 ? stripGit(parts[1]) : stripGit(parts[0]);
        }
        if (s.startsWith("git@")) {
            int colon = s.indexOf(':');
            String rest = colon >= 0 ? s.substring(colon + 1) : s;
            String[] parts = rest.split("/");
            return stripGit(parts.length >= 2 ? parts[1] : parts[0]);
        }
        if (s.startsWith("http://") || s.startsWith("https://")) {
            String rest = s.replaceFirst("^https?://", "");
            String[] parts = rest.split("/");
            String last = parts.length >= 1 ? parts[parts.length - 1] : rest;
            return stripGit(last);
        }
        String p = s.replace('\\', '/');
        while (p.endsWith("/")) {
            p = p.substring(0, p.length() - 1);
        }
        int slash = p.lastIndexOf('/');
        String name = slash >= 0 ? p.substring(slash + 1) : p;
        return stripGit(name);
    }

    private static String stripGit(String name) {
        return name != null && name.endsWith(".git")
                ? name.substring(0, name.length() - 4)
                : name;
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
