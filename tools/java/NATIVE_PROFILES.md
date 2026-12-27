# Independent native preparation (issue 257)

This is a first source implementation for **new plans only**. It has offline
fixture evidence, not clean-home resolver/help/Gradle/native/concurrency evidence.
Do not adopt it into active or historical plans. Do not use held issue221 inputs,
the manager's live P cache, or any other active mutable profile as a provider.
Nothing here grants slots or increases capacity. Full npm/source/native gates,
independent source review and master admission remain required before adoption.
Guide/PDF/release generation remains paused.

`native-profile.py prepare` reads a hash-bound configuration, verifies reviewed
input manifests with tracked `verify_inputs.py`, freezes a clean committed
source identity with `runner.source_identity`, copies **only Git-tracked regular
source files**, copies individually named read-only raw provider files, creates
private command aliases and writes a new plan exclusively. It does not resolve,
extract archives, invoke runtime help, execute Gradle/Java, run a server, reserve
a slot, edit Git, or write a management registry. It never copies an input tree
or cache, and never hard-links mutable data. Incomplete/missing providers fail;
there is no network fallback. A fresh resolver is separate master-authorized work.

Source, config, plan and mutable paths are absolute canonical spellings, with no
symlink leaves or ancestors. Read-only input inventories may declare leaf links
as described below; their parents still cannot be links. The nine
mutable directory paths below must be new, disjoint from each other, the source,
config, plan and protected inputs. Two preparations therefore cannot reuse a
profile path: exclusive directory creation fails. There is no profile-discovery
scan or management-state inference. This cannot stop an unrelated legacy process
from deliberately choosing the same path later; the master must review ownership.
No concurrent edits of immutable providers are permitted. Endpoint hash guards
cannot detect edits restored between observations.

## Configuration and preparation

Store host-specific configuration/plans outside tracked source, in new ignored
per-attempt evidence. Supply exactly the following keys (the example paths and
hashes are placeholders, never defaults or approved inputs):

```json
{
  "version": 1,
  "source": "/work/owned-clean-checkout",
  "base": "LITERAL_40_CHARACTER_MAIN_COMMIT_SHA",
  "paths": {
    "project": "/profiles/new-attempt/project",
    "gradle_home": "/profiles/new-attempt/gradle-home",
    "project_cache": "/profiles/new-attempt/project-cache",
    "build": "/profiles/new-attempt/build",
    "world": "/profiles/new-attempt/game-world",
    "reports": "/profiles/new-attempt/reports",
    "temp": "/profiles/new-attempt/temp",
    "home": "/profiles/new-attempt/home",
    "bin": "/profiles/new-attempt/bin"
  },
  "guards": [{"manifest": "/approved/raw-inputs.json", "sha256": "APPROVED_SHA256"}],
  "commands": {
    "bash": "/approved/commands/bash",
    "node": "/approved/commands/node",
    "python3": "/approved/python/bin/python3.11"
  },
  "jdk": "/approved/jdk-21",
  "gradle": "/approved/gradle-8.12.1/bin/gradle",
  "seeds": [{"input": "/approved/raw/dependency.jar", "destination": "caches/REVIEWED_RELATIVE_LOCATION/dependency.jar"}],
  "limits": {"timeout": 1800, "cleanup_timeout": 30, "per_stream_limit_bytes": 16777216, "total_limit_bytes": 33554432}
}
```

The plan output parent is a separate, explicit preparation precondition. Before
invoking `prepare`, the admitted owner must provision the **new approved evidence
parent**, then seal/check that it is a real directory owned by the invoking UID,
with mode `0700` and writable/searchable access. `prepare` never creates or changes
that parent. An absent/non-directory/linked/foreign-owned/non-private parent or
existing plan causes a clear rejection before any profile target is reserved or
copied. The encoded output name/path must also fit the parent filesystem limits. The plan itself stays exclusive (`open('x')`); no overwrite or retry is
permitted. Keep the parent outside the nine mutable directories, source, config
and protected inputs as required by the existing namespace checks. The helper
rechecks parent identity and permissions before final publication; no concurrent
parent/path edits are allowed. Later disk/I/O failures are not transactional and
retain that attempt's partial outputs for inspection, not reuse.

