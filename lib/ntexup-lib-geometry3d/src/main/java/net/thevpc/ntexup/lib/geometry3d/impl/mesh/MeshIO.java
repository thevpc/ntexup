package net.thevpc.ntexup.lib.geometry3d.impl.mesh;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/** Reads Wavefront OBJ (v, f; polygons are fanned) and STL (ascii or binary) into a {@link TriMesh}. */
public final class MeshIO {
    private MeshIO() {
    }

    /** Detects the format from the content: binary STL has an exact size, ascii STL starts with {@code solid}, else OBJ. */
    public static TriMesh read(byte[] data, String nameHint) {
        String n = nameHint == null ? "" : nameHint.toLowerCase(Locale.ROOT);
        if (n.endsWith(".stl") || looksLikeStl(data)) {
            return readStl(data);
        }
        return readObj(new String(data, StandardCharsets.UTF_8));
    }

    private static boolean looksLikeStl(byte[] d) {
        if (d.length >= 84) {
            long count = ByteBuffer.wrap(d, 80, 4).order(ByteOrder.LITTLE_ENDIAN).getInt() & 0xFFFFFFFFL;
            if (84 + count * 50 == d.length) {
                return true;
            }
        }
        String head = new String(d, 0, Math.min(d.length, 200), StandardCharsets.US_ASCII).stripLeading().toLowerCase(Locale.ROOT);
        return head.startsWith("solid") && head.contains("facet");
    }

    public static TriMesh readObj(String text) {
        List<double[]> v = new ArrayList<>();
        TriMesh m = new TriMesh();
        for (String raw : text.split("\\R")) {
            String line = raw.strip();
            if (line.startsWith("v ")) {
                String[] p = line.substring(2).trim().split("\\s+");
                if (p.length >= 3) {
                    v.add(new double[]{Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2])});
                }
            } else if (line.startsWith("f ")) {
                String[] p = line.substring(2).trim().split("\\s+");
                int[] ix = new int[p.length];
                for (int i = 0; i < p.length; i++) {
                    int idx = Integer.parseInt(p[i].split("/")[0]);
                    ix[i] = idx > 0 ? idx - 1 : v.size() + idx;
                }
                for (int i = 1; i + 1 < ix.length; i++) {
                    m.add(v.get(ix[0]), v.get(ix[i]), v.get(ix[i + 1]));
                }
            }
        }
        return m;
    }

    public static TriMesh readStl(byte[] d) {
        TriMesh m = new TriMesh();
        if (d.length >= 84) {
            long count = ByteBuffer.wrap(d, 80, 4).order(ByteOrder.LITTLE_ENDIAN).getInt() & 0xFFFFFFFFL;
            if (84 + count * 50 == d.length) {
                ByteBuffer b = ByteBuffer.wrap(d).order(ByteOrder.LITTLE_ENDIAN);
                int pos = 84;
                for (long i = 0; i < count; i++) {
                    pos += 12; // normal
                    double[][] t = new double[3][3];
                    for (int k = 0; k < 3; k++) {
                        for (int c = 0; c < 3; c++) {
                            t[k][c] = b.getFloat(pos);
                            pos += 4;
                        }
                    }
                    pos += 2;
                    m.add(t[0], t[1], t[2]);
                }
                return m;
            }
        }
        List<double[]> pts = new ArrayList<>();
        for (String raw : new String(d, StandardCharsets.US_ASCII).split("\\R")) {
            String line = raw.strip();
            if (line.startsWith("vertex")) {
                String[] p = line.substring(6).trim().split("\\s+");
                pts.add(new double[]{Double.parseDouble(p[0]), Double.parseDouble(p[1]), Double.parseDouble(p[2])});
                if (pts.size() == 3) {
                    m.add(pts.get(0), pts.get(1), pts.get(2));
                    pts.clear();
                }
            }
        }
        return m;
    }
}
