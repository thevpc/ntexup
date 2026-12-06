package net.thevpc.ntexup.engine.repo;

import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.engine.NTxCompiledPage;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.engine.NTxRepository;
import net.thevpc.ntexup.api.engine.NTxThemeId;
import net.thevpc.ntexup.api.renderer.NTxNodeRendererConfig;
import net.thevpc.ntexup.api.source.NTxSource;
import net.thevpc.ntexup.engine.impl.NTxCompiledDocumentImpl;
import net.thevpc.ntexup.engine.log.SilentNTxLogger;
import net.thevpc.nuts.io.NDigest;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.text.NMsg;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Diagnostics and fixes for the portability of a deck: every resource it uses
 * must live inside the project folder so the folder can be copied, zipped or
 * shared as-is.
 */
public class NTxPortabilityTool {
    public static final String DEFAULT_ASSETS_FOLDER = "assets";
    public static final String DEFAULT_THEMES_FOLDER = "themes";
    public static final String DEFAULT_IMPORTS_FOLDER = "imports";

    /**
     * How far normalization goes. {@link #BUNDLE} keeps themes that come from a
     * versioned remote repository (they are expected to be stable and are not
     * copied) and vendors everything else; {@link #NORMALIZED} vendors themes too.
     */
    public enum Mode {
        BUNDLE,
        NORMALIZED
    }

    private int lastErrorCount;
    /** when true, compute what would change but write nothing ({@code nuts --dry}) */
    private boolean dry;

    public static class Issue {
        private final String source;
        private final String reference;
        private final String resolved;
        private final String message;
        private final boolean error;

        public Issue(String source, String reference, String resolved, String message, boolean error) {
            this.source = source;
            this.reference = reference;
            this.resolved = resolved;
            this.message = message;
            this.error = error;
        }

        public String source() {
            return source;
        }

        public String reference() {
            return reference;
        }

        public String resolved() {
            return resolved;
        }

        public String message() {
            return message;
        }

        public boolean isError() {
            return error;
        }

        @Override
        public String toString() {
            return (error ? "error" : "warning") + " [" + source + "] " + message
                    + (reference == null ? "" : " : " + reference);
        }
    }

    public static class CheckResult {
        private final List<Issue> issues = new ArrayList<>();

        public List<Issue> issues() {
            return issues;
        }

        public boolean hasErrors() {
            return issues.stream().anyMatch(Issue::isError);
        }

        public boolean isPortable() {
            return !hasErrors();
        }

        public void add(Issue issue) {
            issues.add(issue);
        }
    }

    public static class NormalizeResult {
        private final List<String> copied = new ArrayList<>();
        private final List<String> rewritten = new ArrayList<>();
        private final List<Issue> warnings = new ArrayList<>();
        private NPath output;

        public List<String> copied() {
            return copied;
        }

        public List<String> rewritten() {
            return rewritten;
        }

        public List<Issue> warnings() {
            return warnings;
        }

        public NPath output() {
            return output;
        }

        public boolean hasErrors() {
            return warnings.stream().anyMatch(Issue::isError);
        }
    }

    /**
     * Checks the document rendered from {@code path}. Pages are rendered at low
     * resolution so render-time resources (images, ...) are resolved too.
     */
    public CheckResult check(NTxEngine engine, NPath path) {
        CheckResult result = new CheckResult();
        NTxCompiledDocumentImpl doc = loadAndRender(engine, path);
        if (doc == null) {
            result.add(new Issue(String.valueOf(path), null, null, "document could not be loaded", true));
            return result;
        }
        if (lastErrorCount > 0) {
            result.add(new Issue(String.valueOf(path), null, null,
                    "document has " + lastErrorCount + " compile/render error(s); run 'ntexup check' for details", true));
        }
        NPath projectRoot = projectRoot(path);
        scan(engine, doc, projectRoot, result);
        return result;
    }

    /**
     * Normalizes a document in place ({@code output == null}) or into a new folder.
     * The returned output is the folder that now holds the portable copy.
     */
    public NormalizeResult normalize(NTxEngine engine, NPath path, NPath output) {
        return normalize(engine, path, output, Mode.NORMALIZED, false);
    }

