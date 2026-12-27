package net.thevpc.ntexup.lib.geometry3d.impl;

import java.awt.image.BufferedImage;

/**
 * A small CPU rasterizer: z-buffered triangles shaded per pixel (flat or interpolated normals, one ambient term,
 * directional and point lights, Blinn-Phong highlights), depth-tested lines, translucent triangles, and a box
 * filter that resolves the supersampled buffer to an image with a transparent background. Pure Java, no GPU,
 * deterministic: the same scene always gives the same pixels.
 *
 * <p>Coordinates are those of the supersampled buffer (x right, y down); {@code z} is camera-space depth with larger
 * values nearer the camera, as in the rest of the 3D library.</p>
 */
public final class SoftRaster {
    /** One corner of a triangle. */
    public static final class Vertex {
        public double x, y, z;
        /** camera-space normal (unit), facing the camera */
        public double nx, ny, nz;
        /** camera-space position, for point lights and highlights */
        public double cx, cy, cz;
        /** 1 / w for perspective-correct interpolation (1 for orthographic) */
        public double invW = 1;
    }

    /** How a pixel gets its colour. */
    public interface Shader {
        /** @return packed ARGB; normal and position are camera-space, already interpolated */
        int shade(double nx, double ny, double nz, double px, double py, double pz);
    }

    private final int w;
    private final int h;
    private final int ss;
    private final int[] color;
    private final double[] depth;
    private final boolean[] written;

    public SoftRaster(int width, int height, int supersample) {
        this.ss = Math.max(1, supersample);
        this.w = Math.max(1, width) * ss;
        this.h = Math.max(1, height) * ss;
        this.color = new int[w * h];
        this.depth = new double[w * h];
        this.written = new boolean[w * h];
        java.util.Arrays.fill(depth, Double.NEGATIVE_INFINITY);
    }

    public int supersample() {
        return ss;
    }

    public int bufferWidth() {
        return w;
    }

    public int bufferHeight() {
        return h;
    }

    /** Depth at a buffer pixel (negative infinity when nothing was drawn there). */
    public double depthAt(int x, int y) {
        return x < 0 || y < 0 || x >= w || y >= h ? Double.POSITIVE_INFINITY : depth[y * w + x];
    }

    /**
     * Fills a triangle.
     *
     * @param opaque true: writes depth and colour; false: blends over what is there, tests depth, writes no depth
     */
    public void triangle(Vertex a, Vertex b, Vertex c, Shader shader, boolean opaque) {
        double area = (b.x - a.x) * (c.y - a.y) - (b.y - a.y) * (c.x - a.x);
        if (Math.abs(area) < 1e-12) {
            return;
        }
        int minX = (int) Math.max(0, Math.floor(Math.min(a.x, Math.min(b.x, c.x))));
        int maxX = (int) Math.min(w - 1, Math.ceil(Math.max(a.x, Math.max(b.x, c.x))));
        int minY = (int) Math.max(0, Math.floor(Math.min(a.y, Math.min(b.y, c.y))));
        int maxY = (int) Math.min(h - 1, Math.ceil(Math.max(a.y, Math.max(b.y, c.y))));
        double inv = 1.0 / area;
        double eps = -1e-9;
        for (int py = minY; py <= maxY; py++) {
            double sy = py + 0.5;
            for (int px = minX; px <= maxX; px++) {
                double sx = px + 0.5;
                double l0 = ((b.x - sx) * (c.y - sy) - (b.y - sy) * (c.x - sx)) * inv;
                double l1 = ((c.x - sx) * (a.y - sy) - (c.y - sy) * (a.x - sx)) * inv;
                double l2 = 1 - l0 - l1;
                if (l0 < eps || l1 < eps || l2 < eps) {
                    continue;
                }
                double iw = l0 * a.invW + l1 * b.invW + l2 * c.invW;
                if (iw <= 0) {
                    continue;
                }
                double q0 = l0 * a.invW / iw, q1 = l1 * b.invW / iw, q2 = l2 * c.invW / iw;
                double z = q0 * a.z + q1 * b.z + q2 * c.z;
                int idx = py * w + px;
                if (z < depth[idx]) {
                    continue;
                }
                double nx = q0 * a.nx + q1 * b.nx + q2 * c.nx;
                double ny = q0 * a.ny + q1 * b.ny + q2 * c.ny;
                double nz = q0 * a.nz + q1 * b.nz + q2 * c.nz;
                double len = Math.sqrt(nx * nx + ny * ny + nz * nz);
                if (len > 1e-12) {
                    nx /= len;
                    ny /= len;
                    nz /= len;
                }
                int argb = shader.shade(nx, ny, nz,
                        q0 * a.cx + q1 * b.cx + q2 * c.cx, q0 * a.cy + q1 * b.cy + q2 * c.cy, q0 * a.cz + q1 * b.cz + q2 * c.cz);
                if (opaque) {
                    color[idx] = argb | 0xFF000000;
                    depth[idx] = z;
                    written[idx] = true;
                } else {
                    color[idx] = blend(color[idx], written[idx], argb);
                    written[idx] = true;
                }
            }
        }
    }

