package net.thevpc.ntexup.test;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Guards against new direct property reads in production code. A renderer that calls
 * {@code node.getPropertyValue(..)} bypasses roles, classes and scoped rules; styleable
 * appearance must go through {@code ctx.computePropertyValue(..)}.
 * <p>
 * The accepted reads (authored content, geometry data, compiler bookkeeping, see
 * documentation/todo/presentation-engine/style-reads.md) are recorded per file in
 * {@code style-direct-reads.txt}. A new file, or more reads in a known file, fails the test.
 * To accept a read after review, run with {@code -Dntexup.updateStyleReads=true} and commit the file.
 */
class TestStyleDirectReads {
    private static final Pattern READ = Pattern.compile("\\.(getPropertyValue|getProperty|ofProp)\\(");
    private static final String BASELINE = "style-direct-reads.txt";

    @Test
    void noUnreviewedDirectReadsOfNodeProperties() throws IOException {
        Path root = repositoryRoot();
        Map<String, Integer> actual = scan(root);
        if (Boolean.getBoolean("ntexup.updateStyleReads")) {
            writeBaseline(root, actual);
            return;
        }
        Map<String, Integer> accepted = readBaseline();
        List<String> problems = new ArrayList<>();
        actual.forEach((file, count) -> {
            int allowed = accepted.getOrDefault(file, 0);
            if (count > allowed) {
                problems.add(file + ": " + count + " direct reads, " + allowed + " reviewed");
            }
        });
        assertTrue(problems.isEmpty(), "New direct property reads found. Styleable appearance must be read with "
                + "ctx.computePropertyValue(..) so roles, classes and scoped rules apply. If the new read is authored "
                + "content, geometry data or bookkeeping, accept it by running this test with "
                + "-Dntexup.updateStyleReads=true and commit " + BASELINE + ".\n" + String.join("\n", problems));
    }

    private static Map<String, Integer> scan(Path root) throws IOException {
        Map<String, Integer> counts = new TreeMap<>();
        try (Stream<Path> files = Files.walk(root)) {
            for (Path file : (Iterable<Path>) files.filter(Files::isRegularFile)::iterator) {
                String rel = root.relativize(file).toString().replace('\\', '/');
                if (!rel.endsWith(".java") || !rel.contains("/src/main/") || rel.contains("/target/")
                        || rel.startsWith("test/") || rel.startsWith("app/") || rel.startsWith("tutorials/")) {
                    continue;
                }
                int count = 0;
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    String t = line.trim();
                    if (t.startsWith("//") || t.startsWith("*") || t.startsWith("/*")) {
                        continue;
                    }
                    if (READ.matcher(line).find()) {
                        count++;
                    }
                }
                if (count > 0) {
                    counts.put(rel, count);
                }
            }
        }
        return counts;
    }

    private static Map<String, Integer> readBaseline() throws IOException {
        Map<String, Integer> accepted = new TreeMap<>();
        try (InputStream in = TestStyleDirectReads.class.getResourceAsStream("/" + BASELINE)) {
            assertTrue(in != null, BASELINE + " is missing; generate it with -Dntexup.updateStyleReads=true");
            for (String line : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")) {
                if (line.isBlank() || line.startsWith("#")) {
                    continue;
                }
                int eq = line.lastIndexOf('=');
                accepted.put(line.substring(0, eq).trim(), Integer.parseInt(line.substring(eq + 1).trim()));
            }
        }
        return accepted;
    }

    private static void writeBaseline(Path root, Map<String, Integer> actual) throws IOException {
        StringBuilder sb = new StringBuilder("# Reviewed direct property reads per production file (see TestStyleDirectReads).\n");
        actual.forEach((file, count) -> sb.append(file).append('=').append(count).append('\n'));
        Files.writeString(root.resolve("test/ntexup-test/src/test/resources/" + BASELINE), sb.toString());
    }

    private static Path repositoryRoot() {
        Path dir = Paths.get("").toAbsolutePath();
        while (dir != null && !Files.isDirectory(dir.resolve("core/ntexup-engine"))) {
            dir = dir.getParent();
        }
        assertTrue(dir != null, "cannot locate the engine repository root from " + Paths.get("").toAbsolutePath());
        return dir;
    }
}
