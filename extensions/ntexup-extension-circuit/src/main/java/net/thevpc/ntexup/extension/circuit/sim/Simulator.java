package net.thevpc.ntexup.extension.circuit.sim;

import java.util.Arrays;

/**
 * Modified nodal analysis for teaching-size circuits: DC operating point, transient (trapezoidal integration, Newton
 * iterations for diodes, LEDs, zeners, bipolar and MOS transistors and op-amps) and small-signal AC. Dense matrices,
 * deterministic, no dependencies; meant for up to a few hundred nodes.
 */
public final class Simulator {
    private static final double GMIN = 1e-12;
    private static final double VT = 0.025852;

    private final Circuit c;
    private final int nNodes; // including ground
    private final int[] branchOf; // extra unknown per element, or -1
    private final int size;
    private final double[] junction1;
    private final double[] junction2;
    private boolean limited;
    /** time at which sources and switches are evaluated by {@link #dc()} */
    private double dcTime;

    public Simulator(Circuit circuit) {
        this.c = circuit;
        this.nNodes = circuit.nodeCount();
        this.branchOf = new int[circuit.elements.size()];
        int extra = nNodes - 1;
        for (int i = 0; i < branchOf.length; i++) {
            Element e = circuit.elements.get(i);
            switch (e.type) {
                case VSOURCE, INDUCTOR, OPAMP -> branchOf[i] = extra++;
                case TRANSFORMER -> {
                    branchOf[i] = extra;
                    extra += 2;
                }
                default -> branchOf[i] = -1;
            }
        }
        this.size = extra;
        this.junction1 = new double[circuit.elements.size()];
        this.junction2 = new double[circuit.elements.size()];
    }

    // ---------------------------------------------------------------- DC and transient

    /** Operating point at time 0 (sources evaluated at t = 0, capacitors open, inductors shorted). */
    public Solution dc() {
        double[] x = newton(new double[size], dcTime, 0, null);
        return pack(new double[]{dcTime}, new double[][]{x}, null);
    }

    /**
     * Transient analysis from {@code 0} to {@code tStop} in steps of {@code dt}. With {@code startFromZero} the
     * capacitors start discharged and the inductors without current; otherwise the operating point at t = 0 is used.
     */
    public Solution tran(double tStop, double dt, boolean startFromZero) {
        int steps = (int) Math.ceil(tStop / dt) + 1;
        double[] time = new double[steps];
        double[][] xs = new double[steps][];
        double[] x = startFromZero ? new double[size] : newton(new double[size], 0, 0, null);
        State prev = new State(c.elements.size());
        if (startFromZero) {
            // consistent first point: solve with the capacitors held at 0 V
            x = newton(new double[size], 0, 0, State.zero(c));
        }
        updateState(prev, x, 0, 0, null);
        xs[0] = x.clone();
        for (int k = 1; k < steps; k++) {
            double t = Math.min(tStop, k * dt);
            time[k] = t;
            x = newton(x, t, t - time[k - 1], prev);
            updateState(prev, x, t, t - time[k - 1], prev);
            xs[k] = x.clone();
        }
        return pack(time, xs, null);
    }

    /** Capacitor voltages and currents, inductor currents, carried from one time step to the next. */
    private static final class State {
        final double[] v; // capacitor voltage / inductor voltage
        final double[] i; // capacitor current / inductor current

        State(int n) {
            v = new double[n];
            i = new double[n];
        }

        static State zero(Circuit c) {
            State s = new State(c.elements.size());
            s.dc = true;
            return s;
        }

        boolean dc;
    }

    private void updateState(State st, double[] x, double t, double dt, State prevForCurrent) {
        for (int k = 0; k < c.elements.size(); k++) {
            Element e = c.elements.get(k);
            double va = volt(x, e.pins[0]), vb = e.pins.length > 1 ? volt(x, e.pins[1]) : 0;
            if (e.type == Element.Type.CAPACITOR) {
                double v = va - vb;
                if (dt > 0 && prevForCurrent != null) {
                    double g = 2 * e.value / dt;
                    st.i[k] = g * (v - st.v[k]) - st.i[k];
                } else {
                    st.i[k] = 0;
                }
                st.v[k] = v;
            } else if (e.type == Element.Type.INDUCTOR) {
                st.v[k] = va - vb;
                st.i[k] = x[branchOf[k]];
            }
        }
    }