    public NormalizeResult normalize(NTxEngine engine, NPath path, NPath output, Mode mode, boolean dry) {
        this.dry = dry;
        NormalizeResult result = new NormalizeResult();
        NTxCompiledDocumentImpl doc = loadAndRender(engine, path);
        if (doc == null) {
            result.warnings().add(new Issue(String.valueOf(path), null, null, "document could not be loaded", true));
            return result;
        }
        if (lastErrorCount > 0) {
            result.warnings().add(new Issue(String.valueOf(path), null, null,
                    "document has " + lastErrorCount + " compile/render error(s); normalization may be incomplete", false));
        }
        NPath projectRoot = projectRoot(path);
        NPath destRoot;
        NPath intendedOutput;
        if (output == null) {
            destRoot = projectRoot;
            intendedOutput = projectRoot;
        } else {
            if (output.normalize().toAbsolute().equals(projectRoot)
                    || projectRoot.startsWith(output.normalize().toAbsolute())) {
                throw new IllegalArgumentException(
                        "normalize output must not be the project folder or one of its parents: " + output);
            }
            if (output.exists() && output.isRegularFile()) {
                throw new IllegalArgumentException("normalize output is not a folder: " + output);
            }
            intendedOutput = output.normalize().toAbsolute();
            if (intendedOutput.equals(projectRoot) || intendedOutput.startsWith(projectRoot)) {
                // copying a folder into itself would recurse; the caller chose a path inside the project
                if (!intendedOutput.equals(projectRoot)) {
                    result.warnings().add(new Issue(String.valueOf(intendedOutput), null, null,
                            "output folder is inside the project; it will be skipped while copying", false));
                }
            }
            // a dry run analyses the source tree (relative paths are the same) but
            // writes neither the copy nor the rewritten files
            destRoot = dry ? projectRoot : intendedOutput;
            if (!dry) {
                copyProject(projectRoot, intendedOutput, intendedOutput);
            }
        }
        result.output = intendedOutput;

        NPath assetsRoot = destRoot.resolve(DEFAULT_ASSETS_FOLDER);
        NPath themesRoot = destRoot.resolve(DEFAULT_THEMES_FOLDER);
        NPath importsRoot = destRoot.resolve(DEFAULT_IMPORTS_FOLDER);
        String localRepositoryName = NTxRepository.deriveName("./" + DEFAULT_THEMES_FOLDER);

        // 1. Vendor themes under themes/, even when they already live inside the
        // project, so the rewritten id always resolves through the local repository.
        // BUNDLE keeps themes resolved from a versioned remote repository (expected
        // to stay stable) and vendors only local/unversioned ones.
        Map<String, NPath> vendoredThemeSources = new LinkedHashMap<>();
        Map<String, String> longThemeIds = new LinkedHashMap<>();
        Set<String> keptThemeSources = new LinkedHashSet<>();
        for (NTxCompiledDocumentImpl.ThemeUse use : doc.getUsedThemes()) {
            NPath themePath = use.themePath();
            if (themePath == null || !themePath.isDirectory() || use.themeId() == null) {
                continue;
            }
            if (mode == Mode.BUNDLE && keepsTheme(use)) {
                keptThemeSources.add(themePath.toString());
                continue;
            }
            String version = inferVersion(themePath, use.themeId());
            NPath target = themesRoot.resolve(use.themeId().name()).resolve("v" + version).resolve("theme");
            boolean alreadyThere = themePath.normalize().toAbsolute().equals(target.normalize().toAbsolute());
            boolean copiedWithProject = themePath.startsWith(projectRoot)
                    && themePath.stripParent(projectRoot).orNull() != null
                    && themePath.stripParent(projectRoot).orNull()
                    .equals(target.stripParent(destRoot).orNull());
            if (!alreadyThere && !copiedWithProject) {
                if (!target.exists()) {
                    if (!dry) {
                        copyTree(themePath, target);
                    }
                    result.copied().add(themePath + " -> " + target);
                    if (mode == Mode.BUNDLE) {
                        result.warnings().add(new Issue(String.valueOf(themePath), use.declaredId(), target.toString(),
                                "bundle: local/unversioned theme copied into ./" + DEFAULT_THEMES_FOLDER, false));
                    }
                } else {
                    result.warnings().add(new Issue(String.valueOf(themePath), use.declaredId(), target.toString(),
                            "a theme with the same name/version already exists; keeping it", false));
                }
            }
            // keep the version-level theme metadata (layout recommendation) too
            NPath versionFolder = themePath.parent();
            if (versionFolder != null && target.parent() != null) {
                NPath metaSource = versionFolder.resolve("ntexup-theme.tson");
                NPath metaTarget = target.parent().resolve("ntexup-theme.tson");
                if (metaSource.isRegularFile() && !metaTarget.exists()) {
                    if (!dry) {
                        metaTarget.mkParentDirs();
                        metaSource.copyTo(metaTarget);
                    }
                }
            }
            vendoredThemeSources.put(themePath.toString(), target);
            longThemeIds.put(themePath.toString(), "@" + localRepositoryName + "/" + use.themeId().name()
                    + "#" + version);
        }

        // 2. Rewrite imports to their long NIds.
        for (NTxCompiledDocumentImpl.ImportUse use : doc.getUsedImports()) {
            if (use.declaredId() == null || use.resolvedId() == null
                    || use.declaredId().equals(use.resolvedId())) {
                continue;
            }
            NPath sourceFile = mapSource(use.source(), projectRoot, destRoot, vendoredThemeSources);
            if (sourceFile == null) {
                continue;
            }
            if (rewriteImport(sourceFile, use.declaredId(), use.resolvedId())) {
                result.rewritten().add(sourceFile + " : import " + use.declaredId() + " -> " + use.resolvedId());
            } else {
                result.warnings().add(new Issue(sourceFile.toString(), use.declaredId(), use.resolvedId(),
                        "import declaration could not be rewritten (computed id?)", false));
            }
        }

        // 3. Rewrite theme declarations to long ids (and remember which files changed).
        for (NTxCompiledDocumentImpl.ThemeUse use : doc.getUsedThemes()) {
            String longId = longThemeIds.get(use.themePath() == null ? "" : use.themePath().toString());
            if (longId == null || use.declaredId() == null || use.declaredId().equals(longId)) {
                continue;
            }
            NPath sourceFile = mapSource(use.source(), projectRoot, destRoot, vendoredThemeSources);
            if (sourceFile == null) {
                continue;
            }
            if (rewriteThemeDeclaration(sourceFile, use.declaredId(), longId)) {
                result.rewritten().add(sourceFile + " : theme " + use.declaredId() + " -> " + longId);
            } else {
                result.warnings().add(new Issue(sourceFile.toString(), use.declaredId(), longId,
                        "theme declaration could not be rewritten (computed id?)", false));
            }
        }

        // 4. Add/refresh the local repository so the rewritten long ids resolve.
        NPath repoSource = mapSource(doc.getRepositoriesSource(), projectRoot, destRoot, vendoredThemeSources);
        if (repoSource == null) {
            repoSource = defaultMainFile(doc, destRoot, projectRoot);
        }
        if (!longThemeIds.isEmpty() && repoSource != null && repoSource.isRegularFile()
                && ensureLocalRepositoryInAllCalls(repoSource, "./" + DEFAULT_THEMES_FOLDER)) {
            result.rewritten().add(repoSource + " : theme-repositories added \"./" + DEFAULT_THEMES_FOLDER + "\"");
        }
        NPath mainFile = defaultMainFile(doc, destRoot, projectRoot);
        if (!longThemeIds.isEmpty() && mainFile != null && mainFile.isRegularFile()
                && localRepositoryAtTop(mainFile, "./" + DEFAULT_THEMES_FOLDER)) {
            result.rewritten().add(mainFile + " : theme-repositories inserted before content");
        }

        // 5. Copy external resources and includes, then rewrite their references.
        // Includes go first so folders are relocated before the assets they contain
        // are considered (their relative paths then stay valid inside the copy).
        List<NTxCompiledDocumentImpl.ResourceRef> refs = new ArrayList<>(doc.getResourceRefs());
        refs.sort(Comparator.comparingInt(r -> isIncludeRef(r) ? 0 : 1));
        for (NTxCompiledDocumentImpl.ResourceRef ref : refs) {
            NPath resolved = ref.resolvedPath();
            String raw = ref.rawPath();
            if (resolved == null || raw == null) {
                continue;
            }
            if (insideAny(resolved, keptThemeSources)) {
                // the file belongs to a versioned theme that stays external
                continue;
            }
            if (mode == Mode.BUNDLE && isThemeDirectory(resolved)
                    && !insideAny(resolved, vendoredThemeSources.keySet())) {
                if (isRemoteReference(raw)) {
                    keptThemeSources.add(resolved.toString());
                    continue;
                }
                if (vendorThemeDirectory(ref, resolved, raw, projectRoot, destRoot, themesRoot,
                        vendoredThemeSources, result)) {
                    continue;
                }
            }
            boolean absoluteRef = isAbsoluteReference(raw);
            if (resolved.startsWith(projectRoot) && !absoluteRef) {
                if (raw.contains("..")) {
                    // canonicalize a relative path that leaves and re-enters the project
                    NPath destResolved = mapToDest(resolved, projectRoot, destRoot);
                    NPath effectiveSource = mapSource(ref.source(), projectRoot, destRoot, vendoredThemeSources);
                    if (destResolved != null && effectiveSource != null && effectiveSource.parent() != null) {
                        String newRef = relativePath(effectiveSource.parent(), destResolved);
                        if (rewriteLiteral(effectiveSource, raw, newRef)) {
                            result.rewritten().add(effectiveSource + " : " + raw + " -> " + newRef);
                        }
                    }
                }
                continue;
            }
            boolean include = resolved.isDirectory() || looksLikeInclude(raw);
            // assets that travel with a vendored theme/include are already inside
            // its target; include references still need their literal rewritten
            if (!include && insideAny(resolved, vendoredThemeSources.keySet())) {
                if (absoluteRef) {
                    NPath destResolved = mapPath(resolved, projectRoot, destRoot, vendoredThemeSources);
                    NPath effectiveSource = mapSource(ref.source(), projectRoot, destRoot, vendoredThemeSources);
                    if (destResolved != null && effectiveSource != null) {
                        String newRef = relativePath(effectiveSource.parent(), destResolved);
                        if (rewriteLiteral(effectiveSource, raw, newRef)) {
                            result.rewritten().add(effectiveSource + " : " + raw + " -> " + newRef);
                        }
                    }
                }
                continue;
            }
            if (include && insideAny(resolved, vendoredThemeSources.keySet())) {
                NPath destResolved = mapPath(resolved, projectRoot, destRoot, vendoredThemeSources);
                NPath effectiveSource = mapSource(ref.source(), projectRoot, destRoot, vendoredThemeSources);
                if (destResolved != null && effectiveSource != null) {
                    String newRef = relativePath(effectiveSource.parent(), destResolved);
                    if (rewriteLiteral(effectiveSource, raw, newRef)) {
                        result.rewritten().add(effectiveSource + " : " + raw + " -> " + newRef);
                    }
                }
                continue;
            }
            NPath effectiveSource = mapSource(ref.source(), projectRoot, destRoot, vendoredThemeSources);
            if (effectiveSource == null) {
                result.warnings().add(new Issue(String.valueOf(ref.source() == null ? null : ref.source().path().orNull()),
                        raw, resolved.toString(), "cannot rewrite a reference declared outside the project", false));
                continue;
            }
            if (!effectiveSource.isRegularFile()) {
                continue;
            }
            if (absoluteRef && resolved.startsWith(projectRoot)) {
                // already inside the project, but still machine-specific: only rewrite it
                NPath destResolved = mapToDest(resolved, projectRoot, destRoot);
                if (destResolved != null) {
                    String newRef = relativePath(effectiveSource.parent(), destResolved);
                    if (rewriteLiteral(effectiveSource, raw, newRef)) {
                        result.rewritten().add(effectiveSource + " : " + raw + " -> " + newRef);
                    } else {
                        result.warnings().add(new Issue(effectiveSource.toString(), raw, resolved.toString(),
                                "absolute reference could not be rewritten (computed path?)", false));
                    }
                }
                continue;
            }
            if (looksLikeGlob(raw)) {
                result.warnings().add(new Issue(effectiveSource.toString(), raw, resolved.toString(),
                        "glob include outside the project cannot be normalized automatically", false));
                continue;
            }
            NPath copySource;
            NPath copyTarget;
            NPath newTarget;
            NPath mappingSource = null;
            NPath mappingTarget = null;
            if (include && !resolved.isDirectory()) {
                // a single included file keeps its folder, so relative sibling
                // resources it uses remain resolvable in the copy
                NPath parent = resolved.parent();
                if (parent != null) {
                    copySource = parent;
                    copyTarget = uniqueChild(importsRoot, parent.name(), parent);
                    newTarget = copyTarget.resolve(resolved.name());
                    mappingSource = parent;
                    mappingTarget = copyTarget;
                } else {
                    copySource = resolved;
                    copyTarget = uniqueChild(importsRoot, resolved.name(), resolved);
                    newTarget = copyTarget;
                }
            } else {
                copySource = resolved;
                copyTarget = include
                        ? uniqueChild(importsRoot, resolved.name(), resolved)
                        : uniqueChild(assetsRoot, resolved.name(), resolved);
                newTarget = copyTarget;
                if (include) {
                    mappingSource = resolved;
                    mappingTarget = copyTarget;
                }
            }
            if (!copyTarget.exists()) {
                if (copySource.isDirectory()) {
                    if (!dry) {
                        copyTree(copySource, copyTarget);
                    }
                } else if (copySource.isRegularFile()) {
                    if (!dry) {
                        copyTarget.mkParentDirs();
                        copySource.copyTo(copyTarget);
                    }
                } else {
                    result.warnings().add(new Issue(effectiveSource.toString(), raw, resolved.toString(),
                            "resource does not exist", false));
                    continue;
                }
                result.copied().add(copySource + " -> " + copyTarget);
            }
            if (mappingSource != null) {
                // remember the relocated include/theme so references declared
                // inside it can be rewritten in the copied file
                vendoredThemeSources.put(mappingSource.toString(), mappingTarget);
            }
            String newRef = relativePath(effectiveSource.parent(), newTarget);
            if (rewriteLiteral(effectiveSource, raw, newRef)) {
                result.rewritten().add(effectiveSource + " : " + raw + " -> " + newRef);
            } else {
                result.warnings().add(new Issue(effectiveSource.toString(), raw, resolved.toString(),
                        "reference copied but its literal could not be located (computed path?)", false));
            }
        }
        return result;
    }

