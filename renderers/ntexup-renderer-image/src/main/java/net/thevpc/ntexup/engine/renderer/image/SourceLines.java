package net.thevpc.ntexup.engine.renderer.image;

import net.thevpc.nuts.io.NPath;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Best effort source lines. The parser does not keep positions, so a component is located by what it says about
 * itself: a {@code name: "x"} declaration, else its text literal. Only a unique match counts; anything ambiguous or
 * unreadable gives no line rather than a wrong one.
 */
final class SourceLines {
    private final Map<String, List<String>> files = new HashMap<>();

    Integer find(NPath file, String name, String text) {
        if (file == null) {
            return null;
        }
        List<String> lines = files.computeIfAbsent(file.toString(), k -> {
            try {
                return List.of(file.readString().split("\\R", -1));
            } catch (RuntimeException e) {
                return List.of();
            }
        });
        if (name != null && !name.isEmpty()) {
            Pattern p = Pattern.compile("\\bname\\s*:\\s*[\"']" + Pattern.quote(name) + "[\"']");
            Integer line = unique(lines, p);
            if (line != null) {
                return line;
            }
        }
        if (text != null && !text.isBlank()) {
            Pattern p = Pattern.compile("[\"']" + Pattern.quote(text) + "[\"']");
            return unique(lines, p);
        }
        return null;
    }

    private static Integer unique(List<String> lines, Pattern p) {
        List<Integer> hits = new ArrayList<>();
        for (int i = 0; i < lines.size(); i++) {
            if (p.matcher(lines.get(i)).find()) {
                hits.add(i + 1);
            }
        }
        return hits.size() == 1 ? hits.get(0) : null;
    }
}
