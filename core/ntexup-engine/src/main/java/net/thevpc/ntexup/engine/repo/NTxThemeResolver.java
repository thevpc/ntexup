package net.thevpc.ntexup.engine.repo;

import net.thevpc.ntexup.api.engine.NTxRepository;
import net.thevpc.ntexup.api.engine.NTxThemeId;
import net.thevpc.ntexup.api.log.NTxLogger;
import net.thevpc.ntexup.engine.eval.NTxGitHelper;
import net.thevpc.nuts.artifact.NVersion;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.text.NMsg;

import java.util.ArrayList;
import java.util.List;

/**
 * Resolves a {@link NTxThemeId} through an ordered list of {@link NTxRepository}.
 * <p>
 * A repository is expected to use the ntexup-templates layout:
 * {@code <repository>/<name>/v<version>/theme}. A repository pointing directly
 * at a theme folder is also accepted ({@code <repository>/theme}).
 * The first repository that contains the theme wins, so ordering is the
 * resolution priority.
 */
public class NTxThemeResolver {
    public static class Resolution {
        private final NTxThemeId id;
        private final NTxRepository repository;
        private final NPath path;

        public Resolution(NTxThemeId id, NTxRepository repository, NPath path) {
            this.id = id;
            this.repository = repository;
            this.path = path;
        }

        public NTxThemeId id() {
            return id;
        }

        public NTxRepository repository() {
            return repository;
        }

        public NPath path() {
            return path;
        }
    }

    private final List<NTxRepository> repositories;
    private final NPath baseDir;
    private final NTxLogger log;

    public NTxThemeResolver(List<NTxRepository> repositories, NPath baseDir, NTxLogger log) {
        this.repositories = repositories == null || repositories.isEmpty()
                ? List.of(NTxRepository.defaultRepository())
                : new ArrayList<>(repositories);
        this.baseDir = baseDir;
        this.log = log;
    }

    public List<NTxRepository> repositories() {
        return repositories;
    }

    /**
     * Resolves the theme or returns {@code null} when no repository contains it.
     */
    public Resolution resolve(NTxThemeId id) {
        List<String> attempted = new ArrayList<>();
        if (id.repository() != null) {
            NTxRepository repo = findRepository(id.repository());
            if (repo == null) {
                if (log != null) {
                    log.log(NMsg.ofC("unknown theme repository '%s' for %s", id.repository(), id).asError());
                }
                return null;
            }
            Resolution r = resolveIn(repo, id, attempted);
            if (r == null && log != null) {
                log.log(NMsg.ofC("theme %s not found in repository '%s'. searched: %s",
                        id, repo.name(), String.join(", ", attempted)).asError());
            }
            return r;
        }
        for (NTxRepository repo : repositories) {
            Resolution r = resolveIn(repo, id, attempted);
            if (r != null) {
                return r;
            }
        }
        if (log != null) {
            log.log(NMsg.ofC("theme %s not found. searched: %s", id, String.join(", ", attempted)).asError());
        }
        return null;
    }

    public NTxRepository findRepository(String name) {
        for (NTxRepository repo : repositories) {
            if (repo.name().equalsIgnoreCase(name)) {
                return repo;
            }
        }
        if (NTxRepository.DEFAULT_NAME.equalsIgnoreCase(name)) {
            return NTxRepository.defaultRepository();
        }
        return null;
    }

    public NPath resolveRepositoryRoot(NTxRepository repo) {
        String location = repo.location();
        if (NTxGitHelper.isGithubFolder(location)) {
            return NTxGitHelper.resolveGithubPath(location, log);
        }
        if (location.startsWith("http://") || location.startsWith("https://")) {
            return NPath.of(location);
        }
        if (location.equals("~") || location.startsWith("~/") || location.startsWith("~\\")) {
            String rest = location.length() <= 1 ? "" : location.substring(2);
            return NPath.ofUserHome().resolve(rest);
        }
        NPath p = NPath.of(location);
        if (!p.isAbsolute() && baseDir != null) {
            p = baseDir.resolve(location);
        }
        return p;
    }

    private Resolution resolveIn(NTxRepository repo, NTxThemeId id, List<String> attempted) {
        NPath root;
        try {
            root = resolveRepositoryRoot(repo);
        } catch (RuntimeException ex) {
            attempted.add(repo.name() + ":" + repo.location() + " (" + ex.getMessage() + ")");
            return null;
        }
        if (root == null || !root.isDirectory()) {
            attempted.add(repo.name() + ":" + root);
            return null;
        }
        NPath direct = root.resolve("theme");
        if (direct.isDirectory()) {
            // the repository itself is a theme folder: accept it when it is the
            // requested theme, or when it does not look like a multi-theme root
            boolean looksLikeOneTheme = root.name().equalsIgnoreCase(id.name())
                    || root.list().stream().noneMatch(NPath::isDirectory);
            if (looksLikeOneTheme) {
                return new Resolution(id, repo, direct);
            }
        }
        List<NPath> candidates = themeCandidates(root, id);
        for (NPath candidate : candidates) {
            if (candidate.isDirectory()) {
                return new Resolution(id, repo, candidate);
            }
            attempted.add(repo.name() + ":" + candidate);
        }
        return null;
    }

    private String stripVersionPrefix(String name) {
        return (name != null && (name.startsWith("v") || name.startsWith("V")) && name.length() > 1)
                ? name.substring(1)
                : name;
    }

    private List<NPath> themeCandidates(NPath root, NTxThemeId id) {
        List<NPath> candidates = new ArrayList<>();
        NPath nameFolder = root.resolve(id.name());
        if (id.version() != null) {
            String version = id.version();
            candidates.add(nameFolder.resolve("v" + version).resolve("theme"));
            candidates.add(nameFolder.resolve(version).resolve("theme"));
        } else if (nameFolder.isDirectory()) {
            List<NPath> versions = new ArrayList<>(nameFolder.list().stream()
                    .filter(NPath::isDirectory)
                    .toList());
            versions.sort((a, b) -> {
                try {
                    return NVersion.of(stripVersionPrefix(a.name()))
                            .compareTo(NVersion.of(stripVersionPrefix(b.name())));
                } catch (RuntimeException ex) {
                    return a.name().compareTo(b.name());
                }
            });
            java.util.Collections.reverse(versions);
            for (NPath versionFolder : versions) {
                candidates.add(versionFolder.resolve("theme"));
            }
        }
        candidates.add(nameFolder.resolve("theme"));
        return candidates;
    }
}
