# API stability for external extensions

External extensions (today: `ntexup-hadruwaves-extensions`: rf, antennas, mw-simulator, hadruwaves, openems, getdp, qucs, scuffem, palace) compile against these engine classes. They list in `test/ntexup-test/src/test/resources/external-api-classes.txt`; the snapshot of their public methods is `external-api-signatures.txt`.

Rule: a listed class keeps every public method it has. Add freely; to remove or change one, keep a deprecated shim, or update the snapshot on purpose (`mvn -pl test/ntexup-test test -Dtest=TestApiStability -DargLine=-Dntexup.api.update=true`) and fix the extensions in the same change.

`TestApiStability` enforces it. `documentation/todo/next-features/compat-check.sh` is the end-to-end gate: it builds the engine and the extensions and compares the rendered showcase.

Known loader quirk: importing an extension by full id before `shapes3d` makes `scene3d` fail with `NoClassDefFoundError: ...NTxNodeBuilderContextImpl`; import `shapes3d` first.
