package net.thevpc.ntexup.test;

import net.thevpc.ntexup.engine.repo.NTxSourceArchive;
import net.thevpc.nuts.Nuts;
import net.thevpc.nuts.io.NPath;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Enumeration;
import java.util.List;
import java.util.TreeSet;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Pins the source archive contract: deterministic bytes, no build/VCS folders,
 * and the archive never includes itself.
 */
public class TestSourceArchive {

    @BeforeAll
    static void init() {
        System.setProperty("java.awt.headless", "true");
        Nuts.require();
    }

    @Test
    public void deterministicAndSkipsGitAndTarget() throws IOException {
        NPath base = tempFolder("source-archive");
        NPath project = base.resolve("project");
        project.mkdirs();
        project.resolve("main.ntx").writeString("page{ text(\"hi\") }\n");
        project.resolve("assets/a.txt").mkParentDirs().writeString("a");
        project.resolve(".git/config").mkParentDirs().writeString("secret");
        project.resolve("target/out.bin").mkParentDirs().writeString("build");

        NPath first = base.resolve("first.zip");
        NPath second = base.resolve("second.zip");
        assertEquals(2, NTxSourceArchive.write(project, first, false));
        assertEquals(2, NTxSourceArchive.write(project, second, false));

        assertArrayEquals(Files.readAllBytes(first.toPath().get()),
                Files.readAllBytes(second.toPath().get()));
        assertEquals(List.of("assets/a.txt", "main.ntx"), names(first));
    }

    @Test
    public void theArchiveNeverContainsItself() throws IOException {
        NPath project = tempFolder("source-archive-self");
        project.mkdirs();
        project.resolve("main.ntx").writeString("page{ text(\"hi\") }\n");
        NPath output = project.resolve("deck.ntxb");

        assertEquals(1, NTxSourceArchive.write(project, output, false));
        assertTrue(output.exists());
        assertEquals(1, NTxSourceArchive.write(project, output, false));
        assertEquals(List.of("main.ntx"), names(output));
    }

    @Test
    public void createsMissingOutputFolder() {
        NPath project = tempFolder("source-archive-missing-parent");
        project.mkdirs();
        project.resolve("main.ntx").writeString("page{ text(\"hi\") }\n");
        NPath output = project.resolve("dist/deck.zip");

        assertEquals(1, NTxSourceArchive.write(project, output, false));
        assertTrue(output.exists());
    }

    @Test
    public void dryRunWritesNothing() {
        NPath project = tempFolder("source-archive-dry");
        project.mkdirs();
        project.resolve("main.ntx").writeString("page{ text(\"hi\") }\n");
        NPath output = project.resolve("deck.zip");

        assertEquals(1, NTxSourceArchive.write(project, output, true));
        assertFalse(output.exists());
    }

    private static List<String> names(NPath zip) throws IOException {
        TreeSet<String> names = new TreeSet<>();
        try (ZipFile file = new ZipFile(zip.toPath().get().toFile())) {
            Enumeration<? extends ZipEntry> entries = file.entries();
            while (entries.hasMoreElements()) {
                names.add(entries.nextElement().getName());
            }
        }
        return new ArrayList<>(names);
    }

    private static NPath tempFolder(String tag) {
        try {
            return NPath.of(Files.createTempDirectory("ntexup-" + tag + "-").toString());
        } catch (IOException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
