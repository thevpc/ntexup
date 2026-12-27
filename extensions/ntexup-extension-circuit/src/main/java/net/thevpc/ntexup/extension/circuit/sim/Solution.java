package net.thevpc.ntexup.extension.circuit.sim;

/** Result of an analysis: time points, node voltages and per-pin element currents. */
public final class Solution {
    public final Circuit circuit;
    public final double[] time;
    /** voltage[node][step] */
    public final double[][] voltage;
    /** pinCurrent[element][pin][step]: current flowing from the net into the element through that pin */
    public final double[][][] pinCurrent;

    Solution(Circuit c, double[] time, double[][] voltage, double[][][] pinCurrent) {
        this.circuit = c;
        this.time = time;
        this.voltage = voltage;
        this.pinCurrent = pinCurrent;
    }

    public int steps() {
        return time.length;
    }

    /** Index of the step closest to {@code t}. */
    public int indexAt(double t) {
        int lo = 0, hi = time.length - 1;
        while (lo < hi) {
            int mid = (lo + hi) >>> 1;
            if (time[mid] < t) {
                lo = mid + 1;
            } else {
                hi = mid;
            }
        }
        if (lo > 0 && Math.abs(time[lo - 1] - t) <= Math.abs(time[lo] - t)) {
            return lo - 1;
        }
        return lo;
    }

    public double v(String node, int step) {
        return voltage[circuit.node(node)][step];
    }

    public double[] trace(String node) {
        return voltage[circuit.node(node)];
    }

    /** Current through a two-terminal element from its first pin to its second. */
    public double[] current(String element) {
        for (int i = 0; i < circuit.elements.size(); i++) {
            if (circuit.elements.get(i).name.equals(element)) {
                return pinCurrent[i][0];
            }
        }
        throw new IllegalArgumentException("no element " + element);
    }
}
