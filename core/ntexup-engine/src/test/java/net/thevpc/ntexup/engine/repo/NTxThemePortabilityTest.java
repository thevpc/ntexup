package net.thevpc.ntexup.engine.repo;

import net.thevpc.ntexup.api.engine.NTxCompiledDocument;
import net.thevpc.ntexup.engine.impl.DefaultNTxEngine;
import net.thevpc.ntexup.engine.impl.NTxCompiledDocumentImpl;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NTxThemePortabilityTest {
    @BeforeAll
    static void nuts() {
        Nuts.require();
    }

    @Test
    void themeResolvesFromInlineRepositoryAndNormalizes(@TempDir Path tempDir) throws Exception {
        Path repo = tempDir.resolve("theme-repo");
        Path themeDir = repo.resolve("mytheme").resolve("v1.0").resolve("theme");
        Files.createDirectories(themeDir);
        Files.writeString(themeDir.resolve("mytheme.ntx"),
                "styles { page { background: \"#ffffff\" } }\n"
                        + "@define cover-slide() { page { text(\"Cover from theme\") } }\n");

        Path project = tempDir.resolve("project");
        Files.createDirectories(project);
        Files.writeString(project.resolve("main.ntx"),
                "theme-repositories(local: \"" + slash(repo) + "\")\n"
                        + "theme(\"mytheme:medium#1.0\")\n"
                        + "cover-slide()\n"
                        + "page { text(\"Hello portable\") }\n");

        DefaultNTxEngine engine = new DefaultNTxEngine();
        NTxCompiledDocument doc = engine.loadDocument(NPath.of(project.toString()));
        NTxCompiledDocumentImpl impl = (NTxCompiledDocumentImpl) doc;
        assertTrue(impl.isSuccessfullyLoaded());
        assertEquals(2, doc.pages().size());
        assertEquals(1, impl.getUsedThemes().size());
        assertEquals("mytheme", impl.getUsedThemes().get(0).themeId().name());
        assertEquals("local", impl.getUsedThemes().get(0).repositoryName());

        NTxPortabilityTool tool = new NTxPortabilityTool();
        assertFalse(tool.check(engine, NPath.of(project.toString())).isPortable());
        NTxPortabilityTool.NormalizeResult result = tool.normalize(engine, NPath.of(project.toString()), null);
        assertEquals(1, result.copied().size());
        assertTrue(Files.isRegularFile(project.resolve("themes/mytheme/v1.0/theme/mytheme.ntx")));
        String main = Files.readString(project.resolve("main.ntx"));
        assertTrue(main.contains("theme(\"@local/mytheme:medium#1.0\")"), main);
        assertTrue(main.contains("theme-repositories(local: \"./themes\")"), main);
        assertTrue(tool.check(engine, NPath.of(project.toString())).isPortable());
    }

    @Test
    void normalizeCopiesIncludesAndAssetsToAnotherFolder(@TempDir Path tempDir) throws Exception {
        Path shared = tempDir.resolve("shared");
        Files.createDirectories(shared);
        Files.writeString(shared.resolve("part.ntx"),
                "@define external-badge() { text(\"External badge\", at: center) }\n");
        Path externalText = tempDir.resolve("external.txt");
        Files.writeString(externalText, "This text lives outside the project.");

        Path project = tempDir.resolve("project");
        Files.createDirectories(project);
        Files.writeString(project.resolve("main.ntx"),
                "include(\"" + slash(shared) + "\")\n"
                        + "page {\n"
                        + "  external-badge()\n"
                        + "  text(file: \"" + slash(externalText) + "\", at: bottom)\n"
                        + "}\n");

        Path output = tempDir.resolve("portable");
        DefaultNTxEngine engine = new DefaultNTxEngine();
        NTxPortabilityTool tool = new NTxPortabilityTool();
        assertFalse(tool.check(engine, NPath.of(project.toString())).isPortable());
        NTxPortabilityTool.NormalizeResult result = tool.normalize(
                engine, NPath.of(project.toString()), NPath.of(output.toString()));
        assertEquals(2, result.copied().size());
        assertTrue(Files.isRegularFile(output.resolve("imports/shared/part.ntx")));
        assertTrue(Files.isRegularFile(output.resolve("assets/external.txt")));
        String main = Files.readString(output.resolve("main.ntx"));
        assertTrue(main.contains("include(\"imports/shared\")"), main);
        assertTrue(main.contains("text(file: \"assets/external.txt\""), main);
        assertTrue(tool.check(engine, NPath.of(output.toString())).isPortable());

        // a second run must not copy or rewrite anything
        NTxPortabilityTool.NormalizeResult again = tool.normalize(
                engine, NPath.of(output.toString()), null);
        assertTrue(again.copied().isEmpty(), again.copied().toString());
        assertTrue(again.rewritten().isEmpty(), again.rewritten().toString());
    }

    @Test
    void absolutePathInsideProjectIsRewrittenToRelative(@TempDir Path tempDir) throws Exception {
        Path project = tempDir.resolve("project");
        Files.createDirectories(project);
        Path inside = project.resolve("inside.txt");
        Files.writeString(inside, "absolute but local");

        Files.writeString(project.resolve("main.ntx"),
                "page { text(file: \"" + slash(inside) + "\") }\n");

        DefaultNTxEngine engine = new DefaultNTxEngine();
        NTxPortabilityTool tool = new NTxPortabilityTool();
        assertFalse(tool.check(engine, NPath.of(project.toString())).isPortable());
        NTxPortabilityTool.NormalizeResult result = tool.normalize(
                engine, NPath.of(project.toString()), null);
        assertEquals(1, result.rewritten().size());
        String main = Files.readString(project.resolve("main.ntx"));
        assertTrue(main.contains("text(file: \"inside.txt\")"), main);
        assertTrue(tool.check(engine, NPath.of(project.toString())).isPortable());
    }

    private static String slash(Path path) {
        return path.toString().replace('\\', '/');
    }
}
