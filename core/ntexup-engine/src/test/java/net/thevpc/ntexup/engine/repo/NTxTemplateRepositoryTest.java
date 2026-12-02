package net.thevpc.ntexup.engine.repo;

import net.thevpc.ntexup.api.engine.NTxEngine;
import net.thevpc.ntexup.api.engine.NTxTemplateFilter;
import net.thevpc.ntexup.api.engine.NTxTemplateInfo;
import net.thevpc.ntexup.engine.impl.NTxTemplateInfoLoader;
import net.thevpc.ntexup.engine.log.SilentNTxLogger;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NTxTemplateRepositoryTest {
    private static final String HEADER = "{name, version, binaries, layouts, recommended}";

    @BeforeAll
    static void nuts() {
        Nuts.require();
    }

    @Test
    void repositoryIndexesVersionAndThemeDeclaresLayouts(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("repo");
        // the index has no layouts, so the loader must read the theme file
        writeRepository(repo, HEADER + "\n"
                + "{alpha, \"1.0\", \"1.2.0.0\", [], null}\n"
                + "{beta, \"2.0\", \"1.2.0.0\", [], null}\n");
        writeTableTheme(repo, "alpha", "v1.0", "1.2.0.0", "medium",
                "small", "medium", "large");
        writeTableTheme(repo, "beta", "v2.0", "1.2.0.0", "large",
                "small", "large");

        List<NTxTemplateInfo> templates = load(repo);
        assertEquals(5, templates.size());

        NTxTemplateInfo alphaMedium = find(templates, "alpha", "medium");
        assertEquals("1.0", alphaMedium.version());
        assertTrue(alphaMedium.recommended());
        assertTrue(alphaMedium.localPath().endsWith("/alpha/v1.0/templates/medium"));

        NTxTemplateInfo betaLarge = find(templates, "beta", "large");
        assertEquals("2.0", betaLarge.version());
        assertTrue(betaLarge.recommended());
        assertTrue(betaLarge.localPath().endsWith("/beta/v2.0/templates/large"));
        assertEquals(List.of(NTxEngine.CURRENT_VERSION), betaLarge.binaryVersions());

        NTxTemplateFilter filter = NTxTemplateFilter.of(templates.toArray(new NTxTemplateInfo[0]));
        assertEquals("medium", filter.selectOne("alpha").get().layout());
        assertEquals("large", filter.selectOne("beta").get().layout());
        assertEquals("small", filter.selectOne("alpha:small").get().layout());
    }

    @Test
    void repositoryLayoutsAvoidReadingThemeFiles(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("repo");
        writeRepository(repo, HEADER + "\n"
                + "{alpha, \"1.0\", \"1.2.0.0\", [small, medium], medium}\n");
        Path version = repo.resolve("alpha/v1.0");
        Files.createDirectories(version.resolve("theme"));
        Files.createDirectories(version.resolve("templates/small"));
        Files.createDirectories(version.resolve("templates/medium"));
        // intentionally no ntexup-theme.tson: the index is enough

        List<NTxTemplateInfo> templates = load(repo);
        assertEquals(2, templates.size());
        assertTrue(find(templates, "alpha", "medium").recommended());
    }

    @Test
    void derivedRepositoryIndexIsPreferred(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("repo");
        writeRepository(repo, HEADER + "\n"
                + "{alpha, \"1.0\", \"1.2.0.0\", [], null}\n"
                + "{beta, \"1.0\", \"1.2.0.0\", [], null}\n");
        Files.writeString(repo.resolve("ntexup-repository-" + NTxEngine.CURRENT_VERSION + ".tson"),
                HEADER + "\n"
                        + "{alpha, \"1.0\", \"1.2.0.0\", [small, medium, large], medium}\n");
        writeTableTheme(repo, "alpha", "v1.0", "1.2.0.0", "medium",
                "small", "medium", "large");
        writeTableTheme(repo, "beta", "v1.0", "1.2.0.0", "medium",
                "small", "medium", "large");

        List<NTxTemplateInfo> templates = load(repo);
        assertEquals(3, templates.size());
        assertTrue(templates.stream().allMatch(t -> "alpha".equals(t.name())));
    }

    @Test
    void themeLevelMetadataIsUsedAsFallback(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("repo");
        writeRepository(repo, HEADER + "\n"
                + "{gamma, \"1.0\", \"1.2.0.0\", [], null}\n");
        Path version = repo.resolve("gamma/v1.0");
        Files.createDirectories(version.resolve("theme"));
        Files.createDirectories(version.resolve("templates/small"));
        Files.writeString(repo.resolve("gamma/ntexup-theme.tson"),
                HEADER + "\n"
                        + "{gamma, \"1.0\", \"1.2.0.0\", [small], small}\n");

        List<NTxTemplateInfo> templates = load(repo);
        assertEquals(1, templates.size());
        assertTrue(find(templates, "gamma", "small").recommended());
        assertEquals("1.0", find(templates, "gamma", "small").version());
    }

    @Test
    void builderMigratesLegacyThemeMetadataToTables(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("repo");
        // legacy metadata is accepted once, then rewritten by the builder
        writeLegacyTheme(repo, "alpha", "v1.0",
                "template(version:\"1.0\", binaries:\"1.2.0.0\", recommended:\"medium\")",
                "small", "medium", "large");

        assertTrue(new RepoBuilderTool(new SilentNTxLogger()).buildRepository(NPath.of(repo.toString())));

        String repository = Files.readString(repo.resolve("ntexup-repository.tson"));
        assertTrue(repository.contains(HEADER), repository);
        assertTrue(repository.contains("{alpha, \"1.0\", \"1.2.0.0\", [small, medium, large], medium}"), repository);

        String derived = Files.readString(repo.resolve("ntexup-repository-1.2.0.0.tson"));
        assertTrue(derived.contains(HEADER), derived);
        assertTrue(derived.contains("{alpha, \"1.0\", \"1.2.0.0\", [small, medium, large], medium}"), derived);

        String meta = Files.readString(repo.resolve("alpha/v1.0/ntexup-theme.tson"));
        assertTrue(meta.contains(HEADER), meta);
        assertTrue(meta.contains("{alpha, \"1.0\", \"1.2.0.0\", [small, medium, large], medium}"), meta);

        List<NTxTemplateInfo> templates = load(repo);
        assertEquals(3, templates.size());
        assertTrue(find(templates, "alpha", "medium").recommended());
    }

    @Test
    void builderWritesOneIndexPerBinaryVersionAndRemovesStaleOnes(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("repo");
        writeTableTheme(repo, "alpha", "v1.0", "1.2.0.0", "small", "small");
        writeTableTheme(repo, "beta", "v1.0", "1.1.0.0", "small", "small");
        Files.writeString(repo.resolve("ntexup-repository-0.8.6.0.tson"), "stale");
        Files.writeString(repo.resolve("ndoc-repository-1.2.0.0.tson"), "legacy");

        assertTrue(new RepoBuilderTool(new SilentNTxLogger()).buildRepository(NPath.of(repo.toString())));

        String main = Files.readString(repo.resolve("ntexup-repository.tson"));
        assertTrue(main.contains("{alpha,"), main);
        assertTrue(main.contains("{beta,"), main);

        String index12 = Files.readString(repo.resolve("ntexup-repository-1.2.0.0.tson"));
        assertTrue(index12.contains("{alpha,"), index12);
        assertFalse(index12.contains("{beta,"), index12);

        String index11 = Files.readString(repo.resolve("ntexup-repository-1.1.0.0.tson"));
        assertTrue(index11.contains("{beta,"), index11);
        assertFalse(index11.contains("{alpha,"), index11);

        assertFalse(Files.exists(repo.resolve("ntexup-repository-0.8.6.0.tson")));
        assertFalse(Files.exists(repo.resolve("ndoc-repository-1.2.0.0.tson")));

        List<NTxTemplateInfo> templates = load(repo);
        assertEquals(1, templates.size());
        assertEquals("alpha", templates.get(0).name());
    }

    @Test
    void builderSortsRowsByNameAndSemanticVersion(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("repo");
        writeTableTheme(repo, "beta", "v1.0", "1.2.0.0", "small", "small");
        writeTableTheme(repo, "alpha", "v1.10", "1.2.0.0", "small", "small");
        writeTableTheme(repo, "alpha", "v1.9", "1.2.0.0", "small", "small");
        writeTableTheme(repo, "alpha", "v2.0", "1.2.0.0", "small", "small");

        assertTrue(new RepoBuilderTool(new SilentNTxLogger()).buildRepository(NPath.of(repo.toString())));

        String main = Files.readString(repo.resolve("ntexup-repository.tson"));
        int v19 = main.indexOf("{alpha, \"1.9\"");
        int v110 = main.indexOf("{alpha, \"1.10\"");
        int v20 = main.indexOf("{alpha, \"2.0\"");
        int beta = main.indexOf("{beta,");
        assertTrue(v19 >= 0 && v19 < v110, main);
        assertTrue(v110 < v20, main);
        assertTrue(v20 < beta, main);
    }

    private static void writeRepository(Path repo, String content) throws Exception {
        Files.createDirectories(repo);
        Files.writeString(repo.resolve("ntexup-repository.tson"), content);
    }

    private static void writeTableTheme(Path repo, String theme, String version,
                                        String binaries, String recommended, String... layouts) throws Exception {
        Path versionFolder = createThemeFolders(repo, theme, version, layouts);
        Files.writeString(versionFolder.resolve("ntexup-theme.tson"),
                HEADER + "\n"
                        + "{" + theme + ", \"" + versionNumber(version) + "\", \"" + binaries + "\", "
                        + layoutsValue(layouts) + ", " + (recommended == null ? "null" : recommended) + "}\n");
    }

    private static void writeLegacyTheme(Path repo, String theme, String version,
                                         String meta, String... layouts) throws Exception {
        Path versionFolder = createThemeFolders(repo, theme, version, layouts);
        Files.writeString(versionFolder.resolve("ntexup-theme.tson"), meta);
    }

    private static Path createThemeFolders(Path repo, String theme, String version, String... layouts) throws Exception {
        Path versionFolder = repo.resolve(theme).resolve(version);
        Files.createDirectories(versionFolder.resolve("theme"));
        for (String layout : layouts) {
            Files.createDirectories(versionFolder.resolve("templates").resolve(layout));
        }
        return versionFolder;
    }

    private static String layoutsValue(String... layouts) {
        return layouts.length == 0 ? "[]" : "[" + String.join(", ", layouts) + "]";
    }

    private static String versionNumber(String version) {
        return version.startsWith("v") ? version.substring(1) : version;
    }

    private static List<NTxTemplateInfo> load(Path repo) {
        return new NTxTemplateInfoLoader().loadTemplateInfo("test", NPath.of(repo.toString()), new SilentNTxLogger());
    }

    private static NTxTemplateInfo find(List<NTxTemplateInfo> templates, String name, String layout) {
        return templates.stream()
                .filter(t -> name.equals(t.name()) && layout.equals(t.layout()))
                .findFirst()
                .orElseThrow(() -> new AssertionError("missing " + name + ":" + layout));
    }
}
