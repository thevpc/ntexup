package net.thevpc.ntexup.api.engine;

import java.util.Objects;

/**
 * Identifier of a rendered theme.
 * <p>
 * The canonical shape is {@code name#version}:
 * <ul>
 *     <li>{@code name} is the theme name,</li>
 *     <li>{@code version} is the theme version, optional when a repository has a single version.</li>
 * </ul>
 * Layouts are a {@code new} project concern, not a rendering concern. A legacy
 * {@code name:layout#version} value is accepted and its layout part is ignored.
 * <p>
 * A repository alias may be prefixed with {@code @alias/}, for example
 * {@code @themes/classic#1.0}. The alias is not part of the id proper; it only
 * constrains the repository search for that declaration.
 */
public final class NTxThemeId {
    private final String repository;
    private final String name;
    private final String version;

    public NTxThemeId(String repository, String name, String version) {
        String n = strip(name);
        if (n == null || n.isEmpty()) {
            throw new IllegalArgumentException("missing theme name");
        }
        this.repository = blankToNull(strip(repository));
        this.name = n;
        this.version = blankToNull(stripVersion(version));
    }

    /**
     * @deprecated layouts are not part of a rendered theme id; the layout is ignored.
     */
    @Deprecated
    public NTxThemeId(String repository, String name, String layout, String version) {
        this(repository, name, version);
    }

    public static NTxThemeId of(String name, String version) {
        return new NTxThemeId(null, name, version);
    }

    /**
     * @deprecated layouts are not part of a rendered theme id; the layout is ignored.
     */
    @Deprecated
    public static NTxThemeId of(String name, String layout, String version) {
        return new NTxThemeId(null, name, version);
    }

    /**
     * @deprecated layouts are not part of a rendered theme id; the layout is ignored.
     */
    @Deprecated
    public static NTxThemeId of(String repository, String name, String layout, String version) {
        return new NTxThemeId(repository, name, version);
    }

    /**
     * Parses {@code name}, {@code name#version},
     * {@code @repository/name#version}. The legacy {@code name:layout#version}
     * form is accepted; the layout part is ignored.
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
                throw new IllegalArgumentException("invalid theme id '" + value + "': expected @repository/name#version");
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
        // legacy name:layout: keep the name, ignore the layout
        int colon = s.indexOf(':');
        if (colon >= 0) {
            s = s.substring(0, colon);
        }
        return new NTxThemeId(repository, s, version);
    }

    public String repository() {
        return repository;
    }

    public String name() {
        return name;
    }

    public String version() {
        return version;
    }

    public NTxThemeId withRepository(String repository) {
        return new NTxThemeId(repository, name, version);
    }

    public NTxThemeId withVersion(String version) {
        return new NTxThemeId(repository, name, version);
    }

    /**
     * The id without the repository alias: {@code name#version}.
     */
    public String toShortString() {
        return version == null ? name : name + "#" + version;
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
                && Objects.equals(version, that.version);
    }

    @Override
    public int hashCode() {
        return Objects.hash(repository, name, version);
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