This contract repairs the final3 missing-parent failure after copying. Do not
create its missing `e257f`, repair/reuse/delete its partial `q257f`, or alter its
failed evidence. A subsequent attempt requires fresh absent profile/plan paths,
a separately approved **pre-existing** private evidence parent, new source/config/
runtime/tool bindings and a fresh manager grant. Copy success proves no Java,
test, endpoint or parallel-profile acceptance.

Use manifests described in [input verification](../../skills/living-villages-workflow/references/input-verification.md).
Review the independently approved manifest hashes before preparation. They must
bind **complete** JDK 21 and Gradle 8.12.1 directory trees, Python interpreter and
stdlib/modules, Node, shell, external commands and their loader/shared-library
closure, native payloads, dependency metadata and all provider bytes. JDK and
Gradle require recursive directory selectors, not a handpicked entrypoint row.
Other runtime/library completeness is a review declaration, not an automatic
import/dependency discovery claim. Raw runtime/command files must have `file` rows;
ZIP-only entry inventories do not bind the executable/container bytes. Declare
symlink referent bytes separately. Java's entrypoint and configured command
entrypoints use real regular-file paths; private aliases are created by preparation.

`commands` is the entire child PATH allowlist: add individually pinned regular
executables used by the pinned Gradle shell script (e.g. dirname, uname, xargs,
sed, grep and any other required command) and repository subprocesses. The minimal
schema example is **not a qualified shell closure**. Do not add `/usr/bin` or a
live tool directory to PATH. No inherited Java/Gradle/Node/Python injection options
or environment variables enter the observed command. The execute launcher must
itself use the configured real Python executable. Bind its complete support
runtime in the guards and the outer workflow. Fixed LANG is C.UTF-8; qualify that
locale on the intended host. Shell/tool versions and executable modes need master
review; preparation deliberately does not execute version/help probes.

Read-only input selectors use their verified inventory types. A declared leaf
link is accepted only after all guard manifests pass: its literal link text must
match, each intermediate leaf link must itself have a verified row, and its final
regular referent must have an explicit raw file hash (a directory referent needs
a complete recursively verified inventory). Both lexical link and declared target
paths are protected from mutable-output and plan-output overlap. A separately
hash-bound guard may declare the target. Missing/dangling/cyclic/unrecognized or
changed links/targets fail before output reservation. Only already verified link
text is normalized to find the next explicitly declared row; unknown aliases and
linked parents are never silently resolved. This does not permit links for source,
config, plans, mutable outputs, command entrypoints or raw seed providers, and
retains existing raw-provider read-only mode checks. No host filename is exempt.

This repairs the safe Q50146 preparation failure: the old plan-output collision
loop treated a verified read-only leaf selector as an output path and rejected it.
Old failed evidence and empty exclusive output parents must remain unchanged.
Use a new source/config/freeze/absent destination and master grant; previous-base
fixture/runtime guard results do not pass the new source automatically.

Seeds are explicit `input` → relative `caches/...` files. Providers must be
read-only by mode, hash-bound regular raw files staged separately by their owner.
A read-only bit alone proves neither provenance nor an approved provider. There
is no archive extraction, Maven layout inference, lock-file copy or live-cache
cloning. The new Gradle user home contains only the declared raw seed copies.
An offline cache miss is a failed qualification, never permission to enable
network or copy the manager cache. Empty seeds are valid for plan review, not
proof the command can resolve offline.

```text
PINNED_PYTHON -B tools/java/native-profile.py prepare --config CONFIG --config-sha256 APPROVED_HASH --plan NEW_PLAN
PINNED_PYTHON -B tools/java/native-profile.py verify --plan NEW_PLAN --plan-sha256 REVIEWED_PLAN_HASH
```