    /** A thick line tested against the depth buffer (a small bias lets edges lie on their own faces). */
    public void line(double x0, double y0, double z0, double x1, double y1, double z1, double width, int argb, double bias) {
        double dx = x1 - x0, dy = y1 - y0;
        int steps = (int) Math.ceil(Math.max(Math.abs(dx), Math.abs(dy)));
        steps = Math.max(1, steps);
        double r = Math.max(0.5, width / 2);
        for (int i = 0; i <= steps; i++) {
            double t = (double) i / steps;
            double x = x0 + dx * t, y = y0 + dy * t, z = z0 + (z1 - z0) * t + bias;
            int ix0 = (int) Math.floor(x - r + 0.5), ix1 = (int) Math.floor(x + r - 0.5);
            int iy0 = (int) Math.floor(y - r + 0.5), iy1 = (int) Math.floor(y + r - 0.5);
            for (int py = iy0; py <= iy1; py++) {
                for (int px = ix0; px <= ix1; px++) {
                    if (px < 0 || py < 0 || px >= w || py >= h) {
                        continue;
                    }
                    int idx = py * w + px;
                    if (z < depth[idx]) {
                        continue;
                    }
                    color[idx] = (argb >>> 24) == 255 ? argb : blend(color[idx], written[idx], argb);
                    written[idx] = true;
                }
            }
        }
    }

    private static int blend(int dst, boolean hasDst, int src) {
        int sa = src >>> 24;
        if (sa >= 255 || !hasDst) {
            return src;
        }
        int da = dst >>> 24;
        double a = sa / 255.0;
        double outA = a + (da / 255.0) * (1 - a);
        if (outA <= 0) {
            return 0;
        }
        int r = (int) Math.round((((src >> 16) & 255) * a + ((dst >> 16) & 255) * (da / 255.0) * (1 - a)) / outA);
        int g = (int) Math.round((((src >> 8) & 255) * a + ((dst >> 8) & 255) * (da / 255.0) * (1 - a)) / outA);
        int b = (int) Math.round(((src & 255) * a + (dst & 255) * (da / 255.0) * (1 - a)) / outA);
        return ((int) Math.round(outA * 255) << 24) | (r << 16) | (g << 8) | b;
    }

    /** Box-filters the supersampled buffer to {@code width x height} (unwritten samples are transparent). */
    public BufferedImage resolve() {
        int ow = w / ss, oh = h / ss;
        BufferedImage img = new BufferedImage(ow, oh, BufferedImage.TYPE_INT_ARGB);
        int n = ss * ss;
        for (int y = 0; y < oh; y++) {
            for (int x = 0; x < ow; x++) {
                long a = 0, r = 0, g = 0, b = 0;
                for (int sy = 0; sy < ss; sy++) {
                    for (int sx = 0; sx < ss; sx++) {
                        int idx = (y * ss + sy) * w + (x * ss + sx);
                        if (!written[idx]) {
                            continue;
                        }
                        int c = color[idx];
                        int ca = c >>> 24;
                        a += ca;
                        r += (long) ((c >> 16) & 255) * ca;
                        g += (long) ((c >> 8) & 255) * ca;
                        b += (long) (c & 255) * ca;
                    }
                }
                if (a == 0) {
                    continue;
                }
                int outA = (int) Math.round((double) a / n);
                int or = (int) Math.round((double) r / a), og = (int) Math.round((double) g / a), ob = (int) Math.round((double) b / a);
                img.setRGB(x, y, (outA << 24) | (or << 16) | (og << 8) | ob);
            }
        }
        return img;
    }
}