    private static double volt(double[] x, int node) {
        return node == 0 ? 0 : x[node - 1];
    }

    private double[] newton(double[] guess, double t, double dt, State prev) {
        double[] x = guess.clone();
        double[][] a = new double[size][size];
        double[] b = new double[size];
        for (int iter = 0; iter < 80; iter++) {
            for (double[] row : a) {
                Arrays.fill(row, 0);
            }
            Arrays.fill(b, 0);
            limited = false;
            stampAll(a, b, x, t, dt, prev);
            double[] nx = solve(a, b);
            double worst = 0;
            for (int i = 0; i < size; i++) {
                if (!Double.isFinite(nx[i])) {
                    return x;
                }
                double d = Math.abs(nx[i] - x[i]);
                worst = Math.max(worst, d / (1e-6 + 1e-6 * Math.abs(nx[i])));
            }
            boolean nonlinear = hasNonlinear();
            x = nx;
            if (!nonlinear || (worst < 1 && iter > 0 && !limited)) {
                break;
            }
        }
        return x;
    }

    private boolean hasNonlinear() {
        for (Element e : c.elements) {
            switch (e.type) {
                case DIODE, LED, ZENER, NPN, PNP, NMOS, PMOS, OPAMP -> {
                    return true;
                }
                default -> {
                }
            }
        }
        return false;
    }

    private static void g(double[][] a, int i, int j, double v) {
        if (i > 0 && j > 0) {
            a[i - 1][j - 1] += v;
        }
    }

    private static void cur(double[] b, int i, double v) {
        if (i > 0) {
            b[i - 1] += v;
        }
    }

    private void cond(double[][] a, int p, int q, double gv) {
        g(a, p, p, gv);
        g(a, q, q, gv);
        g(a, p, q, -gv);
        g(a, q, p, -gv);
    }

    private void stampAll(double[][] a, double[] b, double[] x, double t, double dt, State prev) {
        for (int n = 1; n < nNodes; n++) {
            a[n - 1][n - 1] += GMIN;
        }
        for (int k = 0; k < c.elements.size(); k++) {
            Element e = c.elements.get(k);
            int p = e.pins[0], q = e.pins.length > 1 ? e.pins[1] : 0;
            switch (e.type) {
                case RESISTOR, LAMP -> cond(a, p, q, 1.0 / Math.max(1e-9, e.value));
                case POT -> cond(a, p, q, 1.0 / Math.max(1e-9, e.value));
                case CAPACITOR -> {
                    if (prev != null && prev.dc) {
                        // start from zero: hold the capacitor at 0 V for the first point
                        cond(a, p, q, 1e3);
                    } else if (prev == null || dt <= 0) {
                        break; // open at DC
                    } else {
                        double gc = 2 * e.value / dt;
                        cond(a, p, q, gc);
                        double ieq = gc * prev.v[k] + prev.i[k];
                        cur(b, p, ieq);
                        cur(b, q, -ieq);
                    }
                }
                case SWITCH -> cond(a, p, q, e.closedAt(t) ? 1.0 / e.param("ron", 1e-3) : 1.0 / e.param("roff", 1e9));
                case ISOURCE -> {
                    double i = e.wave == null ? e.value : e.wave.at(t);
                    cur(b, p, -i);
                    cur(b, q, i);
                }
                case VSOURCE -> {
                    int br = branchOf[k] + 1;
                    g(a, p, br, 1);
                    g(a, q, br, -1);
                    g(a, br, p, 1);
                    g(a, br, q, -1);
                    b[br - 1] += e.wave == null ? e.value : e.wave.at(t);
                }
                case INDUCTOR -> {
                    int br = branchOf[k] + 1;
                    g(a, p, br, 1);
                    g(a, q, br, -1);
                    g(a, br, p, 1);
                    g(a, br, q, -1);
                    if (prev != null && dt > 0 && !prev.dc) {
                        double r = 2 * e.value / dt;
                        a[br - 1][br - 1] -= r;
                        b[br - 1] += -prev.v[k] - r * prev.i[k];
                    }
                }
                case DIODE, LED, ZENER -> stampDiode(a, b, x, e, k, p, q);
                case NPN, PNP -> stampBjt(a, b, x, e, k);
                case NMOS, PMOS -> stampMos(a, b, x, e);
                case OPAMP -> stampOpAmp(a, b, x, e, branchOf[k] + 1);
                case TRANSFORMER -> stampTransformer(a, b, e, branchOf[k] + 1, prev, dt, k);
                default -> {
                }
            }
        }
    }

