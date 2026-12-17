# Miller disk-NBT failure evidence

The shared-output Miller GameTest retains each actual save/read iteration under
the owned game world's `miller-test-diagnostics/<town-uuid>/shared-orders-<n>-tick-<tick>/`.
Archive this directory with the stopped world, even when fixture cleanup removes
the town. No diagnostic file goes into an uncaptured temporary directory.

`initial-town`, `expected-before-write`, live snapshots before/after read and
decode, `live-at-assertion`, `reloaded-town`, and failure-time live trees are
written by `MillerTreeEvidence`, directly from Gson nodes. Each line preserves
the escaped JSON pointer, node kind, keys/array length, and scalar value. Numbers
include their underlying Java class and original text. Missing keys and explicit
JSON null differ. This renderer does not use the settlement Gson serializer.

The produced/read NBT images have complete SNBT and binary NBT images, exact raw
`townsData` bytes and hashes. `settlement.nbt` is the actual file independently
read by the fixture. Typed diff files retain all differences, in deterministic
path order; each also states Gson structural equality. Number implementation
class/text and object key-order differences can exist when Gson equality is true;
diagnostic differences do not redefine the full equality assertions.

The test preserves full saved-versus-current-live equality and adds full frozen
expected equality, produced-versus-read NBT equality and exact `townsData` byte
equality. It preserves normal discovery, all three checked-WAL/order reopen
iterations, paid output, grain reserves and the 61→64, never67 shared-target checks.
Current-state roundtrips are not ordinary server restarts.

The Native12574 archive lacked the expected/live image at its failure. The later
Native98074 diagnostic captured unchanged live/expected images and identical
produced/read bytes, but two explicit nulls became missing at
`job.palette.local.flower` and `job.template.sourcePalette.local.flower`.
The settlement-only `SettlementJson` encoder now retains explicit nulls;
the unrelated catalog Gson remains unchanged. Full expected/live equality and
all raw NBT/byte and custody assertions stay intact. `SettlementJsonTest` has
three focused serializer regressions, including an old-encoder negative control,
whole graph equality, explicit-null/missing/unknown-field distinction, UTF-8/large native addresses,
nonmutation and unchanged bytes for older graphs without explicit nulls.

The separate attendance timeout still lacks an established cause. That live case
now captures one failure-only snapshot before cleanup under
`live-attendance/tick-<n>-<label>/`. It records actual positions,
generic walking distance, strict attendance predicate, navigation idle/path,
work/home/entity NBT, exact UUID/object tracking, all owned chunk readiness/
forced/tickability, current orders and the raw private journal, recovery/setup/discovery flags,
native source/output inventories and loaded corridor/support/headroom blocks.
It does not call ready/go, change blocks, teleport staff, alter the timeout or
manually tick processing. These observations must establish a cause before an
attendance behavior repair. All new native diagnostics remain pending a granted
actual reproduction.

For a bounded **offline Gson-only** diagnostic helper check, use an explicitly
hash-recorded existing Gson JAR and a disposable output directory:

```bash
javac -J-Xmx128m -proc:none -cp "$MILLER_GSON_JAR" -d "$MILLER_PROBE_CLASSES" java/src/gametest/java/com/humor4fun/livingvillages/MillerTreeEvidence.java tools/java/tests/MillerTreeEvidenceProbe.java
java -Xmx128m -cp "$MILLER_PROBE_CLASSES:$MILLER_GSON_JAR" com.humor4fun.livingvillages.MillerTreeEvidenceProbe
```

The probe checks missing/null, large and packed integers, scalar kinds, raw
numeric text/classes, escaped strings/keys, array order/length, complete tree
rendering and nonmutation. Optional arguments `saved-json output-tree` inspect
an already decoded saved graph; that is not native NBT or missing expected-image
evidence. These commands use no Gradle, Minecraft classes or native engine.
Bound each command to 60 seconds. The affected native reproduction and full
own/combined gates still require manager grants; no engine invocation is granted
by these offline instructions.
