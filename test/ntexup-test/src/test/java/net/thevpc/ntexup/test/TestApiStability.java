package net.thevpc.ntexup.test;

import org.junit.jupiter.api.Test;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * COMPAT-02: the classes the external extensions use (see {@code documentation/developer-guide/api-stability.md})
 * keep every public method they had. {@code external-api-classes.txt} lists the classes; {@code external-api-signatures.txt}
 * is the snapshot of their public methods. A method may be added, never removed or changed without a shim.
 * Refresh the snapshot, after a deliberate change, with {@code -Dntexup.api.update=true}.
 */
class TestApiStability {
    private static final Path SNAPSHOT = Path.of("src/test/resources/external-api-signatures.txt");

    private static List<String> classNames() throws Exception {
        try (var in = TestApiStability.class.getResourceAsStream("/external-api-classes.txt")) {
            return Arrays.stream(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n"))
                    .map(String::trim).filter(x -> !x.isEmpty()).collect(Collectors.toList());
        }
    }

    private static String signature(Class<?> c, Method m) {
        return c.getName() + "#" + m.getName() + "(" + Arrays.stream(m.getParameterTypes()).map(Class::getName).collect(Collectors.joining(",")) + ")" + m.getReturnType().getName();
    }

    private static TreeSet<String> current() throws Exception {
        TreeSet<String> all = new TreeSet<>();
        for (String name : classNames()) {
            Class<?> c = Class.forName(name);
            all.add("class " + name);
            for (Method m : c.getMethods()) {
                if (Modifier.isPublic(m.getModifiers()) && m.getDeclaringClass() != Object.class) {
                    all.add(signature(c, m));
                }
            }
        }
        return all;
    }

    @Test
    void everyListedClassStillExistsWithItsPublicMethods() throws Exception {
        TreeSet<String> now = current();
        if (Boolean.getBoolean("ntexup.api.update")) {
            Files.write(SNAPSHOT, String.join("\n", now).concat("\n").getBytes(StandardCharsets.UTF_8));
            return;
        }
        List<String> expected;
        try (var in = TestApiStability.class.getResourceAsStream("/external-api-signatures.txt")) {
            expected = Arrays.stream(new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\n")).filter(x -> !x.isBlank()).collect(Collectors.toList());
        }
        List<String> missing = new ArrayList<>();
        for (String s : expected) {
            if (!now.contains(s)) {
                missing.add(s);
            }
        }
        assertTrue(missing.isEmpty(), "removed or changed API used by external extensions (add a shim or update the snapshot on purpose): " + missing);
    }
}
