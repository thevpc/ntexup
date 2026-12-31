package net.thevpc.ntexup.extension.antennas.phys;

import java.util.ArrayList;
import java.util.List;

/**
 * The shapes of a rectangular microstrip patch antenna, in metres, independent of how they are drawn.
 *
 * <p>The patch lies in the x-y plane with its lower-left corner at the origin: x runs across the width {@code w},
 * y along the length {@code l}, away from the edge the feed reaches. z is up: ground, substrate of thickness
 * {@code h}, copper. All the builders of this class are deterministic and have no drawing code.
 */
public final class PatchGeometry {

    public enum Feed {
        /** a feed line running into a notch cut in the patch edge */
        INSET,
        /** a feed line meeting the middle of the edge */
        EDGE,
        /** a quarter-wave transformer between the feed line and the edge */
        TRANSFORMER,
        /** a coaxial probe through the substrate: no line */
        PROBE;

        public static Feed parse(String s) {
            if (s == null) {
                return INSET;
            }
            switch (s.trim().toLowerCase().replace('_', '-')) {
                case "edge":
                    return EDGE;
                case "transformer":
                case "quarter-wave":
                case "qw":
                    return TRANSFORMER;
                case "probe":
                case "coax":
                    return PROBE;
                default:
                    return INSET;
            }
        }
    }

    /** an axis-aligned rectangle {x0, y0, x1, y1} */
    public static final class Rect {
        public final double x0, y0, x1, y1;

        public Rect(double x0, double y0, double x1, double y1) {
            this.x0 = Math.min(x0, x1);
            this.y0 = Math.min(y0, y1);
            this.x1 = Math.max(x0, x1);
            this.y1 = Math.max(y0, y1);
        }

        public double width() {
            return x1 - x0;
        }

        public double height() {
            return y1 - y0;
        }
    }

    // ---- the design
    public final double w, l, h, er, tand;
    /** copper thickness */
    public final double t;
    public final Feed feed;
    public final double feedW, feedL;
    /** depth of the notch, width of the notch (feed + 2 gaps), gap on each side of the line */
    public final double insetDepth, insetW, gap;
    /** transformer line width and length (quarter-wave feed) */
    public final double trW, trL;
    /** probe position (x across, y from the feed edge) and diameter */
    public final double probeX, probeY, probeD;
    /** length cut off two opposite corners (circular polarisation), 0 for none */
    public final double trim;
    /** centred slot in the patch: width across, length along; 0 for none */
    public final double slotW, slotL;

    // ---- derived shapes
    /** the patch outline, counter-clockwise, with notch and truncated corners */
    public final List<double[]> outline;
    /** feed lines (the transformer, then the 50 ohm line) as rectangles; empty for a probe */
    public final List<Rect> feedLines;
    public final Rect substrate;
    public final Rect ground;
    public final Rect slot;

    private PatchGeometry(Builder b) {
        this.w = b.w;
        this.l = b.l;
        this.h = b.h;
        this.er = b.er;
        this.tand = b.tand;
        this.t = b.t;
        this.feed = b.feed;
        this.feedW = b.feedW;
        this.insetDepth = b.feed == Feed.INSET ? Math.min(b.insetDepth, b.l * 0.9) : 0;
        this.gap = b.gap;
        this.insetW = b.feed == Feed.INSET ? (b.insetW > 0 ? Math.max(b.insetW, b.feedW + 1e-9) : b.feedW + 2 * b.gap) : 0;
        this.trW = b.trW;
        this.trL = b.trL;
        this.feedL = b.feed == Feed.PROBE ? 0 : Math.max(b.feedL, b.feed == Feed.TRANSFORMER ? b.trL * 1.5 : 0);
        this.probeX = b.probeX;
        this.probeY = b.probeY;
        this.probeD = b.probeD;
        this.trim = Math.max(0, Math.min(b.trim, Math.min(b.w, b.l) * 0.45));

        double cx = w / 2.0;
        List<double[]> p = new ArrayList<>();
        p.add(trim > 0 ? new double[]{trim, 0} : new double[]{0, 0});
        if (this.insetDepth > 0 && insetW > 0) {
            p.add(new double[]{cx - insetW / 2, 0});
            p.add(new double[]{cx - insetW / 2, insetDepth});
            p.add(new double[]{cx + insetW / 2, insetDepth});
            p.add(new double[]{cx + insetW / 2, 0});
        }
        p.add(new double[]{w, 0});
        if (trim > 0) {
            p.add(new double[]{w, l - trim});
            p.add(new double[]{w - trim, l});
        } else {
            p.add(new double[]{w, l});
        }
        p.add(new double[]{0, l});
        if (trim > 0) {
            p.add(new double[]{0, trim});
        }
        this.outline = List.copyOf(p);

        List<Rect> lines = new ArrayList<>();
        double fwHalf = feedW / 2.0;
        switch (feed) {
            case INSET:
                lines.add(new Rect(cx - fwHalf, -feedL, cx + fwHalf, insetDepth));
                break;
            case EDGE:
                lines.add(new Rect(cx - fwHalf, -feedL, cx + fwHalf, 0));
                break;
            case TRANSFORMER:
                lines.add(new Rect(cx - trW / 2, -trL, cx + trW / 2, 0));
                lines.add(new Rect(cx - fwHalf, -feedL, cx + fwHalf, -trL));
                break;
            default:
                break;
        }
        this.feedLines = List.copyOf(lines);

        double margin = Math.max(0.2 * w, 6 * h);
        double sx0 = -margin, sx1 = w + margin;
        double sy0 = feed == Feed.PROBE ? -margin : -feedL;
        double sy1 = l + margin;
        this.substrate = new Rect(sx0, sy0, sx1, sy1);
        double gw = b.gndW > 0 ? b.gndW : substrate.width();
        double gl = b.gndL > 0 ? b.gndL : substrate.height();
        double gcx = (substrate.x0 + substrate.x1) / 2, gcy = (substrate.y0 + substrate.y1) / 2;
        this.ground = new Rect(gcx - gw / 2, gcy - gl / 2, gcx + gw / 2, gcy + gl / 2);
        this.slotW = b.slotW;
        this.slotL = b.slotL;
        this.slot = (slotW > 0 && slotL > 0)
                ? new Rect(cx - slotW / 2, l * 0.58 - slotL / 2, cx + slotW / 2, l * 0.58 + slotL / 2)
                : null;
    }

