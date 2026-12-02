package net.thevpc.ntexup.api.engine;

import java.util.Objects;

/**
 * Identifier of a theme.
 * <p>
 * The canonical NId-like shape is {@code name:layout#version} where:
 * <ul>
 *     <li>{@code name} is the theme name (NId groupId),</li>
 *     <li>{@code layout} is the starter layout (NId artifactId), optional for rendering,</li>
 *     <li>{@code version} is the theme version, optional when a repository has a single version.</li>
 * </ul>
 * Because a theme can be rendered without a layout, {@code name#version} is
 * accepted as a theme shorthand and means "name + version, layout absent".
 * Note that this is theme-specific: a raw Nuts {@code NId} parses
 * {@code name#version} as {@code artifactId#version} with a missing groupId.
 * For strict NId semantics with an absent layout use {@code name:#version}
 * (empty artifactId); for a full id use {@code name:layout#version}.
 * <p>
 * A repository alias may be prefixed with {@code @alias/}, for example
 * {@code @local/classic:medium#1.0}. The alias is not part of the NId proper;
 * it only constrains the repository search for that declaration.
 */
public final class NTxThemeId {
    private final String repository;
    private final String name;
    private final String layout;
    private final String version;

    public NTxThemeId(String repository, String name, String layout, String version) {
        String n = strip(name);
        if (n == null || n.isEmpty()) {
            throw new IllegalArgumentException("missing theme name");
        }
        this.repository = blankToNull(strip(repository));
        this.name = n;
        this.layout = blankToNull(strip(layout));
        this.version = blankToNull(stripVersion(version));
    }

    public static NTxThemeId of(String name, String layout, String version) {
        return new NTxThemeId(null, name, layout, version);
    }

    public static NTxThemeId of(String repository, String name, String layout, String version) {
        return new NTxThemeId(repository, name, layout, version);
    }

    /**
     * Parses {@code name}, {@code name:layout}, {@code name:layout#version} or
     * {@code @repository/name:layout#version}.
     */
    public static NTxThemeId parse(String value) {
        String s = value == null ? "" : value.trim();
        if (s.isEmpty()) {
            throw new IllegalArgumentException("empty theme id");
        }
        String repository = null;
        if (s.startsWith("@")) {
            int slash = s.indexOf('/');
            if (slash <= 1) {
                throw new IllegalArgumentException("invalid theme id '" + value + "': expected @repository/name:layout#version");
            }
            repository = s.substring(1, slash);
            s = s.substring(slash + 1);
        }
        String version = null;
        int hash = s.indexOf('#');
        if (hash >= 0) {
            version = s.substring(hash + 1);
            s = s.substring(0, hash);
        }
        String layout = null;
        int colon = s.indexOf(':');
        if (colon >= 0) {
            layout = s.substring(colon + 1);
            s = s.substring(0, colon);
        }
        return new NTxThemeId(repository, s, layout, version);
    }

    public String repository() {
        return repository;
    }

    public String name() {
        return name;
    }

    public String layout() {
        return layout;
    }

    public String version() {
        return version;
    }

    public NTxThemeId withRepository(String repository) {
        return new NTxThemeId(repository, name, layout, version);
    }

    public NTxThemeId withLayout(String layout) {
        return new NTxThemeId(repository, name, layout, version);
    }

    public NTxThemeId withVersion(String version) {
        return new NTxThemeId(repository, name, layout, version);
    }

    /**
     * The NId-like part without the repository alias.
     */
    public String toShortString() {
        StringBuilder sb = new StringBuilder(name);
        if (layout != null) {
            sb.append(':').append(layout);
        }
        if (version != null) {
            sb.append('#').append(version);
        }
        return sb.toString();
    }

    /**
     * The long form, repository alias included when present.
     */
    public String toLongString() {
        return repository == null ? toShortString() : "@" + repository + "/" + toShortString();
    }

    @Override
    public String toString() {
        return toLongString();
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (!(o instanceof NTxThemeId)) return false;
        NTxThemeId that = (NTxThemeId) o;
        return Objects.equals(repository, that.repository)
                && name.equals(that.name)
                && Objects.equals(layout, that.layout)
                && Objects.equals(version, that.version);
    }

    @Override
    public int hashCode() {
        return Objects.hash(repository, name, layout, version);
    }

    private static String strip(String s) {
        return s == null ? null : s.trim();
    }

    private static String stripVersion(String s) {
        String v = strip(s);
        if (v != null && (v.startsWith("v") || v.startsWith("V")) && v.length() > 1) {
            return v.substring(1);
        }
        return v;
    }

    private static String blankToNull(String s) {
        return s == null || s.isEmpty() ? null : s;
    }
}