    /** SPICE style limiting of a junction voltage step so that the exponential does not overshoot. */
    private double pnjlim(double vnew, double vold, double vt, double vcrit) {
        if (vnew > vcrit && Math.abs(vnew - vold) > 2 * vt) {
            limited = true;
            if (vold > 0) {
                double arg = 1 + (vnew - vold) / vt;
                vnew = arg > 0 ? vold + vt * Math.log(arg) : vcrit;
            } else {
                vnew = vt * Math.log(vnew / vt);
            }
        }
        return vnew;
    }

    private void stampDiode(double[][] a, double[] b, double[] x, Element e, int k, int p, int q) {
        boolean led = e.type == Element.Type.LED;
        double is = e.param("is", led ? 1e-18 : 1e-14);
        double n = e.param("n", led ? 2.0 : 1.0);
        double nvt = n * VT;
        double vcrit = nvt * Math.log(nvt / (Math.sqrt(2) * is));
        double v = pnjlim(volt(x, p) - volt(x, q), junction1[k], nvt, vcrit);
        junction1[k] = v;
        double ex = Math.exp(Math.min(v, 60 * nvt) / nvt);
        double id = is * (ex - 1);
        double gd = is * ex / nvt + GMIN;
        double ieq = id - gd * v;
        if (e.type == Element.Type.ZENER) {
            double vz = e.param("vz", 5.1);
            double vr = pnjlim(-(volt(x, p) - volt(x, q)) - vz, junction2[k], VT, VT * Math.log(VT / (Math.sqrt(2) * is)));
            junction2[k] = vr;
            double exr = Math.exp(Math.min(vr, 60 * VT) / VT);
            double idr = is * (exr - 1);
            double gr = is * exr / VT;
            double ieqr = idr - gr * vr;
            // reverse conduction: current flows from q to p through the breakdown
            g(a, p, p, gr);
            g(a, q, q, gr);
            g(a, p, q, -gr);
            g(a, q, p, -gr);
            cur(b, p, ieqr);
            cur(b, q, -ieqr);
        }
        cond(a, p, q, gd);
        cur(b, p, -ieq);
        cur(b, q, ieq);
    }

    private void stampBjt(double[][] a, double[] b, double[] x, Element e, int k) {
        // pins: c, b, e ; Ebers-Moll transport model
        int nc = e.pins[0], nb = e.pins[1], ne = e.pins[2];
        double sgn = e.type == Element.Type.NPN ? 1 : -1;
        double is = e.param("is", 1e-15), bf = e.param("bf", 100), br = e.param("br", 2);
        double vcrit = VT * Math.log(VT / (Math.sqrt(2) * is));
        double vbe = pnjlim(sgn * (volt(x, nb) - volt(x, ne)), junction1[k], VT, vcrit);
        double vbc = pnjlim(sgn * (volt(x, nb) - volt(x, nc)), junction2[k], VT, vcrit);
        junction1[k] = vbe;
        junction2[k] = vbc;
        double ef = Math.exp(vbe / VT), er = Math.exp(vbc / VT);
        double icc = is * (ef - 1), iec = is * (er - 1);
        double gf = is * ef / VT + GMIN, gr = is * er / VT + GMIN;
        // currents into the pins (NPN orientation): ic = icc - iec - iec/br ; ib = icc/bf + iec/br ; ie = -(ic+ib)
        double ic = icc - iec * (1 + 1 / br);
        double ib = icc / bf + iec / br;
        // derivatives wrt vbe, vbc
        double dic_dvbe = gf, dic_dvbc = -gr * (1 + 1 / br);
        double dib_dvbe = gf / bf, dib_dvbc = gr / br;
        double[] di = {dic_dvbe, dic_dvbc};
        double[] dbb = {dib_dvbe, dib_dvbc};
        // linearize: i = i0 + d/dvbe (vbe - vbe0) + d/dvbc (vbc - vbc0); vbe = s(vb - ve), vbc = s(vb - vc)
        double ic0 = ic - dic_dvbe * vbe - dic_dvbc * vbc;
        double ib0 = ib - dib_dvbe * vbe - dib_dvbc * vbc;
        // stamp currents leaving nodes: node c gets ic*sgn, node b gets ib*sgn, node e gets -(ic+ib)*sgn
        stampTerm(a, b, nc, sgn, dic_dvbe, dic_dvbc, nb, ne, nc, ic0);
        stampTerm(a, b, nb, sgn, dib_dvbe, dib_dvbc, nb, ne, nc, ib0);
        stampTerm(a, b, ne, sgn, -(dic_dvbe + dib_dvbe), -(dic_dvbc + dib_dvbc), nb, ne, nc, -(ic0 + ib0));
    }