    private NTxCompiledDocumentImpl loadAndRender(NTxEngine engine, NPath path) {
        SilentNTxLogger silent = new SilentNTxLogger();
        engine.addLog(silent);
        try {
            NTxCompiledDocument doc = engine.loadDocument(path);
            if (!(doc instanceof NTxCompiledDocumentImpl)) {
                return null;
            }
            NTxCompiledDocumentImpl impl = (NTxCompiledDocumentImpl) doc;
            // walking pages forces lazy compilation; rendering resolves images too
            List<NTxCompiledPage> pages = doc.pages();
            for (NTxCompiledPage page : pages) {
                try {
                    engine.renderImageBytes(page, new NTxNodeRendererConfig(320, 240).withAnimate(false).withPrint(true));
                } catch (RuntimeException ex) {
                    engine.log().log(NMsg.ofC("unable to render page while checking portability : %s", ex).asSevere());
                }
            }
            return impl;
        } catch (RuntimeException ex) {
            engine.log().log(NMsg.ofC("unable to load document %s : %s", path, ex).asWarning());
            return null;
        } finally {
            engine.removeLog(silent);
            lastErrorCount = silent.getErrorCount();
        }
    }

    private void scan(NTxEngine engine, NTxCompiledDocumentImpl doc, NPath projectRoot, CheckResult result) {
        for (NTxCompiledDocumentImpl.ResourceRef ref : doc.getResourceRefs()) {
            NPath resolved = ref.resolvedPath();
            String raw = ref.rawPath();
            if (raw == null) {
                continue;
            }
            String source = ref.source() == null ? null : ref.source().path().map(Object::toString).orElse(null);
            if (looksLikeGlob(raw)) {
                if (isRemoteReference(raw)) {
                    result.add(new Issue(source, raw, resolved == null ? null : resolved.toString(), "remote reference", true));
                    continue;
                }
                if (isAbsoluteReference(raw)) {
                    result.add(new Issue(source, raw, resolved == null ? null : resolved.toString(), "absolute path", true));
                    continue;
                }
                List<NPath> matched = resolved == null ? List.of() : resolved.walkGlob().toList();
                if (matched.isEmpty()) {
                    result.add(new Issue(source, raw, null, "missing resource", true));
                } else {
                    for (NPath p : matched) {
                        if (!p.startsWith(projectRoot)) {
                            result.add(new Issue(source, raw, p.toString(), "outside the project", true));
                            break;
                        }
                    }
                }
                continue;
            }
            if (resolved == null || !resolved.exists()) {
                result.add(new Issue(source, raw, null, "missing resource", true));
                continue;
            }
            if (isRemoteReference(raw)) {
                result.add(new Issue(source, raw, resolved.toString(), "remote reference", true));
            } else if (isAbsoluteReference(raw)) {
                result.add(new Issue(source, raw, resolved.toString(), "absolute path", true));
            } else if (!resolved.startsWith(projectRoot)) {
                result.add(new Issue(source, raw, resolved.toString(), "outside the project", true));
            }
        }
        for (NTxCompiledDocumentImpl.ThemeUse use : doc.getUsedThemes()) {
            String source = use.source() == null ? null : use.source().path().map(Object::toString).orElse(null);
            NPath themePath = use.themePath();
            boolean remoteRepo = use.repositoryLocation() != null
                    && (use.repositoryLocation().startsWith("github://")
                    || use.repositoryLocation().startsWith("git@")
                    || use.repositoryLocation().startsWith("http://")
                    || use.repositoryLocation().startsWith("https://"));
            boolean absoluteRepo = use.repositoryLocation() != null
                    && !isRemoteReference(use.repositoryLocation())
                    && isAbsoluteReference(use.repositoryLocation());
            if (remoteRepo) {
                result.add(new Issue(source, use.declaredId(), themePath == null ? null : themePath.toString(),
                        "theme comes from a remote repository (" + use.repositoryName() + ")", true));
            } else if (absoluteRepo) {
                result.add(new Issue(source, use.declaredId(), themePath == null ? null : themePath.toString(),
                        "theme repository has an absolute path (" + use.repositoryName() + ")", true));
            } else if (themePath != null && !themePath.startsWith(projectRoot)) {
                result.add(new Issue(source, use.declaredId(), themePath.toString(),
                        "theme lives outside the project", true));
            }
            if (use.themeId() == null || use.themeId().version() == null) {
                result.add(new Issue(source, use.declaredId(), null,
                        "theme id is not fully qualified (name#version)", false));
            }
        }
        for (NTxCompiledDocumentImpl.ImportUse use : doc.getUsedImports()) {
            if (use.declaredId() != null && use.resolvedId() != null
                    && !use.declaredId().equals(use.resolvedId())) {
                String source = use.source() == null ? null : use.source().path().map(Object::toString).orElse(null);
                result.add(new Issue(source, use.declaredId(), use.resolvedId(),
                        "import is not a long NId", false));
            }
        }
    }