Preparation requires a clean committed source checkout and literal base commit.
It records head/tree/all tracked hashes, all registered GameTests and all unit
sources with `@Test` annotations using the tracked conservative required-case
extractor. Unsupported test syntax fails closed. Source/tool versions and provider
pins belong in source review; hashes cannot establish their suitability by themselves.
The copied project has no Git administrative state. This avoids writing generated
catalog/build files into the source checkout while retaining the complete relative
repository layout required by `exportCatalog` and other Gradle tasks.

## Admission, execution and verification

After source review, obtain a **separate master grant** for clean-home preparation,
help/control/native qualification. First qualify with the current profile
quiescent. Only a fresh explicit resource grant may authorize a later concurrency
trial. Directory separation alone is not endpoint or capacity evidence.

For a newly admitted attempt, use the tracked workflow `freeze/run/verify/report`
from the source checkout. Freeze literal base/dependency refs, the new plan/config
and every guard manifest using `--tool` and the declared runtime closure; keep all
plan files in place because their absolute paths are hash-bound. The source
snapshot binds the reusable helper closure (`native-profile.py`, `gradle.sh`,
`verify-required-cases.py`, `observe.py`, `runner.py`, `verify_inputs.py` and Gradle
configuration). Run reusable helpers from this reviewed tracked checkout; do not
adopt copied legacy cache-only executables or private setup wrappers for new plans.
Bind external config/manifest/data through the explicit workflow tool closure,
keeping their referenced immutable inputs available and unchanged. For new ordinary
npm plans use the merged `canonical_plan.py` preparation/actual-argv validation
instructions in [CANONICAL.md](../test-runner/CANONICAL.md). Do not rewrite an
existing freeze to add these commands or replace historical helpers.

The workflow command array contains an explicit invocation:

```text
PINNED_PYTHON -B tools/java/native-profile.py execute --plan NEW_PLAN --plan-sha256 REVIEWED_PLAN_HASH --admission-reference MASTER_GRANT_REFERENCE
```

Use workflow's ordinary `--slot-grant` only after the actual grant. The execute
reference is recorded evidence, **not a grant validator**. The workflow and master
own admission. Preparation and read-only verify require no slot. Execute checks
source/config/runtime and the entire prepared mutable inventory before launch;
extra init scripts, replaced aliases, shared inodes or changed seeds fail. It
never resumes a prior capture or trusts a saved PID. A profile is one attempt.

The child uses the tracked Gradle entrypoint with explicit project/cache/home/JDK/
temp/build/world/report paths, `--offline --no-daemon --max-workers=1`, Java
auto-download/detection disabled, and the ordinary `check` task. The profile Gradle
properties relocate build, GameTest run directory and server/unit reports, and
explicitly pass private temp/home properties into unit and GameTest JVMs; ordinary
zero-argument defaults remain compatible. The quarry report gate receives the
actual report path. Loom treats its run directory as project-relative, so the
Gradle adapter converts an admitted absolute world directory with
`project.relativePath(file(path))` before passing it to Loom. Native qualification
must inspect the actual owned GameTest JVM working directory and require it to
match the requested directory; independent directory names alone do not prove it. Other mechanic-specific gates still require their existing
explicit admitted workflow commands; generic case accounting does not replace
them. Neither `check` nor its existing task dependencies are weakened.

`observe.py` supplies bounded private-pipe logs, invocation-owned process-group
completion/cleanup, EOF/descendant checks, deadlines, exit and raw log hashes.
Capture is unprofiled; there is no RSS/lease/speedup claim. After observation,
source/config/input/alias guards run again; mutable links/shared inodes fail.
The raw receipt remains in `reports/capture` on any failure. Successful execution
writes an exclusive raw XML report inventory and runs `verify-required-cases.py`
logic against all source-derived server/unit identities and the observer's actual
start time. Missing/stale/extra/failed/skipped cases fail. `verified.json` includes
the admission reference; the outer frozen workflow binds exact argv/exits/logs and
source/dependency/tool/runtime provenance. Preserve this evidence independently;
preparation output is never a native pass.

