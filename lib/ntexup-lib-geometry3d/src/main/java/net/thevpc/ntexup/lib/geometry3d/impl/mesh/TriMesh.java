package net.thevpc.ntexup.lib.geometry3d.impl.mesh;

import java.util.ArrayList;
import java.util.List;

/**
 * A bag of triangles, each three corners of {x, y, z}, with an optional shared tag (the paint of the face it came
 * from). Generators for common solids, a signed volume, bounding box and transforms. Triangles of closed solids
 * are counter clockwise seen from outside (positive {@link #volume()}), which the boolean operations need.
 * <p>Axes follow the library: y is up.</p>
 */
public final class TriMesh {
    public final List<double[]> tris = new ArrayList<>();
    public final List<Object> tags = new ArrayList<>();

    public int size() {
        return tris.size();
    }

    public TriMesh add(double[] a, double[] b, double[] c) {
        return add(a, b, c, null);
    }

    public TriMesh add(double[] a, double[] b, double[] c, Object tag) {
        tris.add(new double[]{a[0], a[1], a[2], b[0], b[1], b[2], c[0], c[1], c[2]});
        tags.add(tag);
        return this;
    }

    /** Adds a quad as two triangles (a, b, c, d counter clockwise). */
    public TriMesh quad(double[] a, double[] b, double[] c, double[] d) {
        add(a, b, c);
        return add(a, c, d);
    }

    public TriMesh addAll(TriMesh o) {
        for (int i = 0; i < o.size(); i++) {
            tris.add(o.tris.get(i).clone());
            tags.add(o.tags.get(i));
        }
        return this;
    }

    public TriMesh setTag(Object tag) {
        for (int i = 0; i < tags.size(); i++) {
            tags.set(i, tag);
        }
        return this;
    }

    /** Signed volume (divergence theorem); positive for a closed mesh with outward counter clockwise faces. */
    public double volume() {
        double v = 0;
        for (double[] t : tris) {
            double cx = t[4] * t[8] - t[5] * t[7];
            double cy = t[5] * t[6] - t[3] * t[8];
            double cz = t[3] * t[7] - t[4] * t[6];
            v += t[0] * cx + t[1] * cy + t[2] * cz;
        }
        return v / 6.0;
    }

    /** {minX, minY, minZ, maxX, maxY, maxZ}; zeros for an empty mesh. */
    public double[] bounds() {
        if (tris.isEmpty()) {
            return new double[6];
        }
        double[] b = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (double[] t : tris) {
            for (int i = 0; i < 9; i += 3) {
                for (int k = 0; k < 3; k++) {
                    b[k] = Math.min(b[k], t[i + k]);
                    b[k + 3] = Math.max(b[k + 3], t[i + k]);
                }
            }
        }
        return b;
    }

    public TriMesh translate(double dx, double dy, double dz) {
        for (double[] t : tris) {
            for (int i = 0; i < 9; i += 3) {
                t[i] += dx;
                t[i + 1] += dy;
                t[i + 2] += dz;
            }
        }
        return this;
    }

    public TriMesh scale(double sx, double sy, double sz) {
        for (double[] t : tris) {
            for (int i = 0; i < 9; i += 3) {
                t[i] *= sx;
                t[i + 1] *= sy;
                t[i + 2] *= sz;
            }
        }
        if (sx * sy * sz < 0) {
            flip();
        }
        return this;
    }

    /** Reverses the orientation of every triangle. */
    public TriMesh flip() {
        for (double[] t : tris) {
            double x = t[3], y = t[4], z = t[5];
            t[3] = t[6];
            t[4] = t[7];
            t[5] = t[8];
            t[6] = x;
            t[7] = y;
            t[8] = z;
        }
        return this;
    }

    /** Centres the mesh on the origin and scales it so its largest side is {@code size}. */
    public TriMesh fit(double size) {
        double[] b = bounds();
        double ext = Math.max(b[3] - b[0], Math.max(b[4] - b[1], b[5] - b[2]));
        double cx = (b[0] + b[3]) / 2, cy = (b[1] + b[4]) / 2, cz = (b[2] + b[5]) / 2;
        translate(-cx, -cy, -cz);
        if (ext > 0) {
            double s = size / ext;
            for (double[] t : tris) {
                for (int i = 0; i < 9; i++) {
                    t[i] *= s;
                }
            }
        }
        return this;
    }

    // ---------------------------------------------------------------- solids

    private static double[] p(double x, double y, double z) {
        return new double[]{x, y, z};
    }