    /** Adds the linearised current {@code sgn * (d1 * vbe + d2 * vbc + i0)} flowing out of {@code node}. */
    private void stampTerm(double[][] a, double[] b, int node, double sgn, double d1, double d2, int nb, int ne, int nc, double i0) {
        // vbe = sgn*(vb - ve), vbc = sgn*(vb - vc); out-current = sgn*(d1*vbe + d2*vbc + i0)
        double kb = sgn * sgn * (d1 + d2), ke = -sgn * sgn * d1, kc = -sgn * sgn * d2;
        g(a, node, nb, kb);
        g(a, node, ne, ke);
        g(a, node, nc, kc);
        cur(b, node, -sgn * i0);
    }

    private void stampMos(double[][] a, double[] b, double[] x, Element e) {
        // pins: d, g, s ; level 1 square law
        int nd = e.pins[0], ng = e.pins[1], ns = e.pins[2];
        double sgn = e.type == Element.Type.NMOS ? 1 : -1;
        double k = e.param("k", 2e-3), vth = e.param("vth", 2.0), lambda = e.param("lambda", 0.0);
        double vgs = sgn * (volt(x, ng) - volt(x, ns)), vds = sgn * (volt(x, nd) - volt(x, ns));
        double id, gm, gds;
        if (vgs <= vth) {
            id = 0;
            gm = 0;
            gds = GMIN;
        } else if (vds < vgs - vth) {
            id = k * ((vgs - vth) * vds - vds * vds / 2) * (1 + lambda * vds);
            gm = k * vds;
            gds = k * (vgs - vth - vds) + GMIN;
        } else {
            id = k / 2 * (vgs - vth) * (vgs - vth) * (1 + lambda * vds);
            gm = k * (vgs - vth);
            gds = k / 2 * (vgs - vth) * (vgs - vth) * lambda + GMIN;
        }
        double i0 = id - gm * vgs - gds * vds;
        // current sgn*id leaves node d and enters node s
        g(a, nd, ng, gm);
        g(a, nd, ns, -gm - gds);
        g(a, nd, nd, gds);
        g(a, ns, ng, -gm);
        g(a, ns, ns, gm + gds);
        g(a, ns, nd, -gds);
        cur(b, nd, -sgn * i0);
        cur(b, ns, sgn * i0);
    }

    private void stampOpAmp(double[][] a, double[] b, double[] x, Element e, int br) {
        // pins: out, +, - ; Vout = vsat * tanh(A * (v+ - v-) / vsat), driven through the branch equation
        int no = e.pins[0], np = e.pins[1], nm = e.pins[2];
        double gain = e.param("gain", 1e5), vsat = e.param("vsat", 12);
        double vd = volt(x, np) - volt(x, nm);
        double th = Math.tanh(gain * vd / vsat);
        double vo = vsat * th;
        double dv = gain * (1 - th * th);
        // branch current enters the output node; equation: vo_node - (vo + dv*(vd' - vd)) = 0
        g(a, no, br, 1);
        g(a, br, no, 1);
        g(a, br, np, -dv);
        g(a, br, nm, dv);
        b[br - 1] += vo - dv * vd;
    }

    private void stampTransformer(double[][] a, double[] b, Element e, int br, State prev, double dt, int k) {
        // pins p1, p2, s1, s2 ; ideal turns ratio n = secondary / primary with magnetising inductance ignored
        double n = e.value == 0 ? 1 : e.value;
        int p1 = e.pins[0], p2 = e.pins[1], s1 = e.pins[2], s2 = e.pins[3];
        int ip = br, is = br + 1;
        // v_s = n * v_p ; i_p = -n * i_s  (ideal)
        g(a, p1, ip, 1);
        g(a, p2, ip, -1);
        g(a, s1, is, 1);
        g(a, s2, is, -1);
        // branch ip row: vs - n vp = 0
        g(a, ip, s1, 1);
        g(a, ip, s2, -1);
        g(a, ip, p1, -n);
        g(a, ip, p2, n);
        // branch is row: i_p * n + i_s = 0 ... expressed as n*ip + is = 0
        a[is - 1][ip - 1] += n;
        a[is - 1][is - 1] += 1;
    }