    /** Area of the patch copper (the outline, without the slot). */
    public double patchArea() {
        double a = 0;
        for (int i = 0; i < outline.size(); i++) {
            double[] p = outline.get(i);
            double[] q = outline.get((i + 1) % outline.size());
            a += p[0] * q[1] - q[0] * p[1];
        }
        a = Math.abs(a) / 2.0;
        return slot == null ? a : a - slot.width() * slot.height();
    }

    public static Builder builder() {
        return new Builder();
    }

    /** Defaults come from the first-order design formulas for {@code freq}, {@code er}, {@code h}. */
    public static final class Builder {
        double w, l, h, er, tand = 0.02, t = 35e-6;
        Feed feed = Feed.INSET;
        double feedW, feedL, insetDepth, insetW, gap, trW, trL, probeX, probeY, probeD, trim, slotW, slotL, gndW, gndL;

        /** Sizes the patch for a frequency; each {@code set...} afterwards overrides one dimension. */
        public Builder design(double freq, double er, double h) {
            this.er = er;
            this.h = h;
            this.w = PatchAntennaMath.width(freq, er);
            this.l = PatchAntennaMath.length(freq, er, h, this.w);
            return this;
        }

        public Builder width(double v) {
            this.w = v;
            return this;
        }

        public Builder length(double v) {
            this.l = v;
            return this;
        }

        public Builder substrate(double er, double h, double tand) {
            this.er = er;
            this.h = h;
            this.tand = tand;
            return this;
        }

        public Builder copper(double t) {
            this.t = t;
            return this;
        }

        public Builder feed(Feed f) {
            this.feed = f;
            return this;
        }

        public Builder feedLine(double width, double length) {
            this.feedW = width;
            this.feedL = length;
            return this;
        }

        public Builder inset(double depth, double width, double gap) {
            this.insetDepth = depth;
            this.insetW = width;
            this.gap = gap;
            return this;
        }

        public Builder transformer(double width, double length) {
            this.trW = width;
            this.trL = length;
            return this;
        }

        public Builder probe(double x, double y, double d) {
            this.probeX = x;
            this.probeY = y;
            this.probeD = d;
            return this;
        }

        public Builder trim(double v) {
            this.trim = v;
            return this;
        }

        public Builder slot(double width, double length) {
            this.slotW = width;
            this.slotL = length;
            return this;
        }

        public Builder ground(double width, double length) {
            this.gndW = width;
            this.gndL = length;
            return this;
        }

        /** Fills every dimension that was not given with a first-order default. */
        public PatchGeometry build() {
            if (feedW <= 0) {
                feedW = w * 0.08;
            }
            if (gap <= 0) {
                gap = w * 0.04;
            }
            if (insetDepth <= 0) {
                insetDepth = PatchAntennaMath.insetDepth(l, er);
            }
            if (feedL <= 0) {
                feedL = l * 0.35;
            }
            if (trW <= 0) {
                trW = feedW * 0.45;
            }
            if (trL <= 0) {
                // a quarter of the guided wavelength of the transformer line, taken at the patch's frequency
                trL = PatchAntennaMath.C0 / (4 * PatchAntennaMath.resonantFrequency(w, l, h, er)
                        * Math.sqrt(PatchAntennaMath.eeff(trW, h, er)));
            }
            if (probeD <= 0) {
                probeD = Math.max(h * 0.75, w * 0.03);
            }
            if (probeY <= 0) {
                probeY = PatchAntennaMath.insetDepth(l, er);
            }
            return new PatchGeometry(this);
        }
    }
}