    /** Axis aligned box with its centre at (cx, cy, cz). */
    public static TriMesh box(double cx, double cy, double cz, double w, double h, double d) {
        double x0 = cx - w / 2, x1 = cx + w / 2, y0 = cy - h / 2, y1 = cy + h / 2, z0 = cz - d / 2, z1 = cz + d / 2;
        TriMesh m = new TriMesh();
        m.quad(p(x0, y0, z1), p(x1, y0, z1), p(x1, y1, z1), p(x0, y1, z1)); // +z
        m.quad(p(x1, y0, z0), p(x0, y0, z0), p(x0, y1, z0), p(x1, y1, z0)); // -z
        m.quad(p(x1, y0, z1), p(x1, y0, z0), p(x1, y1, z0), p(x1, y1, z1)); // +x
        m.quad(p(x0, y0, z0), p(x0, y0, z1), p(x0, y1, z1), p(x0, y1, z0)); // -x
        m.quad(p(x0, y1, z1), p(x1, y1, z1), p(x1, y1, z0), p(x0, y1, z0)); // +y
        m.quad(p(x0, y0, z0), p(x1, y0, z0), p(x1, y0, z1), p(x0, y0, z1)); // -y
        return m;
    }

    /** Cylinder along y, centred at (cx, cy, cz); {@code rTop} different from {@code rBottom} gives a cone or frustum. */
    public static TriMesh cylinder(double cx, double cy, double cz, double rBottom, double rTop, double height, int segments, boolean capped) {
        int n = Math.max(3, segments);
        double y0 = cy - height / 2, y1 = cy + height / 2;
        TriMesh m = new TriMesh();
        for (int i = 0; i < n; i++) {
            double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
            double c0 = Math.cos(a0), s0 = Math.sin(a0), c1 = Math.cos(a1), s1 = Math.sin(a1);
            double[] b0 = p(cx + rBottom * c0, y0, cz + rBottom * s0), b1 = p(cx + rBottom * c1, y0, cz + rBottom * s1);
            double[] t0 = p(cx + rTop * c0, y1, cz + rTop * s0), t1 = p(cx + rTop * c1, y1, cz + rTop * s1);
            // seen from outside, angles grow clockwise in x,z with y up: b0 -> t0 -> t1 -> b1 is counter clockwise
            if (rTop > 1e-12) {
                m.add(b0, t0, t1);
                if (rBottom > 1e-12) {
                    m.add(b0, t1, b1);
                }
            } else {
                m.add(b0, t0, b1);
            }
            if (capped) {
                if (rTop > 1e-12) {
                    m.add(p(cx, y1, cz), t1, t0);
                }
                if (rBottom > 1e-12) {
                    m.add(p(cx, y0, cz), b0, b1);
                }
            }
        }
        return m;
    }

    public static TriMesh cone(double cx, double cy, double cz, double radius, double height, int segments) {
        return cylinder(cx, cy, cz, radius, 0, height, segments, true);
    }

