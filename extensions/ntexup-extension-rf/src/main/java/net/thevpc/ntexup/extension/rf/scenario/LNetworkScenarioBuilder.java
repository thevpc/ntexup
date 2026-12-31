package net.thevpc.ntexup.extension.rf.scenario;

import net.thevpc.ntexup.api.renderer.NTxRendererContext;
import net.thevpc.ntexup.extension.rf.chart.ChartProps;
import net.thevpc.ntexup.extension.rf.chart.ComplexLiteral;
import net.thevpc.ntexup.extension.rf.chart.SmithCircles;
import net.thevpc.ntexup.extension.rf.math.Complex;
import net.thevpc.ntexup.extension.rf.math.LNetworkSolution;
import net.thevpc.ntexup.extension.rf.math.MatchingSolvers;
import net.thevpc.ntexup.extension.rf.math.SmithConversions;

import java.util.List;

/**
 * {@code smith-l-match} — animated lumped L-network matching.
 *
 * <pre>
 *   smith-l-match(zL:"100+j30" freq:2.4e9 topology:"series-L+shunt-C")
 *   smith-l-match(znL:"2+j0.5" freq:1e9)
 * </pre>
 */
public class LNetworkScenarioBuilder extends AbstractScenarioBuilder {

    @Override
    protected String id() {
        return "smith-l-match";
    }

    @Override
    protected String[] specificParams() {
        return new String[]{"z-l", "zn-l", "y-l", "yn-l", "freq", "topology", "solution"};
    }

    /** "series L", "shunt C" in the language of the node; {@code shortLabel()} stays English for topology matching. */
    private static String element(NTxRendererContext rc, MatchingSolvers.Element e) {
        return ChartProps.msg(rc, e.position() == MatchingSolvers.ElementPosition.SERIES ? "rf.element.series" : "rf.element.shunt")
                + " " + (e.type() == MatchingSolvers.ElementType.INDUCTOR ? "L" : "C");
    }

    @Override
    protected ScenarioModel buildModel(NTxRendererContext rc) {
        double z0 = z0(rc);
        Complex zL = loadZ(rc, z0);
        double freq = ChartProps.dbl(rc, "freq", 1e9);
        if (!(freq > 0)) {
            freq = 1e9;
        }
        List<LNetworkSolution> all = MatchingSolvers.lNetwork(zL.mul(z0), z0, freq);
        List<LNetworkSolution> sols = MatchingSolvers.filterTopology(all,
                ChartProps.string(rc, "topology", "all"));
        ScenarioModel m = new ScenarioModel("l-match")
                .title(ChartProps.string(rc, "title", ChartProps.msg(rc, "rf.l-network.title")))
                .subtitle(ChartProps.string(rc, "subtitle",
                        "Z_L = " + ComplexLiteral.format(zL.mul(z0), "\u03a9") + "   f = "
                                + f(freq, 3) + " Hz"));
        if (sols.isEmpty()) {
            m.step(ChartProps.msg(rc, "rf.l-network.none.title"), ChartProps.msg(rc, "rf.l-network.none.text"), 1);
            m.add(ScenarioItem.text(1, new Complex(0, 0), ChartProps.msg(rc, "rf.l-network.none.label")));
            if (!all.isEmpty()) {
                StringBuilder sb = new StringBuilder();
                for (LNetworkSolution s : all) {
                    if (sb.length() > 0) {
                        sb.append(" | ");
                    }
                    sb.append(element(rc, s.first())).append(" + ").append(element(rc, s.second()));
                }
                m.footer(ChartProps.msg(rc, "rf.l-network.available", sb.toString()));
            }
            return m;
        }
        LNetworkSolution sol = sols.get(Math.min(sols.size(), solutionIndex(rc, sols.size())) - 1);
        Complex gZ = gammaZ(zL);
        Complex gY = gammaY(zL.inv());
        Complex gMid = sol.intermediateGamma();
        boolean seriesFirst = sol.order() == MatchingSolvers.ElementOrder.SERIES_FIRST;
        Complex firstStart = seriesFirst ? gZ : gY;
        SmithCircles.Circle firstCircle = seriesFirst
                ? SmithCircles.rCircle(zL.re())
                : SmithCircles.gCircle(zL.inv().re());
        Complex zMid = SmithConversions.zFromGamma(gMid);
        SmithCircles.Circle secondCircle = seriesFirst
                ? SmithCircles.gCircle(zMid.inv().re())
                : SmithCircles.rCircle(zMid.re());

        m.step(ChartProps.msg(rc, "rf.scenario.load"), ChartProps.msg(rc, "rf.l-network.load.text"), 1.2);
        m.add(ScenarioItem.point(1, gZ).label("Z_L").badge());
        m.add(ScenarioItem.circle(1, SmithCircles.gammaCircle(gZ.abs())).dashed(true).color("muted"));
        if (!seriesFirst) {
            m.add(ScenarioItem.point(1, gY).label("Y_L").color("muted").progressive(false));
        }
        m.key("load", gZ);

        m.step(ChartProps.msg(rc, "rf.l-network.first.title", element(rc, sol.first())),
                ChartProps.msg(rc, "rf.l-network.first.text", element(rc, sol.first()), sol.first().valueLabel(), seriesFirst ? "r" : "g"), 1.6);
        String dir1 = seriesFirst
                ? (sol.first().normalizedValue() >= 0 ? "ccw" : "cw")
                : (sol.first().normalizedValue() >= 0 ? "cw" : "ccw");
        m.add(ScenarioItem.circle(2, firstCircle).dashed(true).color("highlight").progressive(false));
        m.add(ScenarioItem.arc(2, firstCircle, firstStart, gMid).direction(dir1)
                .color("highlight").arrow(true).badge());
        m.add(ScenarioItem.point(2, gMid).label(ChartProps.msg(rc, "rf.l-network.first.after", element(rc, sol.first()))));
        m.key("mid", gMid);

        m.step(ChartProps.msg(rc, "rf.l-network.second.title", element(rc, sol.second())),
                ChartProps.msg(rc, "rf.l-network.second.text", element(rc, sol.second()), sol.second().valueLabel()), 1.6);
        boolean secondSeries = sol.second().position() == MatchingSolvers.ElementPosition.SERIES;
        String dir2 = secondSeries
                ? (sol.second().normalizedValue() >= 0 ? "ccw" : "cw")
                : (sol.second().normalizedValue() >= 0 ? "cw" : "ccw");
        m.add(ScenarioItem.circle(3, secondCircle).dashed(true).color("accent").progressive(false));
        m.add(ScenarioItem.arc(3, secondCircle, gMid, Complex.ZERO).direction(dir2)
                .color("accent").arrow(true).badge());
        m.add(ScenarioItem.point(3, Complex.ZERO).label("Γ=0").badge());
        m.key("final", Complex.ZERO);

        m.step(ChartProps.msg(rc, "rf.scenario.matched"), ChartProps.msg(rc, "rf.l-network.matched.text", f(freq, 3)), 1.3);
        m.add(ScenarioItem.point(4, Complex.ZERO).badge());

        m.footer(element(rc, sol.first()) + " + " + element(rc, sol.second()));
        m.footer(element(rc, sol.first()) + " = " + sol.first().valueLabel());
        m.footer(element(rc, sol.second()) + " = " + sol.second().valueLabel());
        m.footer(ChartProps.msg(rc, "rf.l-network.all", all.size()));
        return m;
    }
}
