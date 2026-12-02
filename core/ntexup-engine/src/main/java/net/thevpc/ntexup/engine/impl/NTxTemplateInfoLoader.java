package net.thevpc.ntexup.engine.impl;

import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.engine.NTxTemplateInfo;
import net.thevpc.ntexup.api.log.NTxLogger;
import net.thevpc.ntexup.engine.eval.NTxGitHelper;
import net.thevpc.ntexup.engine.repo.NTxThemeMeta;
import net.thevpc.nuts.artifact.NVersion;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementReader;
import net.thevpc.nuts.elem.NObjectElementBuilder;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.log.NMsgIntent;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.nuts.util.NBlankable;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/**
 * Loads a template repository.
 * <p>
 * The current repository index is a table fragment; the first row is the
 * header, the following rows are data:
 *
 * <pre>{@code
 * {name, version, binaries, layouts, recommended}
 * {classic, "1.0", "1.2.0.0", [small, medium, large], medium}
 * }</pre>
 *
 * Each theme version also declares its layouts in the same table shape in
 * {@code <theme>/<version>/ntexup-theme.tson}:
 *
 * <pre>{@code
 * {name, version, binaries, layouts, recommended}
 * {classic, "1.0", "1.2.0.0", [small, medium, large], medium}
 * }</pre>
 *
 * A theme version without a metadata file falls back to scanning its
 * {@code templates/} folders. Legacy {@code ndoc-*} and flat
 * {@code template(...)} indexes are not read at runtime; {@code build-repo}
 * migrates them.
 */
public class NTxTemplateInfoLoader {

    public List<NTxTemplateInfo> loadTemplateInfo(String name, NPath path, NTxLogger log) {
        List<NTxTemplateInfo> allTemplates = new ArrayList<>();
        try {
            NPath repoRoot = path;
            if (NTxGitHelper.isGithubFolder(path.toString())) {
                log.log(NMsg.ofC("loading repository template '%s' from %s", name, path).withIntent(NMsgIntent.INIT));
                repoRoot = NTxGitHelper.resolveGithubPath(path.toString(), log);
            }
            if (repoRoot.isLocal()) {
                boolean found = false;
                for (NPath repoFile : resolveRepositoryFiles(repoRoot)) {
                    if (!repoFile.isRegularFile()) {
                        continue;
                    }
                    found = true;
                    List<NTxTemplateInfo> candidate = new ArrayList<>();
                    try {
                        loadRepository(NElementReader.ofTson().read(repoFile), name, path, repoRoot,
                                candidate, log);
                    } catch (Exception e) {
                        log.log(NMsg.ofC("unable to parse repository templates '%s' at '%s' : %s", name, repoFile, e).asError());
                        continue;
                    }
                    if (!candidate.isEmpty()) {
                        allTemplates.addAll(candidate);
                        break;
                    }
                }
                if (!found) {
                    log.log(NMsg.ofC("repository template not found '%s' at '%s'", name, path).asDebug().withIntent(NMsgIntent.INIT));
                }
            } else {
                log.log(NMsg.ofC("unable to parse repository templates '%s' at '%s'", name, path).asDebug().withIntent(NMsgIntent.INIT));
            }
        } catch (Exception e) {
            log.log(NMsg.ofC("unable to load repository '%s' at '%s' : %s", name, path, e).asDebug().withIntent(NMsgIntent.FAIL));
        }
        return filterCompatible(allTemplates, log);
    }

    private List<NPath> resolveRepositoryFiles(NPath repoRoot) {
        List<NPath> files = new ArrayList<>();
        for (String fileName : new String[]{
                "ntexup-repository-" + NTxEngine.CURRENT_VERSION + ".tson",
                "ntexup-repository.tson"
        }) {
            NPath file = repoRoot.resolve(fileName);
            if (file.isRegularFile() && !files.contains(file)) {
                files.add(file);
            }
        }
        return files;
    }