    private NPath projectRoot(NPath path) {
        NPath p = path.normalize().toAbsolute();
        return p.isDirectory() ? p : p.parent();
    }

    /**
     * A bundle keeps a theme only when it is fully versioned and resolved from a
     * remote repository : that is the only case where the declaration is expected
     * to resolve to the same theme later (a local or unversioned theme would not).
     */
    private boolean keepsTheme(NTxCompiledDocumentImpl.ThemeUse use) {
        if (use.themeId() == null || use.themeId().version() == null) {
            return false;
        }
        String repository = use.repositoryLocation();
        return repository != null && isRemoteReference(repository);
    }

    /** A theme folder is a directory named {@code theme} under a version folder. */
    private boolean isThemeDirectory(NPath path) {
        if (path == null || !path.isDirectory() || !"theme".equals(path.name())) {
            return false;
        }
        NPath versionFolder = path.parent();
        if (versionFolder == null) {
            return false;
        }
        String version = versionFolder.name();
        return (version != null && version.matches("v?\\d+(\\.\\d+)*"))
                || versionFolder.resolve("ntexup-theme.tson").isRegularFile();
    }

    /**
     * BUNDLE copies a local theme include into {@code themes/<name>/v<version>/theme}
     * and rewrites its literal (including the {@code $HOME}/{@code ~} spelling used
     * by {@code eitherPath} style includes).
     */
    private boolean vendorThemeDirectory(NTxCompiledDocumentImpl.ResourceRef ref, NPath resolved, String raw,
                                         NPath projectRoot, NPath destRoot, NPath themesRoot,
                                         Map<String, NPath> vendoredThemeSources, NormalizeResult result) {
        NPath versionFolder = resolved.parent();
        String version = themeVersionOf(resolved);
        String name = themeNameOf(resolved);
        NPath target = themesRoot.resolve(name).resolve("v" + version).resolve("theme");
        if (target.normalize().toAbsolute().equals(resolved.normalize().toAbsolute())) {
            // already the local theme of this project (a second in-place run)
            return true;
        }
        if (!target.exists()) {
            if (!dry) {
                copyTree(resolved, target);
            }
            result.copied().add(resolved + " -> " + target);
            result.warnings().add(new Issue(String.valueOf(resolved), raw, target.toString(),
                    "bundle: local theme copied into ./" + DEFAULT_THEMES_FOLDER, false));
        }
        if (versionFolder != null && target.parent() != null) {
            NPath metaSource = versionFolder.resolve("ntexup-theme.tson");
            NPath metaTarget = target.parent().resolve("ntexup-theme.tson");
            if (metaSource.isRegularFile() && !metaTarget.exists()) {
                if (!dry) {
                    metaTarget.mkParentDirs();
                    metaSource.copyTo(metaTarget);
                }
            }
        }
        vendoredThemeSources.put(resolved.toString(), target);
        NPath effectiveSource = mapSource(ref.source(), projectRoot, destRoot, vendoredThemeSources);
        if (effectiveSource == null) {
            result.warnings().add(new Issue(String.valueOf(resolved), raw, target.toString(),
                    "theme was copied but its declaration lives outside the project", false));
            return true;
        }
        String newRef = relativePath(effectiveSource.parent(), target);
        // prefer replacing the whole include argument: for include(eitherPath(...))
        // the computed expression is evaluated now and written back as one path
        if (rewriteIncludeExpression(effectiveSource, raw, newRef)) {
            result.rewritten().add(effectiveSource + " : include -> " + newRef);
        } else if (rewriteReferenceLiteral(effectiveSource, raw, newRef)) {
            result.rewritten().add(effectiveSource + " : " + raw + " -> " + newRef);
        } else {
            result.warnings().add(new Issue(effectiveSource.toString(), raw, target.toString(),
                    "theme copied but its declaration could not be rewritten (computed path?)", false));
        }
        return true;
    }