    // ---------------------------------------------------------------- AC

    /**
     * Small-signal frequency response of node {@code out} to the AC magnitude of the sources, at the given
     * frequencies. Nonlinear parts are linearised at the operating point. Returns {magnitude (V), phase (degrees)}
     * per frequency.
     */
    public double[][] ac(String outNode, double[] freqs) {
        // small signal analysis is about the settled circuit: switches in their final state
        dcTime = Double.MAX_VALUE / 4;
        Solution op;
        try {
            op = dc();
        } finally {
            dcTime = 0;
        }
        double[] x0 = new double[size];
        for (int n = 1; n < nNodes; n++) {
            x0[n - 1] = op.voltage[n][0];
        }
        int out = c.node(outNode);
        double[][] result = new double[freqs.length][2];
        for (int fi = 0; fi < freqs.length; fi++) {
            double w = 2 * Math.PI * freqs[fi];
            double[][] re = new double[size][size], im = new double[size][size];
            double[] bre = new double[size], bim = new double[size];
            for (int n = 1; n < nNodes; n++) {
                re[n - 1][n - 1] += GMIN;
            }
            for (int k = 0; k < c.elements.size(); k++) {
                Element e = c.elements.get(k);
                int p = e.pins[0], q = e.pins.length > 1 ? e.pins[1] : 0;
                switch (e.type) {
                    case RESISTOR, LAMP, POT -> cond(re, p, q, 1.0 / Math.max(1e-9, e.value));
                    case CAPACITOR -> cond(im, p, q, w * e.value);
                    case SWITCH -> cond(re, p, q, e.closedAt(Double.MAX_VALUE / 4) ? 1.0 / e.param("ron", 1e-3) : 1.0 / e.param("roff", 1e9));
                    case VSOURCE -> {
                        int br = branchOf[k] + 1;
                        g(re, p, br, 1);
                        g(re, q, br, -1);
                        g(re, br, p, 1);
                        g(re, br, q, -1);
                        double ph = Math.toRadians(e.acPhase);
                        bre[br - 1] += e.acMag * Math.cos(ph);
                        bim[br - 1] += e.acMag * Math.sin(ph);
                    }
                    case ISOURCE -> {
                        double ph = Math.toRadians(e.acPhase);
                        cur(bre, p, -e.acMag * Math.cos(ph));
                        cur(bre, q, e.acMag * Math.cos(ph));
                        cur(bim, p, -e.acMag * Math.sin(ph));
                        cur(bim, q, e.acMag * Math.sin(ph));
                    }
                    case INDUCTOR -> {
                        int br = branchOf[k] + 1;
                        g(re, p, br, 1);
                        g(re, q, br, -1);
                        g(re, br, p, 1);
                        g(re, br, q, -1);
                        g(im, br, br, -w * e.value);
                    }
                    case DIODE, LED, ZENER -> {
                        double is = e.param("is", e.type == Element.Type.LED ? 1e-18 : 1e-14), nn = e.param("n", e.type == Element.Type.LED ? 2.0 : 1.0);
                        double vd = Math.min(volt(x0, p) - volt(x0, q), 0.9);
                        cond(re, p, q, is * Math.exp(vd / (nn * VT)) / (nn * VT) + GMIN);
                    }
                    case NPN, PNP, NMOS, PMOS -> linearAc(re, e, x0);
                    case OPAMP -> {
                        int br = branchOf[k] + 1;
                        double gain = e.param("gain", 1e5), vsat = e.param("vsat", 12);
                        double vd = volt(x0, e.pins[1]) - volt(x0, e.pins[2]);
                        double th = Math.tanh(gain * vd / vsat);
                        double dv = gain * (1 - th * th);
                        g(re, e.pins[0], br, 1);
                        g(re, br, e.pins[0], 1);
                        g(re, br, e.pins[1], -dv);
                        g(re, br, e.pins[2], dv);
                    }
                    default -> {
                    }
                }
            }
            double[] sol = solveComplex(re, im, bre, bim);
            double vr = out == 0 ? 0 : sol[out - 1], vi = out == 0 ? 0 : sol[size + out - 1];
            result[fi][0] = Math.hypot(vr, vi);
            result[fi][1] = Math.toDegrees(Math.atan2(vi, vr));
        }
        return result;
    }