    private void loadRepository(NElement elem, String repoName, NPath repoUrl, NPath repoRoot,
                                List<NTxTemplateInfo> allTemplates, NTxLogger log) {
        if (elem == null || elem.isNull()) {
            return;
        }
        if (!elem.isFragment()) {
            log.log(NMsg.ofC("unsupported repository index %s", elem).asWarning());
            return;
        }
        List<NElement> children = elem.asFragment().get().children();
        if (children.size() < 2) {
            log.log(NMsg.ofC("repository index has no rows : %s", elem).asWarning());
            return;
        }
        NElement header = children.get(0);
        if (!isHeaderRow(header)) {
            log.log(NMsg.ofC("repository index has no header row : %s", header).asWarning());
            return;
        }
        List<String> columns = parseHeaderRow(header);
        for (int i = 1; i < children.size(); i++) {
            NElement row = children.get(i);
            if (row.isObject() || row.isArray()) {
                loadDefinedRow(row, columns, repoName, repoUrl, repoRoot, allTemplates, log);
            } else {
                log.log(NMsg.ofC("invalid repository row %s", row).asWarning());
            }
        }
    }

    private boolean isHeaderRow(NElement elem) {
        if (elem == null || !elem.isObject() || elem.isNamed()) {
            return false;
        }
        List<NElement> cells = elem.asObject().get().children();
        return cells.size() >= 2
                && "name".equals(text(cells.get(0)))
                && "version".equals(text(cells.get(1)));
    }

    private List<String> parseHeaderRow(NElement header) {
        List<String> columns = new ArrayList<>();
        for (NElement cell : header.asObject().get().children()) {
            addColumn(columns, cell);
        }
        return columns;
    }

    private void addColumn(List<String> columns, NElement element) {
        String column = text(element);
        if (!NBlankable.isBlank(column)) {
            columns.add(column.trim());
        }
    }

    private void loadDefinedRow(NElement row, List<String> columns, String repoName, NPath repoUrl, NPath repoRoot,
                                List<NTxTemplateInfo> allTemplates, NTxLogger log) {
        List<NElement> cells;
        if (row.isObject()) {
            cells = row.asObject().get().children();
        } else if (row.isArray()) {
            cells = row.asArray().get().children();
        } else {
            return;
        }
        NTxThemeMeta meta = NTxThemeMeta.parseRow(columns, cells);
        String themeName = meta.name();
        if (NBlankable.isBlank(themeName)) {
            log.log(NMsg.ofC("invalid repository row %s", row).asWarning());
            return;
        }
        loadTheme(repoRoot, repoName, repoUrl, themeName.trim(),
                meta.version(), meta.binaries(), meta.layoutNames(), meta.recommendedLayout(),
                allTemplates, log);
    }

    private void loadTheme(NPath repoRoot, String repoName, NPath repoUrl, String themeName,
                           String version, List<String> binaries, List<String> layouts, String recommended,
                           List<NTxTemplateInfo> allTemplates, NTxLogger log) {
        if (binaries != null && !binaries.isEmpty() && !isCompatible(binaries, NTxEngine.CURRENT_VERSION)) {
            log.log(NMsg.ofC("theme '%s' version '%s' is not compatible with ntexup %s",
                    themeName, version, NTxEngine.CURRENT_VERSION).asDebug().withIntent(NMsgIntent.READ));
            return;
        }
        NPath themeRoot = repoRoot.resolve(themeName);
        if (!themeRoot.isDirectory()) {
            log.log(NMsg.ofC("theme '%s' has no folder under %s", themeName, repoRoot).asDebug().withIntent(NMsgIntent.READ));
            return;
        }
        List<NPath> versionFolders = new ArrayList<>();
        if (version != null) {
            NPath v = themeRoot.resolve("v" + version);
            if (v.isDirectory()) {
                versionFolders.add(v);
            } else {
                v = themeRoot.resolve(version);
                if (v.isDirectory()) {
                    versionFolders.add(v);
                }
            }
        } else {
            for (NPath child : themeRoot.list()) {
                if (child.isDirectory() && isVersionFolder(child)) {
                    versionFolders.add(child);
                }
            }
            versionFolders.sort((a, b) -> compareVersions(b.name(), a.name()));
        }
        if (versionFolders.isEmpty()) {
            log.log(NMsg.ofC("theme '%s' has no version folder under %s", themeName, themeRoot).asDebug().withIntent(NMsgIntent.READ));
            return;
        }
        for (NPath versionFolder : versionFolders) {
            loadThemeVersion(versionFolder, themeRoot, repoName, repoUrl, themeName,
                    version, binaries, layouts, recommended, allTemplates, log);
        }
    }