    private String themeVersionOf(NPath themePath) {
        NPath versionFolder = themePath.parent();
        if (versionFolder != null) {
            String n = versionFolder.name();
            if (n != null && n.matches("v?\\d+(\\.\\d+)*")) {
                return n.startsWith("v") ? n.substring(1) : n;
            }
        }
        return "1.0";
    }

    private String themeNameOf(NPath themePath) {
        NPath versionFolder = themePath.parent();
        if (versionFolder != null && versionFolder.parent() != null
                && !versionFolder.parent().name().isEmpty()) {
            return versionFolder.parent().name();
        }
        return themePath.name();
    }

    /**
     * Rewrites a path literal, also trying the {@code $HOME}, {@code ${HOME}} and
     * {@code ~} spellings used when the original declaration was written portably.
     */
    private boolean rewriteReferenceLiteral(NPath file, String raw, String newRef) {
        for (String variant : referenceVariants(raw)) {
            if (rewriteLiteral(file, variant, newRef)) {
                return true;
            }
        }
        return false;
    }

    private List<String> referenceVariants(String raw) {
        LinkedHashSet<String> variants = new LinkedHashSet<>();
        variants.add(raw);
        variants.add(raw.replace('\\', '/'));
        variants.add(raw.replace('/', '\\'));
        String home = System.getProperty("user.home");
        if (home != null && raw.startsWith(home)) {
            String rest = raw.substring(home.length());
            variants.add("$HOME" + rest);
            variants.add("${HOME}" + rest);
            variants.add("~" + rest);
        }
        variants.remove("");
        return new ArrayList<>(variants);
    }