## Endpoint investigation and qualification boundary

The repository pins Fabric API `0.116.1+1.21.1`. Its
[exact source commit](https://github.com/FabricMC/fabric/tree/86bd77d5e16d5fa8905468f8a943e2a6ad4dac7a/fabric-gametest-api-v1/src/main/java/net/fabricmc/fabric)
was inspected for this implementation:

- `mixin/gametest/server/MainMixin.java` redirects after level-storage/resource-pack
  creation and cancels ordinary dedicated-server startup.
- `impl/gametest/FabricGameTestHelper.java` constructs vanilla `TestServer` with
  the storage session and source test functions; its report property matches the
  repository's existing configuration.
- `mixin/gametest/TestServerMixin.java` changes `isDedicated` for command registration;
  it does not establish TCP endpoint behavior or configure a port.

This proves a headless TestServer startup path, **not absence of every endpoint**.
Vanilla TestServer, Loom/debugger/Gradle sockets, port binding and shutdown still
need actual pinned-runtime observation in separately admitted qualification. The
plan explicitly says `UNQUALIFIED`. No `--port`, Gradle test-port property or other
unsupported server option is invented. If observation finds a shared endpoint,
concurrency remains blocked until a reviewed supported isolation mechanism is
implemented and tested. Do not infer a concurrency pass from independent worlds.

## Native control fixture prerequisite

PR258 includes the reviewed fixture-only prerequisite from commit
`c66dd6397c8c21d8012b19621e3152113827b024` for repeatable native qualification.
The HostileSites reward fixture pins head/body yaw and pitch, checks the exact
resolved actor and all six actual blocked ray candidates, then clears the actual
candidate while retaining pending-to-placed, durable receipt and exact foreign
inventory assertions. Random mock-player head yaw must not invalidate the control.
No Public production feature or core parity change is included; no cases are
removed or assertions relaxed. The prerequisite's independent review and separate
Public server result do not establish a native pass for this tooling head. Use new
source/config bindings and a fresh separately admitted qualification attempt.

The Baker policy control now requests its native chunk tickets first, waits for all
nine original ticking/future-readiness checks, and only then constructs physical
participants and spawns the original worker. The existing 160-tick readiness bound,
400-tick case bound and service/custody assertions remain unchanged. Failure
summaries fit Fabric's native writable-book reporting; complete JSON, original
exception text and stack are retained separately before cleanup. A registered
native codec regression covers an oversized original failure and exact round-trip
of its bounded report. These controls require fresh exact-head native qualification;
fixture edits and earlier passes are not readiness evidence.

The Pantry control likewise waits for all eighteen requested chunks to satisfy its
existing native ticking/future checks before writing its physical floor, stores,
stations and beds or spawning staff. Its 180-tick readiness bound and all service,
physical-custody and lifecycle assertions remain unchanged. A bounded failure
caption reports the chunk/entity-index phase and actual readiness counts; it does
not substitute those observations for a passing scenario. Cold-profile and paired
native qualification must pass on the repaired source.

The Storekeeper production control likewise delays its physical floor, barrels and
bed until all twelve original requested border chunks satisfy both native ticking
and ticking-future checks. It no longer performs synchronous central-chunk/block
setup before that pipeline advances. The 160-tick readiness deadline, 400-tick
case limit, same live UUID checks, complete service/custody assertions and owned
ticket restoration are unchanged. A failed pre-spawn readiness attempt remains
failed evidence; only fresh complete native qualification can establish the repair.

The Hostile Sites spawn-prefix control establishes an actual tracked native camp
founder and independently reads its saved entity bytes before injecting either
original fault. Its chunk-centered, unpublished setup prevents an ordinary town
tick from racing fixture admission. Recovery is then observed across native ticks
with all original reserved-UUID/staging/durable-state and single-actor assertions,
plus direct saved-UUID and original-founder checks. A dedicated fixture batch and
owned cleanup isolate its physical camp and fault hook. The original
[100-tick default](https://maven.fabricmc.net/docs/yarn-1.21.1%2Bbuild.3/net/minecraft/test/GameTest.html#tickLimit())
is explicit and unchanged, and all 370 identities remain required. Production
region reads still fail closed on incomplete bytes. After-terminal world reads
are diagnostic evidence, never a retroactive passing test result.

## Failure and cleanup

Preparation reserves output directories exclusively. On a partial failure it
retains only that attempt's newly created files for owner inspection; it never
removes existing directories or retries in place. Remove only the explicit owned
paths after the master/owner has confirmed no live descendants and retained logs,
receipts and hashes. There is intentionally no recursive cleanup command and no
signal operation based on persisted PID data. A hard-killed observer is interrupted/
unknown evidence; inspect its live ownership before any cleanup. Do not remove
providers, another profile, active/historical evidence or held inputs.

Bounded offline fixtures (Git scratch repositories and inert runtime bytes only):

```text
python3 -B -m unittest discover -s tools/java/tests -p test_native_profiles.py
```

They prove preparation/guard rejection behavior, not shell closure, resolution,
native gameplay, endpoint isolation, concurrency, speedup or platform acceptance.

New configs may optionally include `jvm_caps` with exactly `launcher`, `driver`,
`unit`, and `server` integer MiB values in 32..65536. This derives only fixed
launcher/driver options and typed Gradle unit/server properties. The typed launcher
sets both `java.io.tmpdir` and `user.home` before Gradle starts; environment `HOME`
alone does not set Java's home property. Cap-less v1
configs retain their existing argv/env. Typed plans record requested caps and
approved Java/JDK paths; report-contract drift fails verification. Effective
runtime propagation remains UNOBSERVED, including driver user.home, until actual
admitted evidence exists. No arbitrary JVM flags, user supplied environment
options or init scripts are enabled. Shared observer preflight validates typed actual files,
directories and bindings before any capture reservation or runtime launch.

Typed plans also derive one fixed `JAVA_TOOL_OPTIONS` value containing only
`-Duser.home=HOME` and `-Djava.io.tmpdir=TMPDIR`. Those values come from the
already validated private directories; there is no user-supplied options or
environment override field. The inherited environment is still cleared. Legacy
plans without `jvm_caps` retain their previous argv and environment.

Gradle 8.12.1 builds daemon startup arguments from its immutable-property subset,
which excludes `user.home` ([pinned implementation](https://github.com/gradle/gradle/blob/v8.12.1/platforms/core-runtime/client-services/src/main/java/org/gradle/launcher/daemon/configuration/DaemonParameters.java)).
A launcher property can therefore become visible only after daemon startup.
The fixed environment uses the [Java 21 JVM creation option mechanism](https://docs.oracle.com/en/java/javase/21/docs/specs/jvmti.html#tooloptions)
so a nested driver requests its private home before Gradle initializes it.
This is a requested contract, not effective-runtime proof: require separately
admitted cold-start control and early plus build-time observations, then the full
own and combined gates. Never retry the old plan or waive a wrong-home sample.


### Explicit cold-start control

The opt-in `nativeProfileControl` Gradle task requires the existing profile
HOME/temp properties and fixed startup environment. It prints an actual driver
PID, home, temp, JDK and maximum heap, then rejects a path/environment mismatch.
It does not compile, run unit/server tests or join the default `check` dependency
chain. It allocates no slot and provides no full-suite success evidence.
A manager must freeze and admit its literal offline invocation separately, retain
early same-PID JVM observations and its task-time raw output, and run every
independent closing guard. Use a new control profile; do not execute or reseal the
full prepared plan after control has changed that profile's mutable inventory.
Prepare a different fresh profile for full qualification. Runtime snapshots are
observations, not a host-wide isolation or speedup claim.
