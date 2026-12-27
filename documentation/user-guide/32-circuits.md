# Electric circuits

`circuit` draws a schematic and solves it. Current flows as dots along the wires, lamps and LEDs glow, switches close, meters read; `scope` plots the traces and `bode` the frequency response. The solver is plain Java (modified nodal analysis), deterministic and meant for teaching-size circuits (a few hundred nodes).

```tson
circuit(name: "rc", tstop: 6ms) {
    vsource(name: "V1", value: 5, at: (1, 3), rot: 90, nodes: ("v", "0"))
    switch(name: "S1", at: (3, 2), close-at: 1ms, nodes: ("v", "in"))
    resistor(name: "R1", value: "1k", at: (6, 2), nodes: ("in", "out"))
    capacitor(name: "C1", value: "1µ", at: (8, 3), rot: 90, nodes: ("out", "0"))
    ground(at: (5, 4), nodes: ("0"))
}
scope("rc", probes: ["out", "I(R1)"])
bode("rc", probe: "out", from: 10, to: 100000)
```

## Placing parts and wiring

Parts sit on a grid. `at: (x, y)` is the centre; a two-terminal part has its pins one unit left and right of the centre (`rot: 90` turns it: pins above and below, the first pin on top), so `at: (3, 2)` has pins at (2, 2) and (4, 2). `nodes: (a, b)` names the net on each pin, in pin order; pins with the same net name are wired together (nearest-neighbour tree, right angles), `"0"` is ground. Three or more wires meeting get a junction dot. The drawing is scaled to the box.

| Part | Pins (in order, at rot 0) | Value |
|---|---|---|
| `resistor`, `lamp`, `motor`, `fuse`, `pot`, `voltmeter`, `ammeter` | left, right | ohm (`lamp` 50, `motor` 20, `fuse` 0.01) |
| `capacitor`, `inductor` | left, right | farad, henry |
| `vsource`, `battery`, `vsine` | + (left), - (right) | volt; `sine: (amp, freq[, offset, phase])`, `square: (low, high, freq[, duty])`, `pulse: (v1, v2, delay, rise, fall, width, period)`, `step: (v1, v2, delay[, rise])`; `ac:` the small-signal magnitude |
| `isource` | in (left), out (right) | ampere |
| `switch` | left, right | `closed: true` initial state, `close-at:`, `open-at:` times |
| `diode`, `led`, `zener` | anode, cathode | `is`, `n`, `vz` (zener) |
| `npn`, `pnp` | collector, base, emitter | `bf`, `br`, `is` |
| `nmos`, `pmos` | drain, gate, source | `k`, `vth`, `lambda` |
| `opamp` | output, + input, - input | `gain` (1e5), `vsat` (12): saturates at the rails |
| `transformer` | primary 1, primary 2, secondary 1, secondary 2 | turns ratio secondary / primary (ideal) |
| `ground` | the pin | |
| `and`, `or`, `nand`, `nor`, `xor`, `not` | inputs..., output | drawing only (not simulated) |

Values accept engineering notation (`4.7k`, `100n`, `2meg`, `6ms`, `1µ`).

## Properties of `circuit`

| Property | Meaning |
|---|---|
| `name` | how `scope` and `bode` refer to it (declare the circuit first on the page) |
| `tstop`, `dt` | transient run length and step (dt defaults to tstop / 1500); without `tstop` only the operating point is solved |
| `play` | seconds of the page clock that walk through `tstop`, default 6; `loop: false` plays once |
| `uic` | start capacitors discharged and inductors without current (default true); `false` starts from the operating point at t = 0 |
| `static-at` | share of `tstop` shown in still output; by default the busiest instant (most current), so a printed page shows something moving |
| `style: "iec"` | box resistors |
| `values: false` | hide the part values |
| `cues`, `highlight`, `cue-highlight` | see below |
| `show-voltages` | net voltages next to the wires |
| `wire-color: "voltage"` | wires coloured by their voltage |
| `current: false` | no current dots |
| `color`, `font-scale` | colour of the dots, size of the labels |

Reduced motion and static output draw the still instant: direction arrows on the wires show the current direction there too.

## What if, and one click at a time

- `then-at: 1ms, then-value: "3k"` on a resistor, source or lamp changes its value during the run; the label shows `1k → 3k @1ms`.
- `cues: [2ms, 5ms]` on the circuit cuts the run into segments, each played after a click (the first plays on its own). Without `cues` the whole run loops.
- `highlight: ["out"]` draws a net emphasised with what each pin takes from it and the sum (Kirchhoff's current law); `cue-highlight: [["in"], ["out"]]` changes the highlighted nets at each click.

## Reading the results

- `scope("rc", probes: [...], title:)`: probes are node names (`out`), `V(a)`, `V(a,b)`, `I(R1)`. A red cursor marks the instant the schematic shows.
- `bode("rc", probe: "out", from:, to:, points:)`: gain (dB) and phase against frequency. The small-signal sources are the ones with `ac:` (or the first voltage source, magnitude 1); switches are taken in their final state; nonlinear parts are linearised at the operating point.

## Netlists

The solver model reads and writes plain text (`CircuitIO` in the extension): `toSpice` and `toQucs` export a circuit (the Qucs file works with the `qucs` extension and the Qucs-S tools), `parseSpice` reads R, C, L, V, I and D lines with DC or SIN sources for the solver. Importing a netlist as a drawing is not supported (a netlist has no placement).

## Limits

Logic gates are symbols only. A transformer is ideal.