    /**
     * Resolves a computed include at normalization time: when the source writes
     * {@code include(eitherPath("$HOME/...", "github://..."))} the engine gives us
     * the chosen folder, and the literal rewrite cannot match the expression. This
     * replaces the whole argument of the matching {@code include(...)} with the
     * resolved relative path.
     */
    private boolean rewriteIncludeExpression(NPath file, String raw, String newRef) {
        if (!file.isRegularFile()) {
            return false;
        }
        String text = file.readString(StandardCharsets.UTF_8);
        List<String> variants = referenceVariants(raw);
        Matcher m = Pattern.compile("include\\s*\\(").matcher(text);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        boolean changed = false;
        while (m.find()) {
            int open = m.end() - 1;
            int close = matchingParenthesis(text, open);
            if (close < 0) {
                break;
            }
            String body = text.substring(open + 1, close);
            boolean matches = false;
            for (String variant : variants) {
                if (body.contains("\"" + variant + "\"") || body.contains("'" + variant + "'")) {
                    matches = true;
                    break;
                }
            }
            if (!matches) {
                continue;
            }
            sb.append(text, last, open + 1);
            sb.append('"').append(newRef.replace("\\", "\\\\").replace("\"", "\\\"")).append('"');
            last = close;
            changed = true;
        }
        if (!changed) {
            return false;
        }
        sb.append(text.substring(last));
        if (!dry) {
            file.writeString(sb.toString(), StandardCharsets.UTF_8);
        }
        return true;
    }

    private boolean isIncludeRef(NTxCompiledDocumentImpl.ResourceRef ref) {
        if (ref == null) {
            return false;
        }
        NPath p = ref.resolvedPath();
        String raw = ref.rawPath();
        return p != null && (p.isDirectory() || looksLikeInclude(raw));
    }

    private boolean looksLikeInclude(String raw) {
        return raw.endsWith(".ntx") || raw.contains("**") || raw.contains("*");
    }

    private boolean looksLikeGlob(String raw) {
        return raw.contains("*");
    }

    private boolean isRemoteReference(String raw) {
        String s = raw.trim().toLowerCase();
        return s.startsWith("github://") || s.startsWith("git@")
                || s.startsWith("http://") || s.startsWith("https://");
    }

    private boolean isAbsoluteReference(String raw) {
        String s = raw.trim();
        if (s.isEmpty()) {
            return false;
        }
        if (s.startsWith("~") || s.startsWith("/") || s.startsWith("\\")) {
            return true;
        }
        return s.length() > 1 && Character.isLetter(s.charAt(0)) && s.charAt(1) == ':';
    }

    private NPath mapToDest(NPath path, NPath projectRoot, NPath destRoot) {
        if (path == null || !path.startsWith(projectRoot)) {
            return null;
        }
        String rel = path.stripParent(projectRoot).orNull();
        return rel == null ? destRoot : destRoot.resolve(rel);
    }

    private boolean insideAny(NPath path, Collection<String> roots) {
        for (String root : roots) {
            if (path.startsWith(NPath.of(root))) {
                return true;
            }
        }
        return false;
    }

    private NPath mapSource(NTxSource source, NPath projectRoot, NPath destRoot, Map<String, NPath> vendoredThemes) {
        if (source == null) {
            return null;
        }
        return mapPath(source.path().orNull(), projectRoot, destRoot, vendoredThemes);
    }

    private NPath mapPath(NPath p, NPath projectRoot, NPath destRoot, Map<String, NPath> vendoredThemes) {
        if (p == null) {
            return null;
        }
        for (Map.Entry<String, NPath> e : vendoredThemes.entrySet()) {
            NPath oldRoot = NPath.of(e.getKey());
            if (p.startsWith(oldRoot)) {
                String rel = p.stripParent(oldRoot).orNull();
                return rel == null ? e.getValue() : e.getValue().resolve(rel);
            }
        }
        if (p.startsWith(projectRoot)) {
            String rel = p.stripParent(projectRoot).orNull();
            if (rel == null) {
                return destRoot;
            }
            return destRoot.resolve(rel);
        }
        return null;
    }

