package net.thevpc.ntexup.engine.repo;

import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.log.NTxLogger;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRenderer;
import net.thevpc.ntexup.api.renderer.NTxDocumentStreamRendererConfig;
import net.thevpc.nuts.artifact.NVersion;
import net.thevpc.nuts.elem.NElement;
import net.thevpc.nuts.elem.NElementReader;
import net.thevpc.nuts.io.NPath;
import net.thevpc.nuts.text.NMsg;

import java.io.PrintStream;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * Builds the template repository index.
 *
 * <p>The main index contains one entry per theme version, with the information
 * needed to select a version without opening every theme file:</p>
 *
 * <pre>{@code
 * ntexup-repository.tson
 *   {name, version, binaries, layouts, recommended}
 *   {classic, "1.0", "1.2.0.0", [small, medium, large], medium}
 *   {ibtihel, "1.0", "1.1.0.0", [small, medium, large], medium}
 * }</pre>
 *
 * <p>For every binary version referenced by the theme files, a derived,
 * compatibility-filtered index is written:</p>
 *
 * <pre>{@code
 * ntexup-repository-1.2.0.0.tson
 *   {name, version, binaries, layouts, recommended}
 *   {classic, "1.0", "1.2.0.0", [small, medium, large], medium}
 * }</pre>
 *
 * <p>Layouts stay in {@code <theme>/<version>/ntexup-theme.tson}:</p>
 *
 * <pre>{@code
 * theme(
 *     name: "classic"
 *     version: "1.0"
 *     binaries: "1.2.0.0"
 *     layouts: [small, medium, large]
 *     recommended: "medium"
 * )
 * }</pre>
 *
 * <p>When an engine is supplied, every theme version also gets thumbnails so a
 * reader can tell what a theme looks like without rendering it:</p>
 *
 * <pre>{@code
 * <theme>/<version>/thumbnails/cover.png      first page
 * <theme>/<version>/thumbnails/overview.png   first four pages, 2x2
 * }</pre>
 *
 * <p>They are rendered from a preview deck ({@code vars.ntx} + {@code pages/}):
 * {@code <theme>/<version>/preview/} when the theme ships one, else the shared
 * {@code <repository>/preview/}, else the theme's recommended template layout.</p>
 */
public class RepoBuilderTool {
    public static final String THUMBNAILS_FOLDER = "thumbnails";
    public static final String PREVIEW_FOLDER = "preview";

    private static class RepoEntry {
        private final String name;
        private final String version;
        private final List<String> binaries;
        private final List<String> layouts;
        private final String recommended;

        private RepoEntry(String name, String version, List<String> binaries,
                          List<String> layouts, String recommended) {
            this.name = name;
            this.version = version;
            this.binaries = binaries;
            this.layouts = layouts;
            this.recommended = recommended;
        }
    }

    private final NTxLogger log;
    private final NTxEngine engine;

    public RepoBuilderTool(NTxLogger log) {
        this(log, null);
    }

    /**
     * @param engine when non null, thumbnails are rendered for every theme version
     */
    public RepoBuilderTool(NTxLogger log, NTxEngine engine) {
        this.log = log;
        this.engine = engine;
    }

