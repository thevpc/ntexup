# Motion timeline specification (MOTION-02)

Status: the model is implemented as `NTxMotionTimeline` (api, `renderer` package) and tested by `TestMotionTimeline`. The renderer uses it for the **enter** effect (wipe, fade and slides). Emphasis and exit are specified and tested in the model; their properties are reserved here and become real in MOTION-03 and MOTION-04, so that no property is registered before something honours it.

## Principles

1. **A frame is a pure function** of (active click group, seconds since that group was activated). Playing forward, stepping back, jumping to a page and replaying all reach the same frame for the same inputs. No frame depends on a previous frame or on wall-clock time other than through that elapsed value.
2. **Layout never depends on motion.** A hidden or moving component keeps the box it has in the final layout; motion only changes painting (see MOTION-01).
3. **Static output shows the answer.** Every static renderer uses the printable frame.

## Time base

- Group 0 is activated when the page is shown. Group *n* is activated by the *n*-th Next action; gaps in group numbers are skipped (`NtxRevealSteps`).
- An effect belongs to one group and runs from its **delay** after that group is activated.
- Components of earlier groups are *settled* (their effects are over), components of later groups have *not started*.
- A group's elapsed time restarts at its activation. Delays are therefore relative to the click, not to the page.

## Effect parameters

| Parameter | Enter (implemented) | Emphasis (reserved) | Exit (reserved) |
|---|---|---|---|
| group | `reveal-step` (default 0) | `emphasis-step` | `exit-step` |
| delay, seconds | `reveal-after` (default 0) | `emphasis-after` | `exit-after` |
| duration, seconds | `wipe-duration` (default 0) | `emphasis-duration` | `exit-duration` |
| easing | `reveal-easing` (default `linear`) | `emphasis-easing` | `exit-easing` |

Negative delays and durations are read as 0. A **duration of 0 is an instant jump** at the delay. An effect with no parameters does nothing: content with no enter effect is visible from the first frame.

## Easing

Progress `t = (elapsed - delay) / duration`, clamped to [0, 1], is mapped by:

| Name | Function |
|---|---|
| `linear` | `t` |
| `ease-in` | `t²` |
| `ease-out` | `1 - (1 - t)²` |
| `ease-in-out` | `2t²` for `t < 0.5`, otherwise `1 - 2(1 - t)²` |
| `step` | 0 until `t = 1`, then 1 |

An unknown name falls back to `linear`.

## The frame

| Field | Meaning |
|---|---|
| `enter` | eased progress of the enter effect, 0 before it starts, 1 once over (1 when there is no enter effect) |
| `emphasis` | a triangle pulse over the emphasis effect, 0 → 1 at the middle → 0; 0 at rest, before and after |
| `exit` | eased progress of the exit effect, 0 until it starts, 1 once over |
| `visible` | `enter > 0` and `exit < 1` |
| `animating` | some effect is between its start and end, so the player must keep asking for frames; waiting for a delay is not animating (the player schedules a wake-up) |

Enter and exit hide through painting (a wipe from left to right today). An emphasis never changes visibility.

## Visibility of each step

| Moment | Content with enter in group *g* |
|---|---|
| active group < *g* | hidden, space reserved |
| group *g*, before the delay | hidden |
| group *g*, running | partly shown, `enter` between 0 and 1 |
| group *g*, over, and every later group | fully shown |
| exit in group *x*: group *x* running | shrinking, `exit` between 0 and 1 |
| exit in group *x*: over and later | hidden, space reserved |

## Initial frame

The first frame of a page visit is group 0 with no time elapsed. It shows only content with no effect or whose enter has duration 0 and no delay. Everything with a click group above 0, a delay, or a wipe (progress 0) is hidden, with its space reserved. Entering a page backwards (from the next page) starts from the **last group's settled frame** instead (`NtxRevealSteps.showLast`).

## Printable frame

Used by PDF, images and static HTML, and by the desktop player when not animating: every enter complete, no emphasis, **exits not applied**. A printed page keeps the information that an exit removes from the screen. Opt-in per-step static export is EXPORT-02.

## Back navigation

Stepping back to group *g - 1* shows that group's settled frame: enters of groups up to *g - 1* complete, exits of groups up to *g - 1* applied, nothing running. It has no memory of group *g*.

## Enter effects (MOTION-03)

`reveal-effect` picks the painting of the enter progress `p`: `wipe` (default, uncovers left to right), `fade` (opacity `p`), `slide-up|down|left|right` (opacity `p` plus a translation of `(1 - p) × reveal-distance` percent of the component's width or height, towards the named direction's opposite, so the component arrives in place). All three leave the component's box where the final layout puts it; geometry, the layout check and the printable frame never see the motion.

Limit: opacity is applied per painted primitive, not to the component as one layer, so overlapping children of a fading group show through one another during the effect. Fade the leaves, or use `wipe`, where that matters.

## Sequences, staggering and nesting (MOTION-04)

- **Simultaneous**: components with the same `reveal-step` (and delay) enter together.
- **Sequential, by hand**: distinct `reveal-step` numbers.
- **Sequential, from a style**: `reveal-children: step` on a container gives each child its own click group in document order; `reveal-children: delay` starts child *i* `i x reveal-stagger` seconds after the first (default 0.3 s); `reveal-skip: n` leaves the first *n* out. A rule such as `@lesson { reveal-children: step }` on a table class reveals its body rows one per click, the header staying visible, with no per-row numbering. Row look comes from the usual row rules (`table-row { reveal-effect: fade, wipe-duration: 0.4 }`).
- **Explicit beats derived**: a child that declares `reveal-step` or `reveal-after` is not sequenced.
- **Nesting**: when a sequenced child is itself a `reveal-children: step` container, its children continue the numbering (first, container, container's children, last), so one click order runs through the document; the container's own `reveal-step` is the base of the numbering. Delays add up along the chain: a child of a nested `delay` container starts at its container's offset plus its own. A child inside a revealed container is also hidden while the container is, because both paint through the same opacity and crop.
- **Scope**: only the direct children (items) of a sequence are sequenced; their own descendants are not, so a row's cells enter with the row, not once more.

## Not covered here

Fade and movement (MOTION-03), cancellation of old timers (MOTION-05), reduced motion (MOTION-06), page transitions (MOTION-07).