    private NPath defaultMainFile(NTxCompiledDocumentImpl doc, NPath destRoot, NPath projectRoot) {
        NTxSource source = doc.source();
        NPath p = source == null ? null : source.path().orNull();
        if (p != null && p.isRegularFile() && p.startsWith(projectRoot)) {
            String rel = p.stripParent(projectRoot).orNull();
            return rel == null ? destRoot : destRoot.resolve(rel);
        }
        NPath main = destRoot.resolve("main.ntx");
        if (main.isRegularFile()) {
            return main;
        }
        // a folder without main.ntx is compiled in sorted order, so the first
        // .ntx file is the effective document head
        List<NPath> files = new ArrayList<>();
        if (destRoot.isDirectory()) {
            for (NPath child : destRoot.list()) {
                if (child.isRegularFile() && child.name().endsWith(".ntx")) {
                    files.add(child);
                }
            }
        }
        files.sort(Comparator.comparing(NPath::name));
        return files.isEmpty() ? null : files.get(0);
    }

    private void copyProject(NPath from, NPath to, NPath skip) {
        if (dry) {
            return;
        }
        if (!from.isDirectory()) {
            if (from.isRegularFile()) {
                to.mkParentDirs();
                from.copyTo(to);
            }
            return;
        }
        to.mkdirs();
        for (NPath child : from.list()) {
            if (child.equals(skip)) {
                continue;
            }
            if (".git".equals(child.name()) || "target".equals(child.name())) {
                continue;
            }
            copyProject(child, to.resolve(child.name()), skip);
        }
    }

    private void copyTree(NPath from, NPath to) {
        if (dry) {
            return;
        }
        if (from.isDirectory()) {
            to.mkdirs();
            for (NPath child : from.list()) {
                if (".git".equals(child.name())) {
                    continue;
                }
                copyTree(child, to.resolve(child.name()));
            }
        } else if (from.isRegularFile()) {
            to.mkParentDirs();
            from.copyTo(to);
        }
    }

    private NPath uniqueChild(NPath folder, String name, NPath source) {
        NPath target = folder.resolve(name);
        if (!target.exists()) {
            return target;
        }
        if (source.isRegularFile() && target.isRegularFile() && sameContent(source, target)) {
            return target;
        }
        if (source.isDirectory() && target.isDirectory() && sameTree(source, target)) {
            return target;
        }
        if (source.isDirectory()) {
            // deterministic by source path so a second run reuses the same folder
            return folder.resolve(name + "-" + shortHash(source.toString()));
        }
        String hash = NDigest.of().source(source).computeString();
        String shortHash = hash.length() > 12 ? hash.substring(0, 12) : hash;
        int dot = name.lastIndexOf('.');
        String candidate = dot > 0
                ? name.substring(0, dot) + "-" + shortHash + name.substring(dot)
                : name + "-" + shortHash;
        return folder.resolve(candidate);
    }

    private boolean sameTree(NPath a, NPath b) {
        Map<String, NPath> fa = new LinkedHashMap<>();
        Map<String, NPath> fb = new LinkedHashMap<>();
        collectFiles(a, a, fa);
        collectFiles(b, b, fb);
        if (!fa.keySet().equals(fb.keySet())) {
            return false;
        }
        for (Map.Entry<String, NPath> e : fa.entrySet()) {
            if (!sameContent(e.getValue(), fb.get(e.getKey()))) {
                return false;
            }
        }
        return true;
    }

    private void collectFiles(NPath root, NPath current, Map<String, NPath> out) {
        if (".git".equals(current.name())) {
            return;
        }
        if (current.isDirectory()) {
            for (NPath child : current.list()) {
                collectFiles(root, child, out);
            }
        } else if (current.isRegularFile()) {
            out.put(root.relativize(current).orElse(current.name()), current);
        }
    }

