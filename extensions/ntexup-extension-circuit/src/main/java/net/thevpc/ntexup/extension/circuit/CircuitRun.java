package net.thevpc.ntexup.extension.circuit;

import net.thevpc.ntexup.extension.circuit.sim.Simulator;
import net.thevpc.ntexup.extension.circuit.sim.Solution;

/**
 * A simulated circuit and the clock that plays it: {@code play} seconds of the page clock walk through
 * {@code tstop} seconds of circuit time (looping), static output shows the instant {@code staticAt}
 * (a share of {@code tstop}).
 */
final class CircuitRun {
    final CircuitModel model;
    final Solution solution;
    final double tstop;
    final double play;
    final boolean loop;
    final double staticAt;

    CircuitRun(CircuitModel model, double tstop, double dt, double play, boolean loop, double staticAt, boolean startFromZero) {
        this.model = model;
        Simulator sim = new Simulator(model.circuit);
        this.solution = tstop > 0 ? sim.tran(tstop, dt, startFromZero) : sim.dc();
        this.tstop = tstop;
        this.play = Math.max(0.1, play);
        this.loop = loop;
        this.staticAt = staticAt >= 0 ? staticAt : busiest(solution);
    }

    /** Share of the run at which the most current flows through the parts: the instant worth showing in a still. */
    private static double busiest(Solution s) {
        if (s.steps() < 2) {
            return 0;
        }
        double best = -1;
        int at = s.steps() - 1;
        for (int k = 0; k < s.steps(); k++) {
            double sum = 0;
            for (double[][] el : s.pinCurrent) {
                sum += Math.abs(el[0][k]);
            }
            if (sum > best * (1 + 1e-9)) {
                best = sum;
                at = k;
            }
        }
        return s.time[at] / s.time[s.steps() - 1];
    }

    boolean timed() {
        return tstop > 0;
    }

    /** Step index shown at page clock {@code clock} seconds; {@code animate} false gives the static instant. */
    int stepAt(double clock, boolean animate) {
        if (!timed()) {
            return 0;
        }
        double frac;
        if (!animate) {
            frac = staticAt;
        } else if (loop) {
            frac = (clock % play) / play;
        } else {
            frac = Math.min(1, clock / play);
        }
        return solution.indexAt(frac * tstop);
    }

    /** Circuit time at a step. */
    double timeAt(int step) {
        return solution.time[Math.max(0, Math.min(step, solution.steps() - 1))];
    }
}