    public boolean buildRepository(NPath path) {
        if (!isRepositoryFolder(path)) {
            log.log(NMsg.ofC("not a ntexup repository '%s'", path).asError());
            return false;
        }
        List<RepoEntry> entries = new ArrayList<>();
        for (NPath themeFolder : path.list()) {
            if (!isThemeFolder(themeFolder)) {
                continue;
            }
            for (NPath versionFolder : themeFolder.list()) {
                if (isThemeVersionFolder(versionFolder)) {
                    RepoEntry entry = buildThemeVersion(themeFolder.name(), versionFolder);
                    if (entry != null) {
                        entries.add(entry);
                        if (engine != null) {
                            buildThumbnails(path, entry, versionFolder);
                        }
                    }
                }
            }
        }
        entries.sort((a, b) -> {
            int c = a.name.compareToIgnoreCase(b.name);
            if (c != 0) {
                return c;
            }
            c = a.name.compareTo(b.name);
            if (c != 0) {
                return c;
            }
            return compareVersions(a.version, b.version);
        });

        Set<String> binaryVersions = new TreeSet<>();
        for (RepoEntry entry : entries) {
            binaryVersions.addAll(entry.binaries);
        }

        writeRepositoryFile(path.resolve("ntexup-repository.tson"), entries);
        for (String binaryVersion : binaryVersions) {
            List<RepoEntry> compatible = new ArrayList<>();
            for (RepoEntry entry : entries) {
                if (isCompatible(entry.binaries, binaryVersion)) {
                    compatible.add(entry);
                }
            }
            writeRepositoryFile(path.resolve("ntexup-repository-" + binaryVersion + ".tson"), compatible);
        }
        cleanupDerived(path, binaryVersions);
        log.log(NMsg.ofC("built repository %s with %s theme version(s), %s binary index(es)",
                path, entries.size(), binaryVersions.size()));
        return true;
    }

    private RepoEntry buildThemeVersion(String themeName, NPath versionFolder) {
        NTxThemeMeta existing = readThemeMeta(versionFolder, versionFolder.parent());
        // the theme file is the declaration; only discover folders when it has none
        List<String> layouts = existing.layoutNames();
        if (layouts.isEmpty()) {
            layouts = discoverLayouts(versionFolder);
        }
        String version = firstNonBlank(existing.version(), versionFromFolder(versionFolder));
        if (version == null) {
            version = "1.0";
        }
        String recommended = existing.recommendedLayout();
        if (recommended == null || !layouts.contains(recommended)) {
            recommended = layouts.contains("medium") ? "medium" : (layouts.isEmpty() ? null : layouts.get(0));
        }
        String[] binaries = existing.binaries().toArray(new String[0]);
        RepoEntry entry = new RepoEntry(themeName, version, List.of(binaries), layouts, recommended);

        NPath metaFile = versionFolder.resolve("ntexup-theme.tson");
        try (PrintStream out = metaFile.getPrintStream()) {
            out.println("{name, version, binaries, layouts, recommended}");
            writeRow(out, entry);
        }
        NPath legacyMeta = versionFolder.resolve("ndoc-theme.tson");
        if (legacyMeta.isRegularFile()) {
            legacyMeta.delete();
            log.log(NMsg.ofC("removed legacy theme metadata %s", legacyMeta));
        }
        return entry;
    }

    /**
     * Renders {@code thumbnails/cover.png} and {@code thumbnails/overview.png} for
     * one theme version. A failure is logged and never fails the repository build.
     */
    private void buildThumbnails(NPath repository, RepoEntry entry, NPath versionFolder) {
        NPath temp = null;
        try {
            temp = NPath.ofTempFolder();
            NPath deck = resolvePreviewDeck(repository, versionFolder);
            if (deck != null) {
                StringBuilder main = new StringBuilder();
                NPath vars = deck.resolve("vars.ntx");
                if (vars.isRegularFile()) {
                    main.append("include(").append(quote(vars.toAbsolute().normalize().toString())).append(")\n");
                }
                main.append("include(").append(quote(versionFolder.resolve("theme").toAbsolute().normalize().toString())).append(")\n");
                main.append("include(").append(quote(deck.resolve("pages").toAbsolute().normalize().toString())).append(")\n");
                temp.resolve("main.ntx").writeString(main.toString());
            } else if (entry.recommended != null) {
                engine.createProject(temp, versionFolder.resolve("templates").resolve(entry.recommended), null);
            } else {
                log.log(NMsg.ofC("no preview deck nor template layout for %s#%s, thumbnails skipped", entry.name, entry.version).asWarning());
                return;
            }
            NTxCompiledDocument doc = engine.loadDocument(temp);
            int pageCount = doc.pages().size();
            if (pageCount == 0) {
                log.log(NMsg.ofC("preview of %s#%s has no pages, thumbnails skipped", entry.name, entry.version).asWarning());
                return;
            }
            NPath out = versionFolder.resolve(THUMBNAILS_FOLDER).mkdirs();
            renderThumbnail(doc, List.of(1), 1, 1, 60, out.resolve("cover.png"));
            List<Integer> firstPages = new ArrayList<>();
            for (int i = 1; i <= Math.min(4, pageCount); i++) {
                firstPages.add(i);
            }
            int gx = firstPages.size() > 1 ? 2 : 1;
            int gy = firstPages.size() > 2 ? 2 : 1;
            renderThumbnail(doc, firstPages, gx, gy, 48, out.resolve("overview.png"));
            log.log(NMsg.ofC("rendered thumbnails of %s#%s into %s", entry.name, entry.version, out));
        } catch (RuntimeException ex) {
            log.log(NMsg.ofC("unable to render thumbnails of %s#%s : %s", entry.name, entry.version, ex).asWarning());
        } finally {
            if (temp != null) {
                try {
                    temp.deleteTree();
                } catch (RuntimeException ignored) {
                }
            }
        }
    }

