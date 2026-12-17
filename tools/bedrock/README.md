# Issue 26 isolated Linux Bedrock observations

This tracked standard-library harness prepares a private test pack and supervises
an explicitly admitted official BDS process. It is not the paid Bedrock adapter,
a production pack, physical-client acceptance, or a slot grant. No engine has
been run to qualify these templates yet. Offline fixtures never execute BDS.

## Source-first stages and admission

1. Commit clean source. Manager separately authorizes preparation against its
   official extracted runtime and exact inventory. Preparation hashes that runtime
   without copying it; do not perform this potentially large read during an
   authoring-only grant. All new files go under ignored
   `.build-cache/issue26/bds/ATTEMPT`, with a fresh name and mode 0700.
2. Prepare **smoke** first. Its only module dependency is stable
   `@minecraft/server` `2.9.0`. It must import, emit READY, respond to console
   `scriptevent lv26:driver start` without a source entity, inspect a native item,
   emit the terminal record, and stop with an actual zero process exit. Native
   engine version must exactly match the supplied version. The manifest declares
   the stable API contract; it does not claim the runtime's resolved minor version.
3. Review `plan.json`, `plan.sha256`, network/configuration layout, exact source
   head/tree, all runtime files and host-tool hashes. Obtain a separate manager
   grant naming that exact plan hash. Execute is never implicit in preparation.
4. Only a verified same-source/runtime smoke receipt enables **native** or
   **gametest** preparation. Native runs initial observations then a clean-stop,
   waited-exit restart of the **same entire world**, checking its inventory hash
   before restart. No mixed backups, crash mode or automatic retry exists.
5. GameTest is a separate smoke/observation stage. Supply an actually qualified
   matching module version and legitimately Beta-enabled **disposable** world
   fixture, with its exact file inventory and provenance manifest. No guessed
   module version or experiment-bit editing is provided. Missing requirements
   fail preparation. A failed API/import/structure/actor call is failed evidence,
   not a request to weaken assertions or silently switch to a physical player.

Example preparation (placeholders must come from manager provisioning, not guesses):

```sh
python3 tools/bedrock/runner.py prepare --attempt smoke-UNIQUE --stage smoke \
  --engine /absolute/provisioned/extracted --version 1.26.71.1 \
  --binary-sha MANAGER_BINARY_SHA256 --readme-sha MANAGER_README_SHA256 \
  --inventory /absolute/manager-runtime-inventory.json \
  --archive /absolute/official-manager-archive.zip --archive-sha MANAGER_ARCHIVE_SHA256
```

Execution, only after manager review/grant:

```sh
python3 tools/bedrock/runner.py execute --attempt smoke-UNIQUE \
  --plan-sha EXACT_PLAN_SHA256 --admission /absolute/manager-grant.json
```

The grant schema is `{"authority":"manager","grant":"manager reference",
"plan_sha256":"exact hash"}`. The runner binds a grant; it does not authenticate
or create manager authority. For native use a new attempt, `--stage native` and
`--smoke-receipt /absolute/smoke-attempt/evidence/result.json`. GameTest also needs
`--gametest-version`, `--fixture`, `--fixture-manifest`. Fixture manifest fields:
`purpose: lv26-disposable-beta-world`, `engine_version`,
`gametest_module_version`, `files` (sorted relative path/bytes/sha256 rows), plus
operator provenance explaining legitimate activation. Never supply a user world.

## Isolation, ports, bounds and evidence

The only execution path uses installed `bwrap`: private user, network and PID
namespaces; host and engine read-only; only the owned run bind and private
`/tmp`, `/proc`, `/dev` writable. It never changes host settings/firewall. A helper
checks a different network namespace inode, only `lo`, queries and requires already-UP **private** loopback
and verifies the engine binary before exec. Failure refuses the run; there is
no host-network fallback. The root-provisioned 1.26.71.1 README/properties define
`server-ip` as TCP signaling and `server-udp-ports` for native UDP; this template
uses loopback signaling 39126, UDP39127–39128 and disables LAN visibility (whose
new default discovery is 7551). These are confined to that namespace; old
19132/19133 assumptions are not used. Qualification must confirm this exact
namespace capability/layout before native evidence is accepted.

