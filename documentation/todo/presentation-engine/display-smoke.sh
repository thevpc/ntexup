#!/usr/bin/env bash
# Display-bound checks for the viewer (PLAY-02, PLAY-03, PLAY-04, INK-01, DOC-04).
# Usage: ./display-smoke.sh [deck-dir]   (default: ../../../../ntexup-doc-slides)
# Needs a desktop session. Opens the deck, then asks you to confirm each step (y / n / s=skip).
# Results go to display-smoke-report.txt next to this script.
set -u
here="$(cd "$(dirname "$0")" && pwd)"
deck="${1:-$here/../../../../ntexup-doc-slides}"
report="$here/display-smoke-report.txt"
if [ -z "${DISPLAY:-}${WAYLAND_DISPLAY:-}" ]; then echo "No display found: run this from a desktop session."; exit 2; fi
screens=$(xrandr --query 2>/dev/null | grep -c ' connected' || true)
{ echo "# display smoke $(date -Is)"; echo "deck: $deck"; echo "screens: ${screens:-unknown}"; } > "$report"
echo "Screens detected: ${screens:-unknown}"
nuts -y ntexup show "$deck" >"$here/display-smoke-viewer.log" 2>&1 </dev/null &
viewer=$!
trap 'kill $viewer 2>/dev/null' EXIT
sleep 20
if ! kill -0 $viewer 2>/dev/null; then echo "The viewer did not start. See $here/display-smoke-viewer.log (last lines below)."; tail -5 "$here/display-smoke-viewer.log"; exit 3; fi
n=0; fail=0
ask() { # id, text
  n=$((n+1)); printf '\n[%s] %s\n    ok? (y/n/s) ' "$1" "$2"; read -r a
  case "$a" in y|Y) r=PASS;; s|S) r=SKIP;; *) r=FAIL; fail=$((fail+1)); printf '    what happened: '; read -r note; r="FAIL - $note";; esac
  echo "$1 | $2 | $r" >> "$report"
}
echo "Viewer started (log: display-smoke-viewer.log). Click the viewer window once so it has focus."

ask PLAY-02a "F11 goes full screen, the slide fills the screen with no stray border; F11 again restores."
ask PLAY-02b "Space / Right advance step by step; the first press on an animated slide reveals, it does not skip the slide."
ask PLAY-02c "Left / Up / Page Up go back one step, then one slide; the revealed state matches what you saw going forward."
ask PLAY-02d "Home goes to slide 1, End to the last slide, Ctrl+G jumps to a number you type."
ask PLAY-02e "On a motion slide (chapter 7), going back then forward again replays the animation from its start."
ask PLAY-02f "Resize the window (drag corner, then maximise): the slide keeps its ratio, text stays sharp, no flicker."
ask PLAY-02g "Esc in full screen leaves it; closing the window exits the process (check: pgrep -f ntexup)."
ask PLAY-04a "F1 (or ?) opens the key help; every key listed there does what it says (try 5 at random)."
ask PLAY-04b "Click another application, then back on the viewer: the arrow keys work again without an extra click."
ask PLAY-04c "At projector size (full screen, stand 3 m back): body text, table text and arrowheads are readable."
ask INK-01a "Ctrl+D starts drawing. P pen, M marker, L line, C curve each draw under the pointer exactly where it is."
ask INK-01b "Keys 1-6 change colour, [ and ] change width; a width change keeps the same look after resize/full screen."
ask INK-01c "E erases a mark; V drags a mark and bends a curve; Shift snaps a line to 45 degrees."
ask INK-01d "Ctrl+Z / Ctrl+Shift+Z undo and redo on this slide only; Delete clears it and Ctrl+Z brings it back."
ask INK-01e "Draw, advance a reveal step, go to another slide and back: the marks are still where you drew them."
ask INK-01f "Ctrl+S saves a json beside the deck; close and reopen with Ctrl+Shift+D: marks return. Closing unsaved asks first."
ask DOC-04  "Draw live on the motion gallery slide (chapter 7) while its animation plays: marks stay above the animation."
if [ "${screens:-1}" -ge 2 ]; then
  ask PLAY-03a "F2 opens the presenter window on the OTHER display, the audience view stays on the first."
  ask PLAY-03b "Presenter shows next slide, notes, what the next press does, and a timer; T pauses, R resets, Esc closes."
  ask PLAY-03c "Advancing in either window keeps both in step; unplugging/disabling the second display does not crash the viewer."
else
  echo; echo "Only one screen: PLAY-03 needs two. Skipped." | tee -a "$report"
fi
echo; echo "Done: $n asked, $fail failed. Report: $report"
echo "Send me that file and the viewer log and I will fix what failed."
