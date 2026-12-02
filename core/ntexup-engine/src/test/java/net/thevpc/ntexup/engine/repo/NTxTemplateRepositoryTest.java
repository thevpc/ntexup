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
    @BeforeAll
    static void nuts() {
        Nuts.require();
    }

    @Test
    void repositoryIndexesVersionAndThemeDeclaresLayouts(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("repo");
        writeRepository(repo,
                "theme(name:\"alpha\", version:\"1.0\", binaries:\"1.2.0.0\")\n"
                        + "theme(name:\"beta\", version:\"2.0\", binaries:\"1.2.0.0\")\n");
        writeTheme(repo, "alpha", "v1.0",
                "theme(name:\"alpha\", version:\"1.0\", binaries:\"1.2.0.0\", layouts:[\"small\",\"medium\",\"large\"], recommended:\"medium\")",
                "small", "medium", "large");
        writeTheme(repo, "beta", "v2.0",
                "theme(layouts:[\"small\", \"large\"], recommended:\"large\")",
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
        writeRepository(repo,
                "{name, version, binaries, layouts, recommended}\n"
                        + "{alpha, \"1.0\", \"1.2.0.0\", [small, medium], medium}\n");
        Path version = repo.resolve("alpha/v1.0");
        Files.createDirectories(version.resolve("theme"));
        Files.createDirectories(version.resolve("templates/small"));
        Files.createDirectories(version.resolve("templates/medium"));
        // intentionally no ntexup-theme.tson: the repository index is enough

        List<NTxTemplateInfo> templates = load(repo);
        assertEquals(2, templates.size());
        assertTrue(find(templates, "alpha", "medium").recommended());
    }

    @Test
    void derivedRepositoryIndexIsPreferred(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("repo");
        writeRepository(repo,
                "theme(name:\"alpha\", version:\"1.0\", binaries:\"1.2.0.0\")\n"
                        + "theme(name:\"beta\", version:\"1.0\", binaries:\"1.2.0.0\")\n");
        Files.writeString(repo.resolve("ntexup-repository-" + NTxEngine.CURRENT_VERSION + ".tson"),
                "{name, version, binaries, layouts, recommended}\n"
                        + "{alpha, \"1.0\", \"1.2.0.0\", [small, medium, large], medium}\n");
        writeTheme(repo, "alpha", "v1.0",
                "theme(layouts:[\"small\",\"medium\",\"large\"], recommended:\"medium\")",
                "small", "medium", "large");
        writeTheme(repo, "beta", "v1.0",
                "theme(layouts:[\"small\",\"medium\",\"large\"], recommended:\"medium\")",
                "small", "medium", "large");

        List<NTxTemplateInfo> templates = load(repo);
        assertEquals(3, templates.size());
        assertTrue(templates.stream().allMatch(t -> "alpha".equals(t.name())));
    }

    @Test
    void themeLevelMetadataIsUsedAsFallback(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("repo");
        writeRepository(repo, "theme(\"gamma\")\n");
        Path version = repo.resolve("gamma/v1.0");
        Files.createDirectories(version.resolve("theme"));
        Files.createDirectories(version.resolve("templates/small"));
        Files.writeString(repo.resolve("gamma/ntexup-theme.tson"),
                "theme(version:\"1.0\", layouts:[\"small\"], recommended:\"small\")\n");

        List<NTxTemplateInfo> templates = load(repo);
        assertEquals(1, templates.size());
        assertTrue(find(templates, "gamma", "small").recommended());
        assertEquals("1.0", find(templates, "gamma", "small").version());
    }

    @Test
    void legacyFlatRepositoryStillLoads(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("repo");
        writeRepository(repo,
                "template(name:\"legacy\", layout:\"small\", version:\"1.0\", binaries:\"1.2.0.0\")\n"
                        + "template(name:\"legacy\", layout:\"medium\", version:\"1.0\", binaries:\"1.2.0.0\", recommended)\n");
        Files.createDirectories(repo.resolve("legacy/v1.0/templates/small"));
        Files.createDirectories(repo.resolve("legacy/v1.0/templates/medium"));
        Files.createDirectories(repo.resolve("legacy/v1.0/theme"));

        List<NTxTemplateInfo> templates = load(repo);
        assertEquals(2, templates.size());
        assertTrue(find(templates, "legacy", "medium").recommended());
    }

    @Test
    void builderWritesSimplifiedRepositoryAndThemeMetadata(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("repo");
        writeTheme(repo, "alpha", "v1.0",
                "template(version:\"1.0\", binaries:\"1.2.0.0\", recommended:\"medium\")",
                "small", "medium", "large");

        assertTrue(new RepoBuilderTool(new SilentNTxLogger()).buildRepository(NPath.of(repo.toString())));

        String repository = Files.readString(repo.resolve("ntexup-repository.tson"));
        assertTrue(repository.contains("{name, version, binaries, layouts, recommended}"), repository);
        assertTrue(repository.contains("{alpha, \"1.0\", \"1.2.0.0\", [small, medium, large], medium}"), repository);

        String derived = Files.readString(repo.resolve("ntexup-repository-1.2.0.0.tson"));
        assertTrue(derived.contains("{name, version, binaries, layouts, recommended}"), derived);
        assertTrue(derived.contains("{alpha, \"1.0\", \"1.2.0.0\", [small, medium, large], medium}"), derived);

        String meta = Files.readString(repo.resolve("alpha/v1.0/ntexup-theme.tson"));
        assertTrue(meta.contains("layouts: [small, medium, large]"), meta);
        assertTrue(meta.contains("recommended: \"medium\""), meta);
        assertTrue(meta.contains("binaries: \"1.2.0.0\""), meta);

        List<NTxTemplateInfo> templates = load(repo);
        assertEquals(3, templates.size());
        assertTrue(find(templates, "alpha", "medium").recommended());
    }

    @Test
    void builderWritesOneIndexPerBinaryVersionAndRemovesStaleOnes(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("repo");
        writeTheme(repo, "alpha", "v1.0",
                "theme(version:\"1.0\", binaries:\"1.2.0.0\", layouts:[\"small\"], recommended:\"small\")",
                "small");
        writeTheme(repo, "beta", "v1.0",
                "theme(version:\"1.0\", binaries:\"1.1.0.0\", layouts:[\"small\"], recommended:\"small\")",
                "small");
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
        writeTheme(repo, "beta", "v1.0",
                "theme(version:\"1.0\", binaries:\"1.2.0.0\", layouts:[small], recommended:small)",
                "small");
        writeTheme(repo, "alpha", "v1.10",
                "theme(version:\"1.10\", binaries:\"1.2.0.0\", layouts:[small], recommended:small)",
                "small");
        writeTheme(repo, "alpha", "v1.9",
                "theme(version:\"1.9\", binaries:\"1.2.0.0\", layouts:[small], recommended:small)",
                "small");
        writeTheme(repo, "alpha", "v2.0",
                "theme(version:\"2.0\", binaries:\"1.2.0.0\", layouts:[small], recommended:small)",
                "small");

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

    private static void writeTheme(Path repo, String theme, String version, String meta, String... layouts) throws Exception {
        Path versionFolder = repo.resolve(theme).resolve(version);
        Files.createDirectories(versionFolder.resolve("theme"));
        for (String layout : layouts) {
            Files.createDirectories(versionFolder.resolve("templates").resolve(layout));
        }
        Files.writeString(versionFolder.resolve("ntexup-theme.tson"), meta);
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
