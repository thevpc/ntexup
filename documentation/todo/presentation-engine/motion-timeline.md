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

## Navigation: rapid clicks, back, jumps and replay (MOTION-05)

State of one page **visit** (`NtxRevealSteps`, one per time the page is shown):

- **Rapid clicks**: each click activates the next group at its own time. Earlier groups settle at once, they are never left half-entered; the new group's clock starts at its click, not at the first one.
- **Click before the first paint**: the groups are found while the page is painted, so a click that arrives first has no group to go to. In the desktop player it is queued (`NtxRevealSteps.discovering()`), replayed in order when the first paint has reported the groups (`seal`), and a click that has nothing to reveal is handed back and moves on to the next page. Before this, such a click skipped the whole page.
- **Back**: shows the previous group's settled frame (no replayed entrance); forward again replays the entrance from the new click. Back and forward are exact inverses.
- **Entering a page from the next one**: the last build, settled; back steps down from there.
- **Replay / page jump**: a visit starts from the initial frame whatever the previous visit did. The player drops the last image of a visit that moved, so the finished page is not flashed, and cancels the render pass of the previous visit so it cannot publish into the new one.
- **Timers**: a page's animation timers belong to that page. They stop when it is hidden, a tick already queued behind the hide or the discard does not run, and a discarded page never ticks again; one page's timers cannot reach another page.

Checked by `TestRevealNavigation` (the model) and `PageViewVisitTest` in the screen module (the view, headless). A live check with a display and a projector is PLAY-02.

## Reduced motion and instant playback (MOTION-06)

| Mode | Effects | Delays | Clicks |
|---|---|---|---|
| `full` (default) | as authored | as authored | as authored |
| `reduced` | every effect becomes a fade of at most 0.2 s: no wipe, no movement | none: `reveal-after` and `reveal-children: delay` offsets are 0 | same |
| `instant` | every effect is a jump to the final state on its click | none | same |

**The click groups never change**, so the navigation is the same in every mode and everything the deck reveals is reachable through the same steps, in the same order. Only how a group arrives changes. A reveal that was timed (a delay with no click) is shown at once rather than after a wait, so nothing depends on waiting. The printable frame is the same in every mode.

**Where the mode comes from.** The strictest of: the render's `motion` capability (`NTxReveal.CAPABILITY_MOTION`), the process setting (`--motion <mode>` or the system property `ntexup.motion`), the environment variable `NTEXUP_MOTION`, and the deck's own `motion` property (nearest declaration on the component or an ancestor, typically on the page). Any of them can reduce motion; none can raise what another reduced. An unknown value means `full`. The HTML bundle is baked with the mode in force at export time, so a reduced bundle ships fewer frames and no movement.

Not covered: the looping animations that are not reveals (connector flow, animated images) keep running, and the web player does not read the browser's `prefers-reduced-motion`; bake a reduced bundle for those viewers.

## Slide transitions (MOTION-07)

A transition is how the view moves from one page to the next. It belongs to the page being entered (`transition`, `transition-duration`, `transition-easing` on the page) and is separate from component effects:

- The page left is shown as it was left; the page entered is shown as its initial frame. **The entered page's own clock stays at zero until the transition ends**, so its first-group effects do not run unseen behind the movement. The effects inside pages never read the transition and the transition never reads them.
- A transition is a position along the edge between two consecutive pages, 0 showing the earlier page and 1 the later one. Going forward moves to 1 using the later page's transition; going back moves to 0 using the same transition in reverse.
- **Cancellation**: moving to another page while one runs finishes the running one at once (it cannot move again, and a late tick of it cannot touch the new one) and starts the next from its own beginning. A click that reveals a step finishes the transition first, then acts. A jump over more than one page, or to a page with no transition, is immediate.
- **Turning around**: going back while the transition into a page is still running continues from where it is, so the motion is continuous, and the same on the way forward again.
- **Consecutive pages**: a run of animated pages plays one transition per edge, forward or back, each with its own page's settings (see `TestPageTransitions.consecutiveAnimatedPages...`).
- **Motion modes**: `reduced` turns any transition into a fade of at most 0.2 s; `instant` removes it.
- A transition is a view feature: static exports (PDF, images, HTML) have none.

The desktop view paints the two pages' last images with `NTxPageTransition.paint`; a page whose image is not ready yet is left blank until it is.

## Playback equivalence (EXPORT-03)

One cue, one picture. A **cue** is a position on a page's clock: the click it is in and the time since that click. For the same cue the source render, the replay of the html bundle and the replay of the packaged `.ntxp` agree (`TestPlaybackEquivalence`):

- the bundle and the package ship byte-identical page streams and the same pictures (the package is the bundle's data without the player);
- replaying a shipped frame with the java decoder, using nothing but the package's own entries, gives the picture the engine draws from the source at that cue, for every frame of a page with four clicks, a nested sequence, a flowing connector, timed wipes and slides, and for the first, middle and last frame of each click;
- **fonts** are not needed to play: a text operation carries its glyph outlines, drawn by both players, and the family only as description; the player loads no font file;
- **pictures** travel inside the package under their content hash, every hash a page uses is there, and the standalone html carries them as data urls;
- the bundle and the player load nothing from the network.

**Defect found by the comparison:** click groups inside a component that has not appeared yet were only found after that component's own click, because a hidden component is not painted. A click made before the repaint, or a step export, did not know the nested steps existed (the step export would have stopped at the outer group). A hidden component now reports the groups of everything inside it (`NTxReveal.discoverInside`), so the first paint knows them all.

## Not covered here

Fade and movement (MOTION-03), page transitions (MOTION-07).
