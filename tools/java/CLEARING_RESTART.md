# Issue 24 actual native restart fixtures (not yet executed)

`clearing_restart.py` is source-controlled development tooling, not a production
add-on control or a slot allocator. It starts real Java servers only with explicit
`--execute` under a manager-admitted, exact-source N1 plan. Its default command
prints a plan without launching Java/Gradle, provisioning dependencies, accepting
an EULA, downloading an engine, or copying caches/worlds.

The source `ClearingRestartServer` is in the test mod's server entrypoint. It does
nothing without the explicit `LV_CLEARING_RESTART_*` environment. Production
manifest UUIDs/appearance IDs are unchanged. The separate Gradle
`runClearingRestart` profile is offline, test-source only, and declares a 512 MiB
server heap. Include Gradle/client overhead in the manager's actual host budget.

## Bind inputs before admission

1. Freeze the exact source head/tree and pinned JDK/Gradle/Minecraft/dependency
   bytes with the tracked workflow helper. No earlier compile pass transfers.
2. Provision the owned Gradle cache only under a separate manager grant. The
   runner uses `--offline`; missing dependencies are infrastructure failure.
3. Supply an existing, already accepted fixture EULA file containing `eula=true`;
   bind its exact bytes as an external input. The runner does not accept an EULA.
4. Bind the existing preprovisioned Gradle launcher with `--gradle-bin`; execution
   refuses wrapper bootstrap. Its distribution/JDK/dependency closure must also be
   inventoried by the manager, not inferred from a path name.
5. Declare a fresh disposable output directory, exact case matrix, JVM args,
   timeouts and argv in the frozen plan. No edits while the admitted job runs.

Plan only (safe source inspection):

```sh
python3 -B tools/java/clearing_restart.py --state .build-cache/issue24/restart-native
```

Actual N1 command, **not authorized by this document**:

```sh
python3 -B tools/java/clearing_restart.py --state .build-cache/issue24/restart-native --eula-file /absolute/hash-bound/accepted-eula.txt --gradle-bin /absolute/preprovisioned/gradle/bin/gradle --execute
```

`--case` may select scenario groups for an explicitly declared partial admission;
partial runs do not establish full matrix acceptance. The first native restart admission
after the fresh compile must use the default six scenarios (12 actual server
starts), before a separately admitted `--all-prefixes` matrix (96 cases/192 starts).
A halt ends its JVM/world; an in-memory loop cannot replace those cold starts.
No speculative grouped-world batching is implemented. Default six scenarios cover
forced private tool/source/collector/return proof, real physical collection before
cursor commit, and native worker death/removal before harvest. The extended matrix
adds real native IO and WAL before/after edges. Both invocations for a case use the
same world directory. The runner never selects combinations of old/new backups.

## What the fixture actually checks

The ore at x=511, public store at x=513 and collector at x=1025 occupy separate
region files; worker entity data and the clearing WAL are separate participants.
The seed saves original real source/tool/store state, enters the actual production
producer, and halts its own JVM with code 86 at the declared native callback. The
controller marker is not treated as physical harvest proof. A generic Gradle
failure cannot satisfy the halt contract. The runner also requires a distinct
second native PID, actual successful native verification, and native proof output.

Resume loads native chunk/entity files and checked authority from that same world.
It checks cold source palette, native source escrow, exact opaque worn/returned
native tool, retained native recipient receipts and independently saved physical
output/collector inventory. Missing/duplicate actual loot fails. An original entity
is not required in the death case; the exact real tool must survive in the checked
native recipient with its receipt. Repeated terminal settlement must not replay.
Only then does the fixture retire source/output receipts and authority.

The controller records exact source/tree, actual seed/resume argv, exits, logs and
SHA-256, native participant-file inventories and native proof hashes. Sources must
remain clean/unchanged. No machine-power-loss, graphical/client, Android, Xbox,
macOS or hosted acceptance is implied by a Linux process-restart pass. No native
fixture in this continuation has run yet.

`tools/java/tests/test_clearing_restart.py` and its canonical npm wrapper verify
runner rejection/plan rules offline. They do not start Minecraft and are never
reported as a native positive provenance test.


The restart Loom run uses project.relativePath(file(clearingRestartDir)), matching
the existing GameTest binding. Passing an absolute string directly as Loom runDir
can incorrectly prefix the Java project and start another world without the
admitted EULA. The controller records each returned seed/resume process argv,
exit, log/hash and expected native receipt before reading that receipt. Missing
or malformed receipts remain explicit setup/process failures, never halt proof.
The EULA input and designated world locations are not changed by this repair;
actual path/startup behavior still requires separately admitted native validation.
