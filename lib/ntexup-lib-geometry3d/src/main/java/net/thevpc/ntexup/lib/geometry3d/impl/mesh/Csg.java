package net.thevpc.ntexup.lib.geometry3d.impl.mesh;

import java.util.ArrayList;
import java.util.List;

/**
 * Boolean operations on closed triangle meshes (BSP trees, after Evan Wallace's csg.js): union, subtract and
 * intersect. Meshes must be closed with consistently outward faces ({@link TriMesh#volume()} positive). The BSP
 * recursion is deep for big meshes: keep each operand below a few thousand triangles.
 */
public final class Csg {
    private static final double EPS = 1e-6;

    private Csg() {
    }

    private static final class Vec {
        final double x, y, z;

        Vec(double x, double y, double z) {
            this.x = x;
            this.y = y;
            this.z = z;
        }

        Vec minus(Vec o) {
            return new Vec(x - o.x, y - o.y, z - o.z);
        }

        double dot(Vec o) {
            return x * o.x + y * o.y + z * o.z;
        }

        Vec cross(Vec o) {
            return new Vec(y * o.z - z * o.y, z * o.x - x * o.z, x * o.y - y * o.x);
        }

        Vec unit() {
            double l = Math.sqrt(dot(this));
            return l == 0 ? this : new Vec(x / l, y / l, z / l);
        }

        Vec neg() {
            return new Vec(-x, -y, -z);
        }

        Vec lerp(Vec o, double t) {
            return new Vec(x + (o.x - x) * t, y + (o.y - y) * t, z + (o.z - z) * t);
        }
    }

    private static final class Plane {
        Vec n;
        double w;

        Plane(Vec n, double w) {
            this.n = n;
            this.w = w;
        }

        static Plane from(Vec a, Vec b, Vec c) {
            Vec n = b.minus(a).cross(c.minus(a)).unit();
            return new Plane(n, n.dot(a));
        }

        void flip() {
            n = n.neg();
            w = -w;
        }

        void split(Poly poly, List<Poly> coFront, List<Poly> coBack, List<Poly> front, List<Poly> back) {
            final int COPLANAR = 0, FRONT = 1, BACK = 2, SPANNING = 3;
            int type = 0;
            int[] types = new int[poly.v.size()];
            for (int i = 0; i < types.length; i++) {
                double t = n.dot(poly.v.get(i)) - w;
                int ty = t < -EPS ? BACK : t > EPS ? FRONT : COPLANAR;
                type |= ty;
                types[i] = ty;
            }
            switch (type) {
                case COPLANAR -> (n.dot(poly.plane.n) > 0 ? coFront : coBack).add(poly);
                case FRONT -> front.add(poly);
                case BACK -> back.add(poly);
                default -> {
                    List<Vec> f = new ArrayList<>(), b = new ArrayList<>();
                    for (int i = 0; i < poly.v.size(); i++) {
                        int j = (i + 1) % poly.v.size();
                        int ti = types[i], tj = types[j];
                        Vec vi = poly.v.get(i), vj = poly.v.get(j);
                        if (ti != BACK) {
                            f.add(vi);
                        }
                        if (ti != FRONT) {
                            b.add(vi);
                        }
                        if ((ti | tj) == SPANNING) {
                            double t = (w - n.dot(vi)) / n.dot(vj.minus(vi));
                            Vec v = vi.lerp(vj, t);
                            f.add(v);
                            b.add(v);
                        }
                    }
                    if (f.size() >= 3) {
                        front.add(new Poly(f, poly.tag));
                    }
                    if (b.size() >= 3) {
                        back.add(new Poly(b, poly.tag));
                    }
                }
            }
        }
    }

    private static final class Poly {
        final List<Vec> v;
        Plane plane;
        final Object tag;

        Poly(List<Vec> v, Object tag) {
            this.v = v;
            this.tag = tag;
            this.plane = Plane.from(v.get(0), v.get(1), v.get(2));
        }

        void flip() {
            java.util.Collections.reverse(v);
            plane.flip();
        }
    }

    private static final class Node {
        Plane plane;
        Node front, back;
        final List<Poly> polys = new ArrayList<>();

        Node(List<Poly> list) {
            if (list != null) {
                build(list);
            }
        }

        void invert() {
            for (Poly p : polys) {
                p.flip();
            }
            if (plane != null) {
                plane.flip();
            }
            if (front != null) {
                front.invert();
            }
            if (back != null) {
                back.invert();
            }
            Node t = front;
            front = back;
            back = t;
        }