    private void linearAc(double[][] re, Element e, double[] x0) {
        if (e.type == Element.Type.NMOS || e.type == Element.Type.PMOS) {
            int nd = e.pins[0], ng = e.pins[1], ns = e.pins[2];
            double sgn = e.type == Element.Type.NMOS ? 1 : -1;
            double k = e.param("k", 2e-3), vth = e.param("vth", 2.0);
            double vgs = sgn * (volt(x0, ng) - volt(x0, ns)), vds = sgn * (volt(x0, nd) - volt(x0, ns));
            double gm = 0, gds = GMIN;
            if (vgs > vth) {
                gm = vds < vgs - vth ? k * vds : k * (vgs - vth);
                gds = (vds < vgs - vth ? k * (vgs - vth - vds) : 0) + GMIN;
            }
            g(re, nd, ng, gm);
            g(re, nd, ns, -gm - gds);
            g(re, nd, nd, gds);
            g(re, ns, ng, -gm);
            g(re, ns, ns, gm + gds);
            g(re, ns, nd, -gds);
        } else {
            double[][] a = new double[size][size];
            double[] b = new double[size];
            stampBjt(a, b, x0, e, c.elements.indexOf(e));
            for (int i = 0; i < size; i++) {
                for (int j = 0; j < size; j++) {
                    re[i][j] += a[i][j];
                }
            }
        }
    }

    // ---------------------------------------------------------------- linear algebra

    private static double[] solve(double[][] a, double[] b) {
        int n = b.length;
        double[][] m = new double[n][n + 1];
        for (int i = 0; i < n; i++) {
            System.arraycopy(a[i], 0, m[i], 0, n);
            m[i][n] = b[i];
        }
        for (int col = 0; col < n; col++) {
            int piv = col;
            for (int r = col + 1; r < n; r++) {
                if (Math.abs(m[r][col]) > Math.abs(m[piv][col])) {
                    piv = r;
                }
            }
            if (Math.abs(m[piv][col]) < 1e-30) {
                m[piv][col] = 1e-30;
            }
            double[] t = m[col];
            m[col] = m[piv];
            m[piv] = t;
            for (int r = col + 1; r < n; r++) {
                double f = m[r][col] / m[col][col];
                if (f != 0) {
                    for (int cc = col; cc <= n; cc++) {
                        m[r][cc] -= f * m[col][cc];
                    }
                }
            }
        }
        double[] x = new double[n];
        for (int i = n - 1; i >= 0; i--) {
            double s = m[i][n];
            for (int j = i + 1; j < n; j++) {
                s -= m[i][j] * x[j];
            }
            x[i] = s / m[i][i];
        }
        return x;
    }

    /** Solves (re + j im) x = (bre + j bim); returns [real parts..., imaginary parts...]. */
    private static double[] solveComplex(double[][] re, double[][] im, double[] bre, double[] bim) {
        int n = bre.length;
        double[][] a = new double[2 * n][2 * n];
        double[] b = new double[2 * n];
        for (int i = 0; i < n; i++) {
            for (int j = 0; j < n; j++) {
                a[i][j] = re[i][j];
                a[i][j + n] = -im[i][j];
                a[i + n][j] = im[i][j];
                a[i + n][j + n] = re[i][j];
            }
            b[i] = bre[i];
            b[i + n] = bim[i];
        }
        return solve(a, b);
    }

    // ---------------------------------------------------------------- results

