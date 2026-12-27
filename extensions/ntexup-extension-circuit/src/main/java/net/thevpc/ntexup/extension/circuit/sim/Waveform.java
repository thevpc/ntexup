package net.thevpc.ntexup.extension.circuit.sim;

/** Value of a source over time. */
public interface Waveform {
    double at(double t);

    static Waveform dc(double v) {
        return t -> v;
    }

    static Waveform sine(double offset, double amplitude, double freq, double phaseDeg) {
        return t -> offset + amplitude * Math.sin(2 * Math.PI * freq * t + Math.toRadians(phaseDeg));
    }

    /** Square wave between {@code low} and {@code high}; the first half of the duty share of each period is high. */
    static Waveform square(double low, double high, double freq, double duty) {
        return t -> {
            if (freq <= 0) {
                return low;
            }
            double p = (t * freq) % 1.0;
            if (p < 0) {
                p += 1;
            }
            return p < duty ? high : low;
        };
    }

    /** Step from {@code v1} to {@code v2} at {@code delay}, with a {@code rise} ramp. */
    static Waveform step(double v1, double v2, double delay, double rise) {
        return t -> {
            if (t <= delay) {
                return v1;
            }
            if (rise <= 0 || t >= delay + rise) {
                return v2;
            }
            return v1 + (v2 - v1) * (t - delay) / rise;
        };
    }

    /** SPICE style pulse. */
    static Waveform pulse(double v1, double v2, double delay, double rise, double fall, double width, double period) {
        return t -> {
            if (t < delay) {
                return v1;
            }
            double p = period > 0 ? (t - delay) % period : t - delay;
            if (p < rise) {
                return rise <= 0 ? v2 : v1 + (v2 - v1) * p / rise;
            }
            if (p < rise + width) {
                return v2;
            }
            if (p < rise + width + fall) {
                return fall <= 0 ? v1 : v2 + (v1 - v2) * (p - rise - width) / fall;
            }
            return v1;
        };
    }
}