    /** Torus around y; major radius R of the ring, minor radius r of the tube. */
    public static TriMesh torus(double cx, double cy, double cz, double major, double minor, int ringSegments, int tubeSegments) {
        int n = Math.max(3, ringSegments), k = Math.max(3, tubeSegments);
        double[][][] v = new double[n][k][];
        for (int i = 0; i < n; i++) {
            double a = 2 * Math.PI * i / n;
            for (int j = 0; j < k; j++) {
                double b = 2 * Math.PI * j / k;
                double rr = major + minor * Math.cos(b);
                v[i][j] = p(cx + rr * Math.cos(a), cy + minor * Math.sin(b), cz + rr * Math.sin(a));
            }
        }
        TriMesh m = new TriMesh();
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < k; j++) {
                double[] a = v[i][j], b = v[(i + 1) % n][j], c = v[(i + 1) % n][(j + 1) % k], d = v[i][(j + 1) % k];
                m.add(a, d, c);
                m.add(a, c, b);
            }
        }
        return m;
    }

    /** Flat grid in x,z facing +y. */
    public static TriMesh plane(double cx, double cy, double cz, double w, double d, int divisions) {
        int n = Math.max(1, divisions);
        TriMesh m = new TriMesh();
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                double x0 = cx - w / 2 + w * i / n, x1 = cx - w / 2 + w * (i + 1) / n;
                double z0 = cz - d / 2 + d * j / n, z1 = cz - d / 2 + d * (j + 1) / n;
                m.quad(p(x0, cy, z1), p(x1, cy, z1), p(x1, cy, z0), p(x0, cy, z0));
            }
        }
        return m;
    }

    /** Sphere from a subdivided icosahedron: even triangles, no pinched poles. */
    public static TriMesh icosphere(double cx, double cy, double cz, double radius, int subdivisions) {
        double t = (1 + Math.sqrt(5)) / 2;
        double[][] v = {{-1, t, 0}, {1, t, 0}, {-1, -t, 0}, {1, -t, 0}, {0, -1, t}, {0, 1, t}, {0, -1, -t}, {0, 1, -t}, {t, 0, -1}, {t, 0, 1}, {-t, 0, -1}, {-t, 0, 1}};
        int[][] f = {{0, 11, 5}, {0, 5, 1}, {0, 1, 7}, {0, 7, 10}, {0, 10, 11}, {1, 5, 9}, {5, 11, 4}, {11, 10, 2}, {10, 7, 6}, {7, 1, 8},
                {3, 9, 4}, {3, 4, 2}, {3, 2, 6}, {3, 6, 8}, {3, 8, 9}, {4, 9, 5}, {2, 4, 11}, {6, 2, 10}, {8, 6, 7}, {9, 8, 1}};
        List<double[][]> faces = new ArrayList<>();
        for (int[] fi : f) {
            faces.add(new double[][]{unit(v[fi[0]]), unit(v[fi[1]]), unit(v[fi[2]])});
        }
        for (int s = 0; s < Math.max(0, Math.min(5, subdivisions)); s++) {
            List<double[][]> next = new ArrayList<>();
            for (double[][] fc : faces) {
                double[] ab = unit(mid(fc[0], fc[1])), bc = unit(mid(fc[1], fc[2])), ca = unit(mid(fc[2], fc[0]));
                next.add(new double[][]{fc[0], ab, ca});
                next.add(new double[][]{fc[1], bc, ab});
                next.add(new double[][]{fc[2], ca, bc});
                next.add(new double[][]{ab, bc, ca});
            }
            faces = next;
        }
        TriMesh m = new TriMesh();
        for (double[][] fc : faces) {
            m.add(sc(fc[0], radius, cx, cy, cz), sc(fc[1], radius, cx, cy, cz), sc(fc[2], radius, cx, cy, cz));
        }
        if (m.volume() < 0) {
            m.flip();
        }
        return m;
    }

    private static double[] unit(double[] a) {
        double l = Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]);
        return new double[]{a[0] / l, a[1] / l, a[2] / l};
    }

    private static double[] mid(double[] a, double[] b) {
        return new double[]{(a[0] + b[0]) / 2, (a[1] + b[1]) / 2, (a[2] + b[2]) / 2};
    }

    private static double[] sc(double[] u, double r, double cx, double cy, double cz) {
        return new double[]{cx + u[0] * r, cy + u[1] * r, cz + u[2] * r};
    }

    /** Capsule along y: a cylinder with a hemisphere on each end ({@code height} is the length of the straight part). */
    public static TriMesh capsule(double cx, double cy, double cz, double radius, double height, int segments) {
        int n = Math.max(6, segments);
        int rings = Math.max(3, n / 4);
        List<double[]> profile = new ArrayList<>();
        // profile (radius, y) from the bottom pole up to the top pole
        for (int i = 0; i <= rings; i++) {
            double a = -Math.PI / 2 + (Math.PI / 2) * i / rings;
            profile.add(new double[]{radius * Math.cos(a), cy - height / 2 + radius * Math.sin(a)});
        }
        for (int i = 0; i <= rings; i++) {
            double a = (Math.PI / 2) * i / rings;
            profile.add(new double[]{radius * Math.cos(a), cy + height / 2 + radius * Math.sin(a)});
        }
        return lathe(cx, cz, profile, n);
    }

    /** Surface of revolution around y: profile points are (radius, y), bottom to top. */
    public static TriMesh lathe(double cx, double cz, List<double[]> profile, int segments) {
        int n = Math.max(3, segments);
        TriMesh m = new TriMesh();
        for (int s = 0; s + 1 < profile.size(); s++) {
            double[] a = profile.get(s), b = profile.get(s + 1);
            for (int i = 0; i < n; i++) {
                double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
                double[] p00 = p(cx + a[0] * Math.cos(a0), a[1], cz + a[0] * Math.sin(a0));
                double[] p01 = p(cx + a[0] * Math.cos(a1), a[1], cz + a[0] * Math.sin(a1));
                double[] p10 = p(cx + b[0] * Math.cos(a0), b[1], cz + b[0] * Math.sin(a0));
                double[] p11 = p(cx + b[0] * Math.cos(a1), b[1], cz + b[0] * Math.sin(a1));
                if (a[0] > 1e-12 && b[0] > 1e-12) {
                    m.add(p00, p10, p11);
                    m.add(p00, p11, p01);
                } else if (a[0] <= 1e-12 && b[0] > 1e-12) {
                    m.add(p00, p10, p11);
                } else if (b[0] <= 1e-12 && a[0] > 1e-12) {
                    m.add(p00, p10, p01);
                }
            }
        }
        // make sure the orientation is outward for a solid profile
        if (m.size() > 0 && m.volume() < 0) {
            m.flip();
        }
        return m;
    }

    /** Flat ring in x,z facing +y. */
    public static TriMesh ring(double cx, double cy, double cz, double inner, double outer, int segments) {
        int n = Math.max(3, segments);
        TriMesh m = new TriMesh();
        for (int i = 0; i < n; i++) {
            double a0 = 2 * Math.PI * i / n, a1 = 2 * Math.PI * (i + 1) / n;
            double[] i0 = p(cx + inner * Math.cos(a0), cy, cz + inner * Math.sin(a0)), i1 = p(cx + inner * Math.cos(a1), cy, cz + inner * Math.sin(a1));
            double[] o0 = p(cx + outer * Math.cos(a0), cy, cz + outer * Math.sin(a0)), o1 = p(cx + outer * Math.cos(a1), cy, cz + outer * Math.sin(a1));
            m.add(i0, o1, o0);
            m.add(i0, i1, o1);
        }
        return m;
    }

    /** Prism: the simple polygon (x, z pairs) extruded along y from {@code y} to {@code y + depth}. */
    public static TriMesh extrude(double[][] poly, double y, double depth) {
        int n = poly.length;
        TriMesh m = new TriMesh();
        if (n < 3) {
            return m;
        }
        double area = 0;
        for (int i = 0; i < n; i++) {
            double[] a = poly[i], b = poly[(i + 1) % n];
            area += a[0] * b[1] - b[0] * a[1];
        }
        double[][] pts = poly.clone();
        if (area < 0) { // make it counter clockwise in x,z
            pts = new double[n][];
            for (int i = 0; i < n; i++) {
                pts[i] = poly[n - 1 - i];
            }
        }
        List<int[]> cap = earClip(pts);
        for (int[] t : cap) {
            // top faces +y: (x,z) counter clockwise seen from -y is clockwise seen from +y, so reverse for the top
            m.add(p(pts[t[0]][0], y + depth, pts[t[0]][1]), p(pts[t[2]][0], y + depth, pts[t[2]][1]), p(pts[t[1]][0], y + depth, pts[t[1]][1]));
            m.add(p(pts[t[0]][0], y, pts[t[0]][1]), p(pts[t[1]][0], y, pts[t[1]][1]), p(pts[t[2]][0], y, pts[t[2]][1]));
        }
        for (int i = 0; i < n; i++) {
            double[] a = pts[i], b = pts[(i + 1) % n];
            m.quad(p(a[0], y, a[1]), p(a[0], y + depth, a[1]), p(b[0], y + depth, b[1]), p(b[0], y, b[1]));
        }
        if (m.volume() < 0) {
            m.flip();
        }
        return m;
    }

    /** Ear clipping of a counter clockwise simple polygon: triangles as index triples. */
    static List<int[]> earClip(double[][] pts) {
        int n = pts.length;
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            idx.add(i);
        }
        List<int[]> out = new ArrayList<>();
        int guard = 0;
        while (idx.size() > 3 && guard++ < n * n) {
            boolean clipped = false;
            for (int i = 0; i < idx.size(); i++) {
                int a = idx.get((i + idx.size() - 1) % idx.size()), b = idx.get(i), c = idx.get((i + 1) % idx.size());
                if (cross(pts[a], pts[b], pts[c]) <= 1e-12) {
                    continue;
                }
                boolean inside = false;
                for (int k : idx) {
                    if (k == a || k == b || k == c) {
                        continue;
                    }
                    if (inTri(pts[k], pts[a], pts[b], pts[c])) {
                        inside = true;
                        break;
                    }
                }
                if (!inside) {
                    out.add(new int[]{a, b, c});
                    idx.remove(i);
                    clipped = true;
                    break;
                }
            }
            if (!clipped) {
                break;
            }
        }
        if (idx.size() == 3) {
            out.add(new int[]{idx.get(0), idx.get(1), idx.get(2)});
        }
        return out;
    }

    private static double cross(double[] a, double[] b, double[] c) {
        return (b[0] - a[0]) * (c[1] - a[1]) - (b[1] - a[1]) * (c[0] - a[0]);
    }

    private static boolean inTri(double[] p, double[] a, double[] b, double[] c) {
        double d1 = cross(a, b, p), d2 = cross(b, c, p), d3 = cross(c, a, p);
        boolean neg = d1 < -1e-12 || d2 < -1e-12 || d3 < -1e-12;
        boolean pos = d1 > 1e-12 || d2 > 1e-12 || d3 > 1e-12;
        return !(neg && pos) && !(neg);
    }
}
