package net.thevpc.ntexup.extension.chart;

import java.util.ArrayList;
import java.util.List;

/** Small CSV reader: comma or semicolon separated, double quotes, a header row. */
final class CsvData {
    final List<String> header = new ArrayList<>();
    final List<List<String>> rows = new ArrayList<>();

    static CsvData parse(String text) {
        CsvData d = new CsvData();
        List<List<String>> all = new ArrayList<>();
        char sep = text.indexOf(';') >= 0 && text.indexOf(',') < 0 ? ';' : ',';
        List<String> row = new ArrayList<>();
        StringBuilder cur = new StringBuilder();
        boolean quoted = false;
        for (int i = 0; i < text.length(); i++) {
            char c = text.charAt(i);
            if (quoted) {
                if (c == '"') {
                    if (i + 1 < text.length() && text.charAt(i + 1) == '"') {
                        cur.append('"');
                        i++;
                    } else {
                        quoted = false;
                    }
                } else {
                    cur.append(c);
                }
            } else if (c == '"') {
                quoted = true;
            } else if (c == sep) {
                row.add(cur.toString().strip());
                cur.setLength(0);
            } else if (c == '\n' || c == '\r') {
                if (c == '\r' && i + 1 < text.length() && text.charAt(i + 1) == '\n') {
                    i++;
                }
                row.add(cur.toString().strip());
                cur.setLength(0);
                if (!(row.size() == 1 && row.get(0).isEmpty())) {
                    all.add(row);
                }
                row = new ArrayList<>();
            } else {
                cur.append(c);
            }
        }
        if (cur.length() > 0 || !row.isEmpty()) {
            row.add(cur.toString().strip());
            all.add(row);
        }
        if (!all.isEmpty()) {
            d.header.addAll(all.get(0));
            d.rows.addAll(all.subList(1, all.size()));
        }
        return d;
    }

    String cell(int r, int c) {
        List<String> row = rows.get(r);
        return c < row.size() ? row.get(c) : "";
    }

    double number(int r, int c) {
        try {
            return Double.parseDouble(cell(r, c));
        } catch (NumberFormatException e) {
            return Double.NaN;
        }
    }

    boolean numericColumn(int c) {
        for (int r = 0; r < rows.size(); r++) {
            if (!cell(r, c).isEmpty() && Double.isNaN(number(r, c))) {
                return false;
            }
        }
        return !rows.isEmpty();
    }
}
