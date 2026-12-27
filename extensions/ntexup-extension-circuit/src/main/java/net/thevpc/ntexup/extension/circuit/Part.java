package net.thevpc.ntexup.extension.circuit;

import net.thevpc.ntexup.extension.circuit.sim.Element;

/** One component as drawn: its kind, name and value text, placement and the net on each pin. */
final class Part {
    String kind;
    String name;
    String valueText;
    double x, y;
    int rot;
    String[] nets;
    /** index in the solver circuit, or -1 for parts that only exist on the drawing (ground, labels, gates...) */
    int element = -1;
    Element.Type type;
    boolean closed;
    double[] toggles = new double[0];
    String label;
    String state;

    /** Pin positions in grid units, in the order of the solver's pins for this kind. */
    double[][] pins() {
        double[][] local = localPins(kind);
        double[][] out = new double[local.length][2];
        for (int i = 0; i < local.length; i++) {
            double px = local[i][0], py = local[i][1];
            for (int r = 0; r < ((rot % 360) + 360) % 360 / 90; r++) {
                double nx = -py, ny = px; // 90 degrees clockwise on screen (y down)
                px = nx;
                py = ny;
            }
            out[i][0] = x + px;
            out[i][1] = y + py;
        }
        return out;
    }

    static double[][] localPins(String kind) {
        return switch (kind) {
            case "ground" -> new double[][]{{0, 0}};
            case "npn", "pnp", "nmos", "pmos" -> new double[][]{{1, -1}, {-1, 0}, {1, 1}};
            case "opamp" -> new double[][]{{2, 0}, {-2, -1}, {-2, 1}};
            case "transformer" -> new double[][]{{-1, -1}, {-1, 1}, {1, -1}, {1, 1}};
            case "not" -> new double[][]{{-2, 0}, {2, 0}};
            case "and", "or", "nand", "nor", "xor", "xnor" -> new double[][]{{-2, -0.5}, {-2, 0.5}, {2, 0}};
            default -> new double[][]{{-1, 0}, {1, 0}};
        };
    }
}