    private void loadThemeVersion(NPath versionFolder, NPath themeRoot, String repoName, NPath repoUrl, String themeName,
                                  String indexVersion, List<String> indexBinaries, List<String> indexLayouts,
                                  String indexRecommended, List<NTxTemplateInfo> allTemplates, NTxLogger log) {
        NTxThemeMeta meta = null;
        String declaredName = themeName;
        String version = firstNonBlank(indexVersion, versionFromFolder(versionFolder));
        List<String> layouts = indexLayouts == null ? List.of() : indexLayouts;
        String recommended = indexRecommended;
        String[] binaries;
        if (!layouts.isEmpty()) {
            // the repository index already has everything needed; do not open the theme file
            binaries = (indexBinaries != null && !indexBinaries.isEmpty())
                    ? indexBinaries.toArray(new String[0])
                    : new String[0];
        } else {
            meta = readThemeMeta(versionFolder, themeRoot, log);
            declaredName = firstNonBlank(meta.name(), themeName);
            version = firstNonBlank(version, meta.version(), versionFromFolder(versionFolder));
            layouts = meta.layoutNames();
            if (layouts.isEmpty()) {
                layouts = scanLayouts(versionFolder);
            }
            recommended = firstNonBlank(recommended, meta.recommendedLayout());
            binaries = (indexBinaries != null && !indexBinaries.isEmpty())
                    ? indexBinaries.toArray(new String[0])
                    : meta.binaries().toArray(new String[0]);
        }
        if (version == null) {
            version = "1.0";
        }
        if (layouts.isEmpty()) {
            log.log(NMsg.ofC("theme '%s' version '%s' declares no layouts", themeName, version)
                    .asDebug().withIntent(NMsgIntent.READ));
            return;
        }
        if (recommended == null || !layouts.contains(recommended)) {
            recommended = layouts.contains("medium") ? "medium" : layouts.get(0);
        }
        NPath templatesRoot = versionFolder.resolve("templates");
        for (String layout : layouts) {
            NPath layoutFolder = templatesRoot.resolve(layout);
            if (!layoutFolder.isDirectory()) {
                log.log(NMsg.ofC("theme '%s' version '%s' declares layout '%s' but %s is missing",
                        themeName, version, layout, layoutFolder).asDebug().withIntent(NMsgIntent.READ));
                continue;
            }
            // the folder name is authoritative for paths; metadata may only label it
            String relative = themeName + "/" + versionFolder.name() + "/templates/" + layout;
            String localPath = "/" + relative;
            allTemplates.add(new NTxTemplateInfoImpl(
                    null,
                    declaredName,
                    layout,
                    version,
                    repoUrl.resolveChild(relative).toString(),
                    layout.equals(recommended),
                    repoName,
                    repoUrl.toString(),
                    localPath,
                    binaries
            ));
        }
    }

    private NTxThemeMeta readThemeMeta(NPath versionFolder, NPath themeRoot, NTxLogger log) {
        for (NPath folder : new NPath[]{versionFolder, themeRoot}) {
            if (folder == null) {
                continue;
            }
            NPath file = folder.resolve("ntexup-theme.tson");
            if (file.isRegularFile()) {
                try {
                    NTxThemeMeta meta = NTxThemeMeta.parseThemeFile(NElementReader.ofTson().read(file));
                    if (!meta.isEmpty()) {
                        return meta;
                    }
                } catch (Exception e) {
                    log.log(NMsg.ofC("unable to parse theme metadata '%s' : %s", file, e).asWarning());
                }
            }
        }
        return new NTxThemeMeta();
    }