    private NPath resolvePreviewDeck(NPath repository, NPath versionFolder) {
        for (NPath deck : new NPath[]{versionFolder.resolve(PREVIEW_FOLDER), repository.resolve(PREVIEW_FOLDER)}) {
            if (deck.resolve("pages").isDirectory()) {
                return deck;
            }
        }
        return null;
    }

    private void renderThumbnail(NTxCompiledDocument doc, List<Integer> pages, int gridX, int gridY, int dpi, NPath output) {
        NTxDocumentStreamRenderer renderer = engine.newImageRenderer().get();
        NTxDocumentStreamRendererConfig config = new NTxDocumentStreamRendererConfig();
        config.setDpi(dpi);
        config.setGridX(gridX);
        config.setGridY(gridY);
        renderer.setStreamRendererConfig(config);
        // property names of the image renderer (ImageDocumentRenderer.PROP_*)
        renderer.setProperty("image.pages", new ArrayList<>(pages));
        renderer.setProperty("image.format", "png");
        renderer.setOutput(output);
        renderer.render(doc);
    }

    private void writeRepositoryFile(NPath file, List<RepoEntry> entries) {
        try (PrintStream out = file.getPrintStream()) {
            out.println("{name, version, binaries, layouts, recommended}");
            for (RepoEntry entry : entries) {
                writeRow(out, entry);
            }
        }
    }

    private void writeRow(PrintStream out, RepoEntry entry) {
        out.print("{");
        out.print(nameValue(entry.name));
        out.print(", ");
        out.print(quote(entry.version));
        out.print(", ");
        out.print(binariesValue(entry.binaries.toArray(new String[0])));
        out.print(", ");
        out.print(entry.layouts == null || entry.layouts.isEmpty() ? "[]" : layoutsValue(entry.layouts));
        out.print(", ");
        out.print(entry.recommended == null ? "null" : nameValue(entry.recommended));
        out.println("}");
    }

    private void cleanupDerived(NPath repository, Set<String> binaryVersions) {
        for (NPath child : repository.list()) {
            if (!child.isRegularFile()) {
                continue;
            }
            String name = child.name();
            if ("ntexup-repository.tson".equals(name)) {
                continue;
            }
            if (name.startsWith("ntexup-repository-") && name.endsWith(".tson")) {
                String version = name.substring("ntexup-repository-".length(), name.length() - ".tson".length());
                if (!binaryVersions.contains(version)) {
                    child.delete();
                    log.log(NMsg.ofC("removed stale repository index %s", child));
                }
            } else if (name.startsWith("ndoc-repository") && name.endsWith(".tson")) {
                child.delete();
                log.log(NMsg.ofC("removed legacy repository index %s", child));
            }
        }
    }