        List<Poly> clip(List<Poly> list) {
            if (plane == null) {
                return new ArrayList<>(list);
            }
            List<Poly> f = new ArrayList<>(), b = new ArrayList<>();
            for (Poly p : list) {
                plane.split(p, f, b, f, b);
            }
            if (front != null) {
                f = front.clip(f);
            }
            b = back != null ? back.clip(b) : new ArrayList<>();
            f.addAll(b);
            return f;
        }

        void clipTo(Node bsp) {
            List<Poly> c = bsp.clip(polys);
            polys.clear();
            polys.addAll(c);
            if (front != null) {
                front.clipTo(bsp);
            }
            if (back != null) {
                back.clipTo(bsp);
            }
        }

        List<Poly> all() {
            List<Poly> r = new ArrayList<>(polys);
            if (front != null) {
                r.addAll(front.all());
            }
            if (back != null) {
                r.addAll(back.all());
            }
            return r;
        }

        void build(List<Poly> list) {
            if (list.isEmpty()) {
                return;
            }
            if (plane == null) {
                Plane p = list.get(0).plane;
                plane = new Plane(p.n, p.w);
            }
            List<Poly> f = new ArrayList<>(), b = new ArrayList<>();
            for (Poly p : list) {
                plane.split(p, polys, polys, f, b);
            }
            if (!f.isEmpty()) {
                if (front == null) {
                    front = new Node(null);
                }
                front.build(f);
            }
            if (!b.isEmpty()) {
                if (back == null) {
                    back = new Node(null);
                }
                back.build(b);
            }
        }
    }

    private static List<Poly> polys(TriMesh m) {
        List<Poly> out = new ArrayList<>();
        for (int i = 0; i < m.size(); i++) {
            double[] t = m.tris.get(i);
            Vec a = new Vec(t[0], t[1], t[2]), b = new Vec(t[3], t[4], t[5]), c = new Vec(t[6], t[7], t[8]);
            if (b.minus(a).cross(c.minus(a)).dot(new Vec(1, 1, 1)) == 0 && b.minus(a).cross(c.minus(a)).unit().dot(new Vec(1, 0, 0)) == 0
                    && b.minus(a).cross(c.minus(a)).unit().dot(new Vec(0, 1, 0)) == 0 && b.minus(a).cross(c.minus(a)).unit().dot(new Vec(0, 0, 1)) == 0) {
                continue; // degenerate
            }
            List<Vec> v = new ArrayList<>();
            v.add(a);
            v.add(b);
            v.add(c);
            out.add(new Poly(v, m.tags.get(i)));
        }
        return out;
    }

    private static TriMesh toMesh(List<Poly> list) {
        TriMesh m = new TriMesh();
        for (Poly p : list) {
            for (int i = 1; i + 1 < p.v.size(); i++) {
                Vec a = p.v.get(0), b = p.v.get(i), c = p.v.get(i + 1);
                if (b.minus(a).cross(c.minus(a)).dot(b.minus(a).cross(c.minus(a))) < 1e-18) {
                    continue;
                }
                m.add(new double[]{a.x, a.y, a.z}, new double[]{b.x, b.y, b.z}, new double[]{c.x, c.y, c.z}, p.tag);
            }
        }
        return m;
    }

    public static TriMesh union(TriMesh a, TriMesh b) {
        Node na = new Node(polys(a)), nb = new Node(polys(b));
        na.clipTo(nb);
        nb.clipTo(na);
        nb.invert();
        nb.clipTo(na);
        nb.invert();
        na.build(nb.all());
        return toMesh(na.all());
    }

    public static TriMesh subtract(TriMesh a, TriMesh b) {
        Node na = new Node(polys(a)), nb = new Node(polys(b));
        na.invert();
        na.clipTo(nb);
        nb.clipTo(na);
        nb.invert();
        nb.clipTo(na);
        nb.invert();
        na.build(nb.all());
        na.invert();
        return toMesh(na.all());
    }

    public static TriMesh intersect(TriMesh a, TriMesh b) {
        Node na = new Node(polys(a)), nb = new Node(polys(b));
        na.invert();
        nb.clipTo(na);
        nb.invert();
        na.clipTo(nb);
        nb.clipTo(na);
        na.build(nb.all());
        na.invert();
        return toMesh(na.all());
    }
}