    private String shortHash(String value) {
        try {
            java.security.MessageDigest md = java.security.MessageDigest.getInstance("SHA-256");
            byte[] digest = md.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < 6 && i < digest.length; i++) {
                sb.append(String.format("%02x", digest[i]));
            }
            return sb.toString();
        } catch (RuntimeException ex) {
            return Integer.toHexString(value.hashCode());
        } catch (java.security.NoSuchAlgorithmException ex) {
            return Integer.toHexString(value.hashCode());
        }
    }

    private boolean sameContent(NPath a, NPath b) {
        try {
            return Arrays.equals(a.readBytes(), b.readBytes());
        } catch (RuntimeException ex) {
            return false;
        }
    }

    private String relativePath(NPath fromDir, NPath target) {
        return fromDir.relativize(target).orElse(target.toString()).replace('\\', '/');
    }

    private String inferVersion(NPath themePath, NTxThemeId id) {
        if (id != null && id.version() != null) {
            return id.version();
        }
        NPath versionFolder = themePath.parent();
        if (versionFolder != null) {
            String name = versionFolder.name();
            if (name.matches("(?i)v?\\d.*")) {
                if (name.startsWith("v") || name.startsWith("V")) {
                    name = name.substring(1);
                }
                return name;
            }
        }
        return "1.0";
    }

    private boolean rewriteLiteral(NPath file, String oldValue, String newValue) {
        if (!file.isRegularFile() || oldValue == null || newValue == null || oldValue.equals(newValue)) {
            return false;
        }
        String text = file.readString(StandardCharsets.UTF_8);
        String updated = text;
        updated = updated.replace("\"" + oldValue + "\"", "\"" + newValue + "\"");
        updated = updated.replace("'" + oldValue + "'", "'" + newValue + "'");
        String oldSlashes = oldValue.replace('\\', '/');
        String newSlashes = newValue.replace('\\', '/');
        if (!oldSlashes.equals(oldValue)) {
            updated = updated.replace("\"" + oldSlashes + "\"", "\"" + newSlashes + "\"");
            updated = updated.replace("'" + oldSlashes + "'", "'" + newSlashes + "'");
        }
        if (updated.equals(text)) {
            return false;
        }
        if (!dry) {
            file.writeString(updated, StandardCharsets.UTF_8);
        }
        return true;
    }

    private boolean rewriteImport(NPath file, String declared, String resolved) {
        if (!file.isRegularFile()) {
            return false;
        }
        String text = file.readString(StandardCharsets.UTF_8);
        Pattern p = Pattern.compile("(import\\s*\\([^)]*?)([\"'])" + Pattern.quote(declared) + "\\2",
                Pattern.DOTALL);
        Matcher m = p.matcher(text);
        if (!m.find()) {
            return false;
        }
        String updated = m.replaceAll(mr -> mr.group(1) + mr.group(2)
                + Matcher.quoteReplacement(resolved) + mr.group(2));
        if (updated.equals(text)) {
            return false;
        }
        if (!dry) {
            file.writeString(updated, StandardCharsets.UTF_8);
        }
        return true;
    }

    private boolean rewriteThemeDeclaration(NPath file, String declared, String longId) {
        if (!file.isRegularFile() || declared == null || longId == null) {
            return false;
        }
        String text = file.readString(StandardCharsets.UTF_8);
        // 1. string form: theme("classic:medium#1.0")
        Pattern p = Pattern.compile("(theme\\s*\\(\\s*)([\"'])" + Pattern.quote(declared) + "\\2");
        Matcher m = p.matcher(text);
        if (m.find()) {
            String updated = m.replaceAll(mr -> mr.group(1) + mr.group(2)
                    + Matcher.quoteReplacement(longId) + mr.group(2));
            if (!updated.equals(text)) {
                if (!dry) {
                    file.writeString(updated, StandardCharsets.UTF_8);
                }
                return true;
            }
            return false;
        }
        // 2. named/positional form: replace the whole call when it mentions the name
        Pattern call = Pattern.compile("theme\\s*\\([^)]*\\)");
        Matcher cm = call.matcher(text);
        StringBuffer sb = new StringBuffer();
        boolean changed = false;
        while (cm.find()) {
            String value = cm.group();
            if (value.contains("\"" + declared + "\"") || value.contains("'" + declared + "'")) {
                cm.appendReplacement(sb, Matcher.quoteReplacement("theme(\"" + longId + "\")"));
                changed = true;
            }
        }
        if (!changed) {
            return false;
        }
        cm.appendTail(sb);
        if (!dry) {
            file.writeString(sb.toString(), StandardCharsets.UTF_8);
        }
        return true;
    }

    /**
     * Adds or refreshes the local folder entry in every
     * {@code theme-repositories(...)} declaration of the file. Returns true when
     * the file changed.
     */
    private boolean ensureLocalRepositoryInAllCalls(NPath file, String localPath) {
        if (!file.isRegularFile()) {
            return false;
        }
        String text = file.readString(StandardCharsets.UTF_8);
        Matcher m = Pattern.compile("theme-repositories\\s*\\(").matcher(text);
        StringBuilder sb = new StringBuilder();
        int last = 0;
        boolean changed = false;
        while (m.find()) {
            int open = m.end() - 1;
            if (open < last) {
                // already covered by a previous (outer) declaration
                continue;
            }
            int close = matchingParenthesis(text, open);
            if (close < 0) {
                break;
            }
            sb.append(text, last, open + 1);
            String body = text.substring(open + 1, close);
            String newBody = injectLocalRepository(body, localPath);
            sb.append(newBody);
            last = close;
            if (!newBody.equals(body)) {
                changed = true;
            }
        }
        if (!changed) {
            return false;
        }
        sb.append(text.substring(last));
        if (!dry) {
            file.writeString(sb.toString(), StandardCharsets.UTF_8);
        }
        return true;
    }

    private String injectLocalRepository(String body, String localPath) {
        String quoted = "\"" + localPath + "\"";
        String singleQuoted = "'" + localPath + "'";
        Matcher legacy = Pattern.compile("local\\s*:\\s*([\"'])[^\"']*\\1").matcher(body);
        if (legacy.find()) {
            return legacy.replaceFirst(Matcher.quoteReplacement(quoted));
        }
        if (body.contains(quoted) || body.contains(singleQuoted)) {
            return body;
        }
        if (body.trim().isEmpty()) {
            return quoted;
        }
        return quoted + ", " + body;
    }

    /**
     * A {@code theme(...)} is resolved at compile time, so a
     * {@code theme-repositories(...)} that appears after it cannot help it.
     * Guarantee a local repository declaration at the top of the main file, and
     * put the local folder in every existing declaration of that file.
     */
    private boolean localRepositoryAtTop(NPath file, String localPath) {
        String text = file.readString(StandardCharsets.UTF_8);
        boolean changed = false;
        if (!text.stripLeading().startsWith("theme-repositories")) {
            text = "theme-repositories(\"" + localPath + "\")\n\n" + text;
            if (!dry) {
                file.writeString(text, StandardCharsets.UTF_8);
            }
            changed = true;
        }
        changed |= ensureLocalRepositoryInAllCalls(file, localPath);
        return changed;
    }

    private int matchingParenthesis(String text, int open) {
        int depth = 0;
        boolean inString = false;
        char quote = 0;
        for (int i = open; i < text.length(); i++) {
            char c = text.charAt(i);
            if (inString) {
                if (c == '\\') {
                    i++;
                } else if (c == quote) {
                    inString = false;
                }
                continue;
            }
            if (c == '"' || c == '\'') {
                inString = true;
                quote = c;
            } else if (c == '(') {
                depth++;
            } else if (c == ')') {
                depth--;
                if (depth == 0) {
                    return i;
                }
            }
        }
        return -1;
    }
}