Smoke: ninety-second phase/overall alarm plus at most thirty seconds for owned
cleanup (three10s waits), <=120s total; 2MiB log, 128MiB sampled private disk,
1200 script ticks. Native/GameTest phases: 240s, two-CPU affinity, sampled aggregate owned-group RSS <=4GiB,
8MiB console log, 256MiB sampled private disk budget, 4000 script ticks (protocol
upper bound6000). Native/GameTest CLI execution has a 540s alarm and reserves up to60s for cleanup,
within ten minutes. RSS/disk are monitored ceilings, not cgroup hard limits;
manager may require a stricter external admission envelope. No claim of kernel
memory containment is made. Limits/errors terminate evidence. Console stop must
actually exit; otherwise only this invocation's still-live Popen/process group
receives TERM/KILL and is waited. No PID-file kill, `pkill`, daemon or saved-process
control. SIGINT/TERM unwinds through owned cleanup; hard-killing the runner cannot
produce passing evidence. Logs, STARTED and separate final receipts are retained.

READY/version/namespace, each CASE_START/CASE_END, and overall END are mandatory.
Unknown methods, missing markers, duplicate cases, log truncation, native script
errors, identity mismatch and limit failures fail closed. Receipts retain exact
argv/console commands, exits, observed records, log SHA256, native version,
probe UUID, source head/tree, module declarations/method signatures, configuration
and runtime inventories, and whole-world post-exit inventories/checkpoint hashes.
Read-only asset layout is intentionally conservative: smoke must qualify it;
do not automatically widen writable mounts when the engine reports an error.

## Observations and limits

Native stage uses sealed 1/20/21/40-cell basins; named/lore/custom-property native
filled vessels; combined vs independent per-vessel storage capacity; command and
setPermutation ABA; broken lining, two sources, collision, piston and attempted
chunk unload/reload. It records available native events and actual cell states.
An unavailable event or retained chunk is an observation, not invented evidence
of absence, successful unload, or universal protection. Required API absence
fails the case. Checkpoint barrels retain **actual original** vessels using native
container movement, with a separate empty collector; JSON is diagnostic only.
Restart compares actual native contents. Never reconstruct refund items from it.

GameTest registers a headless test and spawns a SimulatedPlayer. It attempts real
native bucket face/slot actions and records returned acceptance, before/after
items, cells and actual delivered events. False acceptance is retained, not
forced into a pass. SimulatedPlayer coverage must be qualified separately and
cannot establish real-client input equivalence or Android/Xbox acceptance.
The generated empty `.mcstructure` is authored little-endian NBT; native parsing
is still unqualified until that admitted stage runs.

Observed capacity alone does not establish paid-world ownership. The full feature
still needs exact water2/lava ceil(N/20) paid custody/refund authority, independent
inventory/world barriers, owned-source/flow receipts, ABA/edit protection and
restart recovery. Legacy automatic fluid never grants invented paid credit.
Normal Linux BDS results, mock tests, Java native tests and physical clients are
separate evidence. Forced crash injection requires a future explicit grant.

Offline development (bounded, no engine/network/runtime reads):

```sh
timeout 60s python3 -m unittest discover -s tests/bedrock_harness -v
```

