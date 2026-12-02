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
import net.thevpc.nuts.elem.NPairElement;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.log.NMsgIntent;
import net.thevpc.nuts.text.NMsg;
import net.thevpc.nuts.util.NBlankable;
import net.thevpc.nuts.util.NIllegalArgumentException;
import net.thevpc.nuts.util.NStringUtils;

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
 * Each theme version also declares its layouts in
 * {@code <theme>/<version>/ntexup-theme.tson}:
 *
 * <pre>{@code
 * theme(
 *     version: "1.0"
 *     binaries: "1.2.0.0"
 *     layouts: [small, medium, large]
 *     recommended: "medium"
 * )
 * }</pre>
 *
 * The named {@code theme(...)} form and the legacy flat
 * {@code template(name:..., layout:..., version:...)} entries are still
 * understood, and a theme version without a metadata file falls back to scanning
 * its {@code templates/} folders.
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
                                List.of(), candidate, log);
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
                "ntexup-repository.tson",
                "ndoc-repository-" + NTxEngine.CURRENT_VERSION + ".tson",
                "ndoc-repository.tson"
        }) {
            NPath file = repoRoot.resolve(fileName);
            if (file.isRegularFile() && !files.contains(file)) {
                files.add(file);
            }
        }
        return files;
    }

    private void loadRepository(NElement elem, String repoName, NPath repoUrl, NPath repoRoot,
                                List<String> defColumns, List<NTxTemplateInfo> allTemplates, NTxLogger log) {
        if (elem == null || elem.isNull()) {
            return;
        }
        if (elem.isFragment()) {
            List<String> columns = defColumns == null ? List.of() : defColumns;
            for (NElement child : elem.asFragment().get().children()) {
                if (isDefDeclaration(child)) {
                    columns = parseDefColumns(child, log);
                } else if (columns.isEmpty() && isHeaderRow(child)) {
                    columns = parseHeaderRow(child);
                } else {
                    loadRepository(child, repoName, repoUrl, repoRoot, columns, allTemplates, log);
                }
            }
            return;
        }
        if (isDefDeclaration(elem)) {
            // a standalone def declares the schema for following siblings
            return;
        }
        if (defColumns != null && !defColumns.isEmpty() && (elem.isObject() || elem.isArray())) {
            loadDefinedRow(elem, defColumns, repoName, repoUrl, repoRoot, allTemplates, log);
            return;
        }
        if (elem.isObject()) {
            for (NElement child : elem.asObject().get().children()) {
                loadRepository(child, repoName, repoUrl, repoRoot, defColumns, allTemplates, log);
            }
        } else if (elem.isArray()) {
            for (NElement child : elem.asArray().get().children()) {
                loadRepository(child, repoName, repoUrl, repoRoot, defColumns, allTemplates, log);
            }
        } else if (elem.isNamedTuple("theme")) {
            String themeName = null;
            String version = null;
            List<String> binaries = new ArrayList<>();
            for (NElement o : elem.asTuple().get().params()) {
                if (o.isNamedPair()) {
                    NPairElement p = o.asNamedPair().get();
                    String key = NStringUtils.strip(p.key().asStringValue().orNull());
                    if ("name".equals(key) || "theme".equals(key)) {
                        themeName = text(p.value());
                    } else if ("version".equals(key)) {
                        version = text(p.value());
                    } else if ("binaries".equals(key) || "binary".equals(key) || "binary-versions".equals(key)) {
                        parseBinaries(p.value(), binaries);
                    }
                } else {
                    String s = text(o);
                    if (!NBlankable.isBlank(s)) {
                        if (themeName == null) {
                            themeName = s;
                        } else if (version == null) {
                            version = s;
                        }
                    }
                }
            }
            NTxThemeMeta indexMeta = NTxThemeMeta.parse(elem);
            if (NBlankable.isBlank(themeName)) {
                themeName = indexMeta.name();
            }
            if (NBlankable.isBlank(version)) {
                version = indexMeta.version();
            }
            if (NBlankable.isBlank(themeName)) {
                log.log(NMsg.ofC("invalid theme entry %s", elem).asWarning());
                return;
            }
            loadTheme(repoRoot, repoName, repoUrl, themeName.trim(),
                    NBlankable.isBlank(version) ? null : version.trim(), binaries,
                    indexMeta.layoutNames(), indexMeta.recommendedLayout(), allTemplates, log);
        } else if (elem.isNamedTuple("template")) {
            loadLegacyTemplate(elem, repoName, repoUrl, allTemplates);
        } else if (elem.isAnyString()) {
            String themeName = text(elem);
            if (!NBlankable.isBlank(themeName)) {
                loadTheme(repoRoot, repoName, repoUrl, themeName.trim(), null, null, List.of(), null, allTemplates, log);
            }
        } else {
            log.log(NMsg.ofC("unsupported repository entry %s", elem).asDebug().withIntent(NMsgIntent.READ));
        }
    }

    private boolean isDefDeclaration(NElement elem) {
        return elem != null && elem.isNamed("def") && elem.asObject().isPresent();
    }

    /**
     * The compact index starts with a plain column row:
     * {@code {name, version, binaries, layouts, recommended}}.
     */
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

    /**
     * Parses the schema of a compact index:
     *
     * <pre>{@code
     * def{"name", "version", "binaries", "layouts", "recommended"}
     * }</pre>
     *
     * The first array form and the parameter form are also accepted.
     */
    private List<String> parseDefColumns(NElement def, NTxLogger log) {
        List<String> columns = new ArrayList<>();
        List<NElement> params = def.asObject().get().params().orElse(List.of());
        if (!params.isEmpty()) {
            for (NElement param : params) {
                addColumn(columns, param);
            }
        } else {
            List<NElement> children = def.asObject().get().children();
            if (children.size() == 1 && children.get(0).isArray()) {
                for (NElement columnElement : children.get(0).asArray().get().children()) {
                    addColumn(columns, columnElement);
                }
            } else {
                for (NElement columnElement : children) {
                    addColumn(columns, columnElement);
                }
            }
        }
        if (columns.isEmpty()) {
            log.log(NMsg.ofC("invalid def schema %s", def).asWarning());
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
        NObjectElementBuilder builder = NElement.ofObjectBuilder();
        for (int i = 0; i < columns.size() && i < cells.size(); i++) {
            builder.add(columns.get(i), cells.get(i));
        }
        NTxThemeMeta meta = NTxThemeMeta.parse(builder.build());
        String themeName = meta.name();
        if (NBlankable.isBlank(themeName)) {
            log.log(NMsg.ofC("invalid def row %s", row).asWarning());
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
                    : new String[]{NTxEngine.CURRENT_VERSION};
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
            for (String fileName : new String[]{"ntexup-theme.tson", "ndoc-theme.tson"}) {
                NPath file = folder.resolve(fileName);
                if (file.isRegularFile()) {
                    try {
                        NTxThemeMeta meta = NTxThemeMeta.parse(NElementReader.ofTson().read(file));
                        if (!meta.isEmpty()) {
                            return meta;
                        }
                    } catch (Exception e) {
                        log.log(NMsg.ofC("unable to parse theme metadata '%s' : %s", file, e).asWarning());
                    }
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

    private void loadLegacyTemplate(NElement elem, String repoName, NPath repoUrl, List<NTxTemplateInfo> allTemplates) {
        String name = null;
        List<String> binaries = new ArrayList<>();
        String layout = null;
        String version = null;
        boolean recommended = false;
        for (NElement o : elem.asTuple().get().children()) {
            if (o.isNamedPair()) {
                NPairElement p = o.asNamedPair().get();
                switch (p.key().asStringValue().get()) {
                    case "recommended": {
                        recommended = p.value().asBooleanValue().orElse(false);
                        break;
                    }
                    case "name": {
                        name = p.value().asStringValue().get();
                        break;
                    }
                    case "binaries": {
                        if (p.value().isArray()) {
                            for (NElement child : p.value().asArray().get().children()) {
                                binaries.add(child.asStringValue().get());
                            }
                        } else {
                            binaries.add(p.value().asStringValue().get());
                        }
                        break;
                    }
                    case "version": {
                        version = p.value().asStringValue().get();
                        break;
                    }
                    case "layout": {
                        layout = p.value().asStringValue().get();
                        break;
                    }
                    default: {
                        throw new NIllegalArgumentException(NMsg.ofC("unsupported %s", p));
                    }
                }
            } else if (o.isName("recommended")) {
                recommended = true;
            } else {
                throw new NIllegalArgumentException(NMsg.ofC("unsupported %s", o));
            }
        }
        if (NBlankable.isBlank(version)) {
            version = NTxEngine.CURRENT_VERSION;
        }
        if (NBlankable.isBlank(layout)) {
            layout = "medium";
        }
        String relative = name + "/v" + version + "/templates/" + layout;
        allTemplates.add(new NTxTemplateInfoImpl(
                null,
                NStringUtils.strip(name),
                layout,
                version,
                repoUrl.resolveChild(relative).toString(),
                recommended,
                repoName,
                repoUrl.toString(),
                "/" + relative,
                binaries.toArray(new String[0])
        ));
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

    // ---------------------------------------------------------------------
    // legacy helper kept for source compatibility; the active loader no longer
    // needs it, but external code may still call it.
    // ---------------------------------------------------------------------
    public List<NTxTemplateInfo> loadTemplateInfoOwn(String name, NPath path, NTxLogger log) {
        List<NTxTemplateInfo> allTemplates = new ArrayList<>();
        try {
            if (NTxGitHelper.isGithubFolder(path.toString())) {
                NPath nPath1 = NTxGitHelper.resolveGithubPath(path.toString(), log);
                if (nPath1.resolve("ntexup-repository.tson").isRegularFile()) {
                    String layout = path.parent().name();
                    String version = path.parent().parent().name();
                    try {
                        loadTemplateInfoOwn(NElementReader.ofTson().read(nPath1.resolve("ntexup-repository.tson")), name, path, allTemplates, version, layout);
                    } catch (Exception e) {
                        log.log(NMsg.ofC("unable to parse repository templates '%s' at '%s' : %s", name, path, e).asError());
                    }
                } else {
                    log.log(NMsg.ofC("repository template not found '%s' at '%s'", name, path).asWarning());
                }
            } else if (path.isLocal()) {
                if (path.resolve("ntexup-repository.tson").isRegularFile()) {
                    try {
                        String layout = path.parent().name();
                        String version = path.parent().parent().name();
                        loadTemplateInfoOwn(NElementReader.ofTson().read(path.resolve("ntexup-repository.tson")), name, path, allTemplates, layout, version);
                    } catch (Exception e) {
                        log.log(NMsg.ofC("unable to parse repository templates '%s' at '%s' : %s", name, path, e).asError());
                    }
                } else {
                    log.log(NMsg.ofC("repository template not found '%s' at '%s'", name, path).asWarning());
                }
            } else {
                log.log(NMsg.ofC("unable to parse repository templates '%s' at '%s'", name, path).asWarning());
            }
        } catch (Exception e) {
            log.log(NMsg.ofC("unable to load repository '%s' at '%s' : %s", name, path, e).asError());
        }
        return filterCompatible(allTemplates, log);
    }

    private void loadTemplateInfoOwn(NElement elem, String repoName, NPath repoPath, List<NTxTemplateInfo> allTemplates, String version, String layout) {
        if (elem.isFragment()) {
            for (NElement child : elem.asFragment().get().children()) {
                loadTemplateInfoOwn(child, repoName, repoPath, allTemplates, version, layout);
            }
        } else if (elem.isNamedTuple("template")) {
            String name = null;
            List<String> binaries = new ArrayList<>();
            boolean recommended = false;
            for (NElement o : elem.asTuple().get().children()) {
                if (o.isNamedPair()) {
                    NPairElement p = o.asNamedPair().get();
                    switch (p.key().asStringValue().get()) {
                        case "recommended": {
                            recommended = p.value().asBooleanValue().orElse(false);
                            break;
                        }
                        case "name": {
                            name = p.value().asStringValue().get();
                            break;
                        }
                        case "binaries": {
                            if (p.value().isArray()) {
                                for (NElement child : p.value().asArray().get().children()) {
                                    binaries.add(child.asStringValue().get());
                                }
                            } else {
                                binaries.add(p.value().asStringValue().get());
                            }
                            break;
                        }
                        case "version": {
                            version = p.value().asStringValue().get();
                            break;
                        }
                        case "layout": {
                            layout = p.value().asStringValue().get();
                            break;
                        }
                        default: {
                            throw new NIllegalArgumentException(NMsg.ofC("unsupported %s", p));
                        }
                    }
                } else if (o.isName("recommended")) {
                    recommended = true;
                } else {
                    throw new NIllegalArgumentException(NMsg.ofC("unsupported %s", o));
                }
            }
            allTemplates.add(
                    new NTxTemplateInfoImpl(
                            null,
                            NStringUtils.strip(name),
                            layout, version, repoPath.resolveChild(NMsg.ofC("%s/v%s/templates/%s", name, version, layout).toString()).toString(),
                            recommended,
                            repoName, repoPath.toString(),
                            NStringUtils.strip(NMsg.ofC("/%s/v%s/templates/%s", name, version, layout).toString()),
                            binaries.toArray(new String[0])
                    )
            );
        } else {
            throw new NIllegalArgumentException(NMsg.ofC("unsupported %s", elem));
        }
    }
}