    private List<String> scanLayouts(NPath versionFolder) {
        List<String> names = new ArrayList<>();
        NPath templates = versionFolder.resolve("templates");
        if (templates.isDirectory()) {
            for (NPath child : templates.list()) {
                if (child.isDirectory()) {
                    names.add(child.name());
                }
            }
        }
        names.sort(Comparator.comparingInt(this::layoutOrder).thenComparing(Comparator.naturalOrder()));
        return names;
    }

    private int layoutOrder(String layout) {
        switch (layout) {
            case "small":
                return 0;
            case "medium":
                return 1;
            case "large":
                return 2;
            default:
                return 3;
        }
    }

    private void parseBinaries(NElement value, List<String> out) {
        if (value == null) {
            return;
        }
        if (value.isArray()) {
            for (NElement child : value.asArray().get().children()) {
                String s = text(child);
                if (!NBlankable.isBlank(s)) {
                    out.add(s.trim());
                }
            }
        } else {
            String s = text(value);
            if (!NBlankable.isBlank(s)) {
                for (String part : s.split(",")) {
                    if (!NBlankable.isBlank(part)) {
                        out.add(part.trim());
                    }
                }
            }
        }
    }

    private boolean isCompatible(List<String> binaries, String target) {
        if (binaries == null || binaries.isEmpty()) {
            return true;
        }
        try {
            NVersion targetVersion = NVersion.of(target);
            for (String binary : binaries) {
                try {
                    if (NVersion.of(binary).toFilter().acceptVersion(targetVersion)) {
                        return true;
                    }
                } catch (RuntimeException ignored) {
                }
            }
        } catch (RuntimeException ignored) {
        }
        return false;
    }

    private boolean isVersionFolder(NPath path) {
        String name = path.name();
        if (name.matches("(?i)v?\\d.*")) {
            return true;
        }
        return path.resolve("templates").isDirectory() || path.resolve("theme").isDirectory();
    }

    private String versionFromFolder(NPath path) {
        String name = path.name();
        return name.matches("(?i)v?\\d.*") ? stripV(name) : null;
    }

    private String stripV(String name) {
        return (name != null && name.length() > 1 && (name.startsWith("v") || name.startsWith("V")))
                ? name.substring(1)
                : name;
    }

    private int compareVersions(String a, String b) {
        try {
            return NVersion.of(stripV(a)).compareTo(NVersion.of(stripV(b)));
        } catch (RuntimeException ex) {
            return a.compareTo(b);
        }
    }

    private String text(NElement element) {
        return element == null ? null : element.asStringValue().orElse(null);
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (!NBlankable.isBlank(value)) {
                return value;
            }
        }
        return null;
    }

    private List<NTxTemplateInfo> filterCompatible(List<NTxTemplateInfo> allTemplates, NTxLogger log) {
        NVersion current = NVersion.of(NTxEngine.CURRENT_VERSION);
        List<NTxTemplateInfo> result = new ArrayList<>();
        int skipped = 0;
        for (NTxTemplateInfo t : allTemplates) {
            List<String> binaries = t.binaryVersions();
            boolean ok = binaries.isEmpty();
            if (!ok) {
                for (String b : binaries) {
                    if (NVersion.of(b).toFilter().acceptVersion(current)) {
                        ok = true;
                        break;
                    }
                }
            }
            if (ok) {
                result.add(t);
            } else {
                skipped++;
            }
        }
        if (skipped > 0) {
            log.log(NMsg.ofC("skipped %s template(s) not compatible with ntexup %s", skipped, NTxEngine.CURRENT_VERSION).asDebug().withIntent(NMsgIntent.READ));
        }
        return result;
    }
}