Primary references: [official BDS distribution](https://www.minecraft.net/en-us/download/server/bedrock),
[stable scripting versioning](https://learn.microsoft.com/en-us/minecraft/creator/documents/scripting/versioning?view=minecraft-bedrock-stable),
[GameTest Test](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server-gametest/test?view=minecraft-bedrock-experimental),
[SimulatedPlayer](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server-gametest/simulatedplayer?view=minecraft-bedrock-experimental).
Public rolling GameTest documentation does not pin a module for this engine;
installed manager README/properties/inventory remain the exact runtime inputs.

### Pinned console grammar and RSS failure policy

Protocol transport accepts raw `[LV26] {JSON object}` records and exactly
`[Scripting][warning]-[LV26] {JSON object}`, optionally preceded by
`[YYYY-MM-DD HH:MM:SS:mmm INFO] ` (fixed-width numeric date/time fields).
The additional observed millisecond/WARN `[Scripting]` wrapper is specified below.
Older finite wrapper patterns remain **unqualified candidates** until the admitted
API smoke records the actual engine format. An unexpected marker wrapper fails;
never add substring stripping or silently broaden the grammar to obtain a pass.
The namespace helper emits only raw `[LV26-NET] {JSON object}`. Each payload is
one complete JSON object with unique fields and no NaN/Infinity or trailing text.
Native/script/error signatures are rejected **before** either marker is parsed,
including error lines carrying otherwise-valid READY, case, END or namespace JSON.

RSS sampling is independent owned harness code (no implicit test-runner helper
adoption). Only ENOENT/ESRCH while reading `/proc` is benign disappearance.
Permission/IO errors, malformed counters and absent VmRSS for a live owned member
fail execution and invoke owned cleanup. An explicitly rechecked zombie/dead
member may have zero RSS. An unreadable stat also fails rather than declaring an
unknown process foreign. Focused injections distinguish denied owned status from
vanished members and verify Popen cleanup after accounting failure.

Smoke preparation also hashes the manager-provisioned archive and requires the
manager inventory's archive SHA256 to match. The frozen plan stores the exact
bwrap/native argv, archive path/size/hash and stage-specific bounds. Execute
rejects a changed archive, invocation or bounds. This is archive/runtime identity
verification, not a download, extraction or engine run.

Official ZIP inventories may include explicit trailing-slash directory rows.
Preparation accepts only safe relative directory paths with zero bytes and a
native directory mode, rejects duplicate/file-directory collisions, and verifies
the complete directory set as well as file bytes. The plan seals that directory
set and execution rechecks it. This does not weaken plain-file/symlink checks.

### Private engine mount repair and no-op admission

Create an empty owned `RUN/engine` mountpoint during preparation. After root is
read-only, bind the owned run at existing `/run` **before** binding the engine
read-only at `/run/engine`. Asset links, native binary hash/exec and library path
use `/run/engine`. Never create `/engine` on the host or widen root permissions.
`mount_argv` is shared by the engine runner and no-op probe; it refuses a missing
or nonempty private engine mountpoint. Manager prepares the next real engine
attempt in its intended host context after source review; old failures stay intact.

Only with explicit root authorization, run the tracked no-op (not a BDS grant):

```sh
python3 tools/bedrock/layout_probe.py --attempt UNIQUE
```

It creates only tiny fake-engine/sentinel files in ignored owned scratch. It uses
the same bwrap mount layout with private user/net/PID namespaces, checks actual
private loopback and PID/proc namespace identity, requires EROFS for engine/host/
original-alias writes, and verifies private run/HOME/TMP writes. Postguards check
marker/sentinels unchanged, mountpoint empty and host TMP untouched. It records
exact source/tools/argv/log hash and clean stop/wait. Bound:8s alarm+at most6s
cleanup, <=15s;128MiB inherited address-space ceiling,96MiB sampled child-group
RSS,2CPU affinity,64KiB output,2MiB private disk. A refused namespace/mount is
FAILED_OR_UNSUPPORTED with preserved evidence; no fallback or retry. The no-op
never calls `ns_exec` or BDS, accepts no real engine path and provides no native
API/gameplay/save/device acceptance. Offline tests never invoke bwrap.

### Query-only loopback verification

`ns_exec.verify_private_loopback` is shared with the full fake-engine no-op. It
requires a different parent/network inode and exactly `lo`, queries SIOCGIFFLAGS,
validates the response/interface, and requires IFF_UP. It never calls SET or
changes flags/capabilities. Returned evidence includes actual decimal/hex flags,
query/require-UP stage and `set_ioctl_called:false`. DOWN or denied/malformed/
unexpected queries fail explicitly for master decision without fallback.

Root's separate query-only diagnostic observed flags73/0x49 and UP. This corrects
the earlier interpretation: old no-ops failed at an unnecessary SET; they did
not establish missing network capability. They remain failed historical evidence.
Fresh full-no-op results and raw hashes live in the durable handoff. No API,
paid-moat, GameTest, restart or device result follows from loopback/layout checks.

### Offline disposable configuration and typed native outputs

Only this private harness uses `online-mode=false` and `allow-list=false`. Keep
its sealed empty allowlist.json, LAN disabled, loopback-only namespace, read-only host/engine and
query-only require-UP guard. This removes the documented authentication-service
requirement relevant to the failed44962 startup; it is not proof a new API smoke
will succeed. No production/server/global setting changes. File content logging
is disabled; console content logging and error-first detection remain enabled.
Preparation rejects conflicting duplicate properties and checks the effective
private settings. See [Microsoft's properties documentation](https://learn.microsoft.com/en-us/minecraft/creator/documents/bedrockserver/server-properties?view=minecraft-bedrock-stable)
and the exact shipped1.26.71.1 README/properties; unrelated old public port prose
never replaces the pinned runtime's networking layout.

Exact run-root `Dedicated_Server.txt` is typed mutable native output (the separate
64KiB packet statistics policy is specified below). It
must be absent at fresh preparation and initial execution. It must remain a
regular nonsymlink file owned by the current user, link count1, <=1MiB. The
supervisor checks type/size during execution and captures bounded SHA256/size
only after owned stop/wait. Capture rejects replacements and changing files;
absent preflight and owned-process receipts supply provenance. It is evidence,
never authored input or API success. Restart, when separately admitted, requires
the preceding exact output hash before allowing that existing output to append.

All other immutable layout files/links/directories remain sealed. There is no
`.txt` wildcard or root skip; `Other.txt`, nested Dedicated_Server.txt, a logs
folder/content log and config changes fail layout checks. Declared world,
evidence, HOME and cache mutation areas retain their previous scope. Postguards
for source/layout/host tools/full engine/archive and typed output are recorded on
failure too; a service/loader error or missing markers still fails even when its
native log is valid. Invalid/oversized/symlink/hardlink/preexisting pretend output
never authorizes execution or success. Console2MiB, native log1MiB and private
smoke disk128MiB ceilings remain separate and sampled as documented.

The explicitly admitted full fake-engine no-op writes a labelled fake file at
this exact output path and validates its capture while preserving all namespace,
RO/write-denial, private-RW and waited-cleanup assertions. No real engine is used.
All previous actual failed attempts remain immutable; manager prepares any next
real BDS UUID/world/plan in its intended context after source/probe review.

### Offline allow-list correction and sealed empty directory tree

Actual59774 startup rejected online-mode=false with allow-list=true and exited2
before READY/API. The private harness now requires **false+false** and still seals
empty allowlist.json. This actual engine observation supersedes the prior enabled-
empty-allow-list assumption; it does not establish that the next API smoke passes.
No authentication/network/capability or host setting is changed outside the run.

Preparation creates and seals exactly eight owned nonsymlink directory nodes:
`development_behavior_packs`, `development_resource_packs`,
`development_skin_packs`, `minecraftpe`, `premium_cache`, `world_templates`,
`treatments` and `treatments/treatment_packs2`. The first six and nested leaf must
be empty; treatments contains only its declared child. These are **immutable
inputs**, not optional outputs or layout exceptions. Every directory is lstat-
checked for ownership/type/exact child membership before, during and after the
owned process. Missing/nondirectory/symlink/foreign/populated nodes fail; unknown
root siblings and other source/config/link edits still fail the full layout hash.
No user/development/cache packs are loaded by creating these empty placeholders.

The full fake-engine no-op exercises these directory checks plus source, host-
tools, immutable layout, RO boundaries, private RW, loopback/PID/proc, typed log
and waited cleanup postguards. Dedicated_Server.txt keeps its separate unchanged
1MiB owned-regular/single-link/absent-preflight policy. Old59774 and earlier failed
attempts remain FAILED and untouched; manager owns a fresh intended-context plan
and separate root grant, never a retry of those attempts.

### Observed native WARN transport and exact packet statistics

Failed42613 emitted READY as exactly
`[YYYY-MM-DD HH:MM:SS:mmm WARN] [Scripting] [LV26] {JSON}`. The parser adds only
this explicit full-match alternative alongside raw records and previously
supported warning wrappers. Unknown severity/module/spacing/timestamp/prefix or
trailing/malformed JSON still fails. Native/script errors are checked first;
identity, finite JSON, phase/tick/order/status and terminal checks are unchanged.
The raw emitted READY was rejected in that old attempt; zero accepted records,
no CASE/END and clean_stop_waited=false mean **no successful API qualification**.

Only one further exact run-root name is typed mutable output:
`packet-statistics.txt`, <=64KiB, initially absent, owned regular nonsymlink and
single-link, bounded/no-follow/inode/stable capture after owned wait. It has its
own type/policy and is sealed with the existing Dedicated_Server.txt1MiB policy;
that log policy and the exact eight immutable directories are unchanged. Both
outputs are monitored within the unchanged128MiB smoke disk/2MiB console budget.
No wildcard, suffix or statistics-directory exemption. Unknown output names or
input mutations still fail layout checks. Native plain `-nan%` is raw file data,
not marker JSON; it never relaxes finite-number validation.

Tracked failed42613 fixtures cover the captured transport, a complete real owned
**offline fake process** start/OBS/end/stop sequence, both outputs together, raw
stats hash, and wrapper/error/state/type/link/owner/size/replacement negatives.
The reusable no-op creates labelled fake versions of both typed files; actual
namespace qualification and engine execution remain separately manager-authorized.
No real no-op/BDS runs occur in these offline fixture checks. Root preserves the
old failed packet/world/log and owns new preparation/qualification/grant steps.

### Qualified API lineage and next capacity / ordinary reload stages

Root's exact0dc API clone smoke qualified only stable2.9 import/console/no-actor
and native water-bucket clone on1.26.71.1. `--api-qualification` plus explicit
`--api-qualification-sha` verifies the manager qualification, its archived log,
strict markers/records/exit/postguards and water sample/clone shape. It records
old source identity separately with `new_source_requires_native_run:true` and
`minimum_engine_qualified:false`. A changed source never inherits a native pass.
The same-source `--smoke-receipt` route remains available. Failed1481 preparation
was before Popen and is not counted as another engine run.

`--stage capacity` requires no actor/Beta/world mutation from the script. It
measures actual private bundle capacity and exercises the production
`moat-vessels.js` helper with opaque native buckets, one storage item per vessel,
1/20/21/40 water/lava prices and source observations. The helper never debits,
issues empties or reconstructs JSON items. Acceptance/errors are data, not forced
proof that a bundle holds two filled buckets or that world authority exists.
Bound90s+30cleanup/4GiB/2CPU/2MiB console/128MiB disk/1200ticks.

`--stage custody-reload` is separately admitted after capacity review. It creates
14 controlled native original vessels across water/lava1/20/21/40 cost cases,
moves them into one native storage item each, stores them in a separate chunk,
then clean-stops/waits and restarts the SAME complete world checkpoint. Source,
escrow, collector and sampled world cells occupy separate chunks. It reads the
actual native nested items after reload; JSON is diagnostic and never credits
refunds. Bound120s/phase,300s alarm+60cleanup,4GiB/2CPU/8MiB console/256MiB disk.
This tests ordinary native move/writeback/reload, not arbitrary crash prefixes.

Both stages use only stable2.9 ItemStack/Container/Block/World method bodies;
GameTest/SimulatedPlayer is needed only for actual player interaction cases, with
an explicitly qualified module/Beta fixture or an actual supported player adapter.
[Primary actor docs](https://learn.microsoft.com/en-us/minecraft/creator/scriptapi/minecraft/server-gametest/simulatedplayer?view=minecraft-bedrock-experimental)
warn that simulated item-event coverage can differ. A null console actor does not
show player interactions are impossible. Exact prepared helper closure now also
includes production moat-vessels.js and moat-claims.js, copied byte-for-byte into
the isolated test pack. See the complete tracked
[next-probe plan](../../docs/implementation/ISSUE_26_NEXT_NATIVE_PROBES.json).

### One observed leading NUL before native WARN only

Failed capacity56072 stdout had exactly one byte0 at offset10697, immediately
before the native timestamped WARN/Scripting/LV26 staging-start wrapper. The
441-byte line followed a complete6710-byte capacity CASE_END; both are far below
the unchanged65536-byte line ceiling. This establishes framing bytes only, not
an emission-size threshold, script failure or multiline cause.

The parser accepts at most ONE optional leading NUL **only** before the exact
already-supported `[YYYY-MM-DD HH:MM:SS:mmm WARN] [Scripting] [LV26] {JSON}`
fullmatch. Native error detection inspects the original line first. No generic
strip/lstrip/control normalization or embedded-marker search was added. Double,
embedded/trailing NUL; NUL+raw/old/unknown wrapper; arbitrary prefixes; errors,
wrong tokens, nonfinite/duplicate/malformed JSON and invalid state/order still
fail. Supervisor raw-byte capture, caps, private namespaces and typed outputs
are unchanged. Binary captured fixtures preserve byte0 and native record bytes.
The full fake sequence is offline transport evidence only. Old56072 remains a
failed aggregate attempt, even though a dedicated-file tail exists; never splice
that tail into accepted stdout evidence. New capacity-only preparation/admission
must use a fresh source/head/world; old custody-reload1f920 remains NOT_GRANTED.

The next `custody-reload` preparation additionally requires
`--capacity-qualification PATH --capacity-qualification-sha SHA`
`--capacity-independent PATH --capacity-independent-sha SHA --capacity-log PATH`.
These bind the actual90919 limited capacity/staging qualification and replay its
raw stdout; they are checked again before/after execution. They do not qualify
new source or grant execution. The two ordinary phases inspect physical native
vessel storage and subsequent live collector extraction, not independent save or
public refund authority. See ISSUE_26_NATIVE_PROBE_PLAN.md for exact exclusions.