    private int compareVersions(String a, String b) {
        try {
            return NVersion.of(a).compareTo(NVersion.of(b));
        } catch (RuntimeException ex) {
            return a.compareTo(b);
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

    private NTxThemeMeta readThemeMeta(NPath versionFolder, NPath themeRoot) {
        for (NPath folder : new NPath[]{versionFolder, themeRoot}) {
            if (folder == null) {
                continue;
            }
            NPath file = folder.resolve("ntexup-theme.tson");
            if (file.isRegularFile()) {
                try {
                    NElement element = NElementReader.ofTson().read(file);
                    NTxThemeMeta meta = NTxThemeMeta.parseThemeFile(element);
                    if (meta.isEmpty()) {
                        // one-time migration of the old named theme(...) form
                        meta = NTxThemeMeta.parse(element);
                    }
                    if (!meta.isEmpty()) {
                        return meta;
                    }
                } catch (RuntimeException ex) {
                    log.log(NMsg.ofC("unable to parse theme metadata '%s' : %s", file, ex).asWarning());
                }
            }
        }
        return new NTxThemeMeta();
    }

    private List<String> discoverLayouts(NPath versionFolder) {
        List<String> layouts = new ArrayList<>();
        NPath templates = versionFolder.resolve("templates");
        if (templates.isDirectory()) {
            for (NPath child : templates.list()) {
                if (child.isDirectory()) {
                    layouts.add(child.name());
                }
            }
        }
        layouts.sort(Comparator.comparingInt(this::layoutOrder).thenComparing(Comparator.naturalOrder()));
        return layouts;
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

    private boolean isRepositoryFolder(NPath folder) {
        if (!folder.isDirectory()) {
            return false;
        }
        for (NPath nPath : folder.list()) {
            if (isThemeFolder(nPath)) {
                return true;
            }
        }
        return false;
    }

    private boolean isThemeFolder(NPath folder) {
        if (!folder.isDirectory()) {
            return false;
        }
        for (NPath nPath : folder.list()) {
            if (isThemeVersionFolder(nPath)) {
                return true;
            }
        }
        return false;
    }

    private boolean isThemeVersionFolder(NPath folder) {
        if (!folder.isDirectory()) {
            return false;
        }
        if (!folder.resolve("templates").isDirectory()) {
            return false;
        }
        return folder.resolve("theme").isDirectory();
    }

    private String versionFromFolder(NPath versionFolder) {
        String name = versionFolder.name();
        if (name != null && name.length() > 1 && (name.startsWith("v") || name.startsWith("V"))) {
            name = name.substring(1);
        }
        return name;
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) {
                return value.trim();
            }
        }
        return null;
    }

    private String binariesValue(String[] binaries) {
        if (binaries == null || binaries.length == 0) {
            return quote(net.thevpc.ntexup.api.engine.NTxEngine.CURRENT_VERSION);
        }
        if (binaries.length == 1) {
            return quote(binaries[0]);
        }
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < binaries.length; i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(quote(binaries[i]));
        }
        return sb.append("]").toString();
    }

    private String layoutsValue(List<String> layouts) {
        StringBuilder sb = new StringBuilder("[");
        for (int i = 0; i < layouts.size(); i++) {
            if (i > 0) {
                sb.append(", ");
            }
            sb.append(nameValue(layouts.get(i)));
        }
        return sb.append("]").toString();
    }

    /**
     * TSON names are valid identifiers; use them unquoted when possible, quote otherwise.
     */
    private String nameValue(String value) {
        String s = value == null ? "" : value;
        if (s.matches("[\\p{L}_$][\\p{L}\\p{N}_$.-]*")
                && !s.endsWith("-")
                && !s.endsWith(".")
                && !s.contains("--")
                && !s.contains("..")
                && !s.contains("-.")) {
            return s;
        }
        return quote(s);
    }

    private String quote(String value) {
        String s = value == null ? "" : value;
        s = s.replace("\\", "\\\\").replace("\"", "\\\"");
        return "\"" + s + "\"";
    }
}