    private Solution pack(double[] time, double[][] xs, State unused) {
        int steps = xs.length;
        double[][] v = new double[nNodes][steps];
        for (int s = 0; s < steps; s++) {
            for (int n = 1; n < nNodes; n++) {
                v[n][s] = xs[s][n - 1];
            }
        }
        double[][][] pin = new double[c.elements.size()][][];
        State carry = new State(c.elements.size());
        for (int k = 0; k < c.elements.size(); k++) {
            Element e = c.elements.get(k);
            pin[k] = new double[e.pins.length][steps];
        }
        for (int s = 0; s < steps; s++) {
            double dt = s == 0 ? 0 : time[s] - time[s - 1];
            double t = time[s];
            for (int k = 0; k < c.elements.size(); k++) {
                Element e = c.elements.get(k);
                double[] x = xs[s];
                int p = e.pins[0], q = e.pins.length > 1 ? e.pins[1] : 0;
                double va = volt(x, p), vb = volt(x, q);
                double[] ip = new double[e.pins.length];
                switch (e.type) {
                    case RESISTOR, LAMP, POT -> ip[0] = (va - vb) / Math.max(1e-9, e.value);
                    case SWITCH -> ip[0] = (va - vb) * (e.closedAt(t) ? 1.0 / e.param("ron", 1e-3) : 1.0 / e.param("roff", 1e9));
                    case CAPACITOR -> {
                        if (s > 0) {
                            double gc = 2 * e.value / dt;
                            carry.i[k] = gc * ((va - vb) - carry.v[k]) - carry.i[k];
                        }
                        carry.v[k] = va - vb;
                        ip[0] = carry.i[k];
                    }
                    case INDUCTOR, VSOURCE -> ip[0] = x[branchOf[k]];
                    case ISOURCE -> ip[0] = e.wave == null ? e.value : e.wave.at(t);
                    case DIODE, LED, ZENER -> {
                        double is = e.param("is", e.type == Element.Type.LED ? 1e-18 : 1e-14), n = e.param("n", e.type == Element.Type.LED ? 2.0 : 1.0);
                        double vd = va - vb;
                        ip[0] = is * (Math.exp(Math.min(vd / (n * VT), 80)) - 1);
                        if (e.type == Element.Type.ZENER) {
                            double vz = e.param("vz", 5.1);
                            double vr = -(va - vb) - vz;
                            if (vr > -40 * VT) {
                                ip[0] -= is * (Math.exp(Math.min(vr, 200 * VT) / VT) - 1);
                            }
                        }
                    }
                    case NPN, PNP -> {
                        double sgn = e.type == Element.Type.NPN ? 1 : -1;
                        double is = e.param("is", 1e-15), bf = e.param("bf", 100), br = e.param("br", 2);
                        double vbe = Math.min(sgn * (volt(x, e.pins[1]) - volt(x, e.pins[2])), 0.9), vbc = Math.min(sgn * (volt(x, e.pins[1]) - volt(x, e.pins[0])), 0.9);
                        double icc = is * (Math.exp(vbe / VT) - 1), iec = is * (Math.exp(vbc / VT) - 1);
                        double ic = sgn * (icc - iec * (1 + 1 / br)), ib = sgn * (icc / bf + iec / br);
                        ip[0] = ic;
                        ip[1] = ib;
                        ip[2] = -(ic + ib);
                    }
                    case NMOS, PMOS -> {
                        double sgn = e.type == Element.Type.NMOS ? 1 : -1;
                        double k2 = e.param("k", 2e-3), vth = e.param("vth", 2.0), lambda = e.param("lambda", 0.0);
                        double vgs = sgn * (volt(x, e.pins[1]) - volt(x, e.pins[2])), vds = sgn * (volt(x, e.pins[0]) - volt(x, e.pins[2]));
                        double id = vgs <= vth ? 0 : vds < vgs - vth ? k2 * ((vgs - vth) * vds - vds * vds / 2) * (1 + lambda * vds) : k2 / 2 * (vgs - vth) * (vgs - vth) * (1 + lambda * vds);
                        ip[0] = sgn * id;
                        ip[1] = 0;
                        ip[2] = -sgn * id;
                    }
                    case OPAMP -> {
                        ip[0] = -x[branchOf[k]];
                        ip[1] = 0;
                        ip[2] = 0;
                    }
                    case TRANSFORMER -> {
                        double i1 = x[branchOf[k]], i2 = x[branchOf[k] + 1];
                        ip[0] = i1;
                        ip[1] = -i1;
                        ip[2] = i2;
                        ip[3] = -i2;
                    }
                    default -> {
                    }
                }
                if (e.pins.length == 2) {
                    ip[1] = -ip[0];
                }
                if (e.type == Element.Type.CAPACITOR || e.type == Element.Type.RESISTOR || e.type == Element.Type.INDUCTOR || e.type == Element.Type.VSOURCE
                        || e.type == Element.Type.ISOURCE || e.type == Element.Type.SWITCH) {
                    ip[1] = -ip[0];
                }
                for (int pi = 0; pi < ip.length; pi++) {
                    pin[k][pi][s] = ip[pi];
                }
            }
        }
        return new Solution(c, time, v, pin);
    }
}
