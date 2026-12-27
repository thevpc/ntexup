#!/bin/bash
# COMPAT-01: the external hadruwaves extensions must keep building and rendering the same.
#   compat-check.sh            build everything, check the showcase, compare image hashes
#   compat-check.sh --update   same, then store the hashes as the new reference
# Hashes are machine dependent (fonts); regenerate them with --update on a new machine.
set -e
HERE="$(cd "$(dirname "$0")" && pwd)"
ENGINE="$(cd "$HERE/../../.." && pwd)"
EXT="${NTEXUP_EXT_DIR:-$HOME/xprojects/scholar-world/scholar-mw/ntexup-hadruwaves-extensions}"
OUT="${TMPDIR:-/tmp}/ntexup-compat-images"; rm -rf "$OUT.deck"
REF="$HERE/compat-reference.md5"

echo "== engine"; (cd "$ENGINE" && mvn -o -q install -DskipTests)
echo "== extensions"; (cd "$EXT" && mvn -o -q install -DskipTests)
rm -rf "$HOME"/.cache/nuts/ws/default-workspace/repos/maven/*/id/net/thevpc/ntexup "$HOME"/.local/share/nuts/lib/ws/default-workspace/id/net/thevpc/ntexup
nuts -y install net.thevpc.ntexup:ntexup#1.2.0.0 </dev/null >/dev/null 2>&1 || { echo "cannot install ntexup from ~/.m2"; exit 3; }
# Baseline findings (2026-12-27, not caused by engine work):
#  - importing an extension by full id before shapes3d breaks scene3d (NoClassDefFoundError), so the copy
#    below injects import("shapes3d") first;
#  - pages 0040-0043 have 26 syntax errors ("unexpected token ';;'" from ';' in inline style blocks); the
#    error count is part of the reference so a change in either direction shows up.
WORK="$OUT.deck"; rm -rf "$WORK"; cp -r "$EXT/showcase" "$WORK"
sed -i '0,/^import(/s//import("shapes3d")\nimport(/' "$WORK/main.ntx"
echo "== check showcase"
(cd "$WORK" && nuts -y ntexup check -i . </dev/null 2>&1 | grep -E "error\(s\)|SEVERE" | grep -c SEVERE | sed 's/^/severe lines: /') | tee "$OUT.check"
echo "== render"; rm -rf "$OUT"; mkdir -p "$OUT"
(cd "$WORK" && nuts -y ntexup image -o "$OUT/" -i . </dev/null >"$OUT.log" 2>&1) || true
(cd "$OUT" && find . -name '*.png' | sort | xargs md5sum) >"$OUT.md5"
echo "$(wc -l <"$OUT.md5") images"
cat "$OUT.check" >>"$OUT.md5"
if [ "$1" = "--update" ]; then cp "$OUT.md5" "$REF"; echo "reference updated"; exit 0; fi
[ -f "$REF" ] || { echo "no reference yet: run with --update"; exit 2; }
if diff <(cat "$REF") <(cat "$OUT.md5") >"$OUT.diff"; then echo "COMPAT OK"; else echo "COMPAT DIFFERENCES (images in $OUT):"; head -20 "$OUT.diff"; exit 1; fi
