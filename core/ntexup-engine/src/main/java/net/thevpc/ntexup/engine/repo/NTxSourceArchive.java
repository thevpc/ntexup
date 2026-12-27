package net.thevpc.ntexup.engine.repo;

import net.thevpc.nuts.io.NPath;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

/**
 * Writes a source archive (a plain zip under a {@code .zip}, {@code .ntxb} or
 * {@code .ntxn} name) with deterministic entry order and timestamps.
 *
 * <p>The archive contains the project files as they are on disk: {@code .git}
 * and the top-level {@code target/} build folder are skipped, and the archive
 * being written is never included in itself.</p>
 */
public final class NTxSourceArchive {
    /** the earliest DOS timestamp, used for every entry (timezone independent) */
    private static final LocalDateTime FIXED_TIME = LocalDateTime.of(1980, 1, 1, 0, 0);

    private NTxSourceArchive() {
    }

    /**
     * Writes {@code projectRoot} to {@code output}.
     *
     * @return the number of file entries in the archive (even when {@code dry})
     */
    public static int write(NPath projectRoot, NPath output, boolean dry) {
        if (projectRoot == null || output == null) {
            throw new IllegalArgumentException("source and output are required");
        }
        if (!projectRoot.isDirectory()) {
            throw new IllegalArgumentException("source archive needs a project folder: " + projectRoot);
        }
        Path root = projectRoot.toPath().orNull();
        Path out = output.toAbsolute().toPath().orNull();
        if (root == null) {
            throw new IllegalArgumentException("cannot resolve source folder: " + projectRoot);
        }
        if (out == null) {
            // the output does not exist yet; its absolute spelling is enough to
            // keep it out of the archive
            out = java.nio.file.Paths.get(output.toAbsolute().toString());
        }
        root = root.toAbsolutePath().normalize();
        out = out.toAbsolutePath().normalize();

        List<Path> files = collect(root, out);
        if (dry) {
            return files.size();
        }

        output.mkParentDirs();
        try (OutputStream raw = Files.newOutputStream(out);
             ZipOutputStream zip = new ZipOutputStream(raw, StandardCharsets.UTF_8)) {
            for (Path file : files) {
                String name = root.relativize(file).toString().replace('\\', '/');
                ZipEntry entry = new ZipEntry(name);
                entry.setTimeLocal(FIXED_TIME);
                zip.putNextEntry(entry);
                Files.copy(file, zip);
                zip.closeEntry();
            }
        } catch (IOException ex) {
            throw new IllegalStateException("unable to write source archive " + output + " : " + ex.getMessage(), ex);
        }
        return files.size();
    }

    private static List<Path> collect(Path root, Path out) {
        List<Path> files = new ArrayList<>();
        try (Stream<Path> stream = Files.walk(root)) {
            stream.filter(Files::isRegularFile)
                    .filter(p -> !isExcluded(root, p, out))
                    .forEach(files::add);
        } catch (IOException ex) {
            throw new IllegalStateException("unable to list source folder " + root + " : " + ex.getMessage(), ex);
        }
        files.sort(Comparator.comparing(p -> root.relativize(p).toString().replace('\\', '/')));
        return files;
    }

    private static boolean isExcluded(Path root, Path file, Path out) {
        Path relative = root.relativize(file);
        if (relative.getNameCount() > 0) {
            String first = relative.getName(0).toString();
            if (Objects.equals(first, ".git") || Objects.equals(first, "target")) {
                return true;
            }
        }
        return file.toAbsolutePath().normalize().equals(out);
    }
}
