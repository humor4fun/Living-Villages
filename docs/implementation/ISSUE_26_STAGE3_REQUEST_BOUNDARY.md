# Issue26 stage3: public request boundary and receipt repair

This is an incremental **source** stage. Both-edition issue26 remains incomplete,
PR236 stays draft and every new-head executable gate is NOT_RUN. No native engine,
Node test/syntax check, Java compilation, source suite, runtime preparation or
artifact job is authorized by the stage3 source grant.

## Actual call paths

`main.js` creates `createMoatRequests` from the live save, actual world entity
lookup, loaded block reads and current script tick. The existing friendly moat
plaque opens `showMoatControls`. `installMoatCommands` handles only
`living_villages:moat` events with an actual engine-provided source player;
console/null actors are ignored. Messages select actions, completed-building
indices and explicit collector coordinates. They cannot supply owner IDs, item
payloads, paid flags or publication receipts. Unrelated service/UI event order,
free clinic access, default/Tailor/Clerk custody and player storage remain intact.

Every request re-resolves the saved village and original completed building,
checks actual live player lookup, Overworld, distance, friendly faction and saved
claim origin, and serializes reentrant access by basin and live requester.
Assigned living builder identity, type, range and pending construction are checked
before inspecting paid requests. There is no cross-tick lock or unattended paid
job here. Missing staff does not block a free unpaid dry response.

Supplies come from the caller's original player inventory, **not** an assumed
public-chest owner. The read-only native survey counts eligible per-vessel bundles
without native cloning, marker writes, movement or ItemStack serialization. Loose
buckets, extra bundle contents and any unfinished/unknown receipt are ineligible.
Water needs exactly two filled originals; lava ceil(N/20), including40→2. These
prices are acceptance targets; the controls do not debit them in this increment.

Collector approval is a bounded, expiring, one-use **live consent** from that
actual player for that saved basin and accessible separate27-slot chest/barrel.
The loaded native handle, type, source separation and standing space are checked
again. No double chest, unloaded/aliased endpoint, other player, stale building,
clock rollback or controller reload can reuse the approval. It is not a durable
endpoint-incarnation proof or exclusive chest property claim. Native wrapper
identity/lifetime needs direct player qualification; strict equality can refuse
conservatively and is never promoted to an ABA guarantee. Approvals expire after
1200 ticks and do not lock ordinary storage. A fully inspected paid request consumes
consent even when the final capability boundary refuses. Forget removes only this
player's live consent; no custody/legacy record or item is removed.

The native command help example uses `/scriptevent living_villages:moat list`:
Bedrock requires a nonempty message. The explicit `list` alias reaches the same
read-only list as an internal empty message; existing empty-message callers remain
compatible. Parser and runtime regressions are authored; new-head gates are unrun.

The public coordinator imports only the native inventory helper's **read-only
survey**. There is no payment prepare/stage/retain/return call in its path. It
refuses before payment because checked participant/world publication, complete
external-edit ownership and native-flow containment are unproved. All original
vessels remain carried, zero empty buckets are issued and zero refund credit is
created. Dry returns a free unpaid no-op, preserves uncredited/player/outside
fluid and blocks, and cannot reinterpret a recognized unknown/newer paid record
as free drainage/refund. This is not the full dry/fill/refund service.

## Concrete receipt defect repaired

`readReceipt` formerly spread parsed receipt properties **after** the actual raw
string. A forged JSON member named `raw` could replace the bytes used in exact
canonical-receipt comparison and conceal a changed participant. Actual raw bytes
now win after the spread. The regression tags/retains real mock-native packages,
forges another source plus the old canonical string, and requires both inspection
and return to fail before movement. Null intent slots also reject before resolving
native inventories. No legacy record or original item is rewritten on rejection.

## What the audited829 observations establish

Root authority audit SHA256
`9a34ae2857d4976552ac2631e6c4bdfbe00987d682e62b1ac909d70581e91e47`
qualifies only that exact source's diagnostic observations on Linux BDS1.26.71.1:

* `save query` returned with successCount0. It is not a checked durability barrier.
* Command/script water→air→water ended at identical state with none of the nine
  listed signals observed. State equality cannot prove unmodified ownership.
* Breaking lining let water/lava reach sampled outside cells for1/20/21/40-cell
  basins, again without those listed events. A snapshot is not containment.

These facts establish neither universal API impossibility nor equivalence to
player interaction hooks. Historical generic smoke, private capacity, staging
and all failures remain unchanged and source-bound; they are not new-head service,
minimum-version, Android/Xbox or physical-client acceptance.

## Authored case inventory and requested focused stage

Preserve the seven original moat-focused files and assertions. Request a NEW
exact-committed-head ordinary grant for those files plus `moat-requests.test.js`
and `moat-runtime.test.js`, serial only, and five separate syntax checks for
`main.js`, `moat-controls.js`, `moat-native-payments.js`, `moat-requests.js` and
`moat-runtime.js`. Source-derived expected cases: native-payments21, UI7,
requests21, runtime5, controls15, vessels21, commission5, barriers4,
native-probe5:104 total. These are authored expectations, not runtime results.
Use root's current pinned runtime/host checks, <=60s/384MiB per focused primary,
Node heap256MiB, independent final guards and immutable source. No execution or
runtime-input traversal is authorized by this document.

New boundary cases cover all eight water/lava price rows, opaque native items,
loose/reserved/extra contents, actual player versus spoof/null actors, stale save,
foreign faction/dimension/distance, other-player consent, expiry/clock rollback,
reload/replaced/invalid/double/aliased stores, standing space, exact blocked-cell
coordinates, missing staff/supplies/empty slots, unpaid legacy dry, unknown paid
records, reentrant requests, strict command grammar, queued runtime failures,
async UI revalidation and actionable error display. No mock claims durability.

## Next separately admitted native observation

Keep `moat-payment-reload.json` as the next candidate: source→escrow movement,
actual collector→independent recipient collection, retained originals across one
ordinary whole-world stop/wait/checkpoint/restart, metadata and missing-original
refusal. Its native-helper hash is rebound to this repaired source. It is NOT a
prepared/sealed plan, admitted execution or public debit/refund qualification.
The cases and1200-tick limit are unchanged; the existing native fixture-area
helper must query the persisted area on restart and refuse missing/wrong identity.

Require fresh exact-head generic source certificate and fresh native preparation
admission if the runner requires them. Bind new UUID/world, actual source/helper/
manifest/runtime/engine/support/host closure, literal seven before and seven
independent after guards, source-specific generic lineage and actual whole-world
checkpoint identity. Keep2CPU/4GiB sampled/90s phase/240s overall/2MiB native logs/
128MiB disk/10s owned stop, private loopback-only user/net/PID namespace and
readonly host/engine. No mixed backup images, forced crash, save hold/resume,
GameTest/Beta version guesses, device equivalence or second restart is implied.
The root must review and separately grant preparation and execution.

This probe answers whether the *real repaired inventory helper* preserves the
observed native originals through ordinary source/escrow/collector/recipient and
reload transitions. It cannot establish independent participant crash ordering,
complete external-write generation or pre-flow containment. A further player
probe needs an explicitly supported actual actor, precise native method/API
closure and separate admission; a null console actor is not a substitute.

## Full-scope remaining work

Bedrock still needs checked independently serialized source/world/collector/
recipient authority, original native custody as actual public payment, durable
owned source/flow/prior-state receipts, interference/ABA revocation, native flow
containment, safe blocked/unloaded handling, resumable fill/owned-only dry/refund,
multiplayer and restart/failure recovery with at-most-once original returns.
Large lava costs exceeding one player inventory or one27-slot collector still
need a checked multi-store design; this boundary cannot pay those costs.
Neither snapshots nor command return values close those requirements. Original
legacy automatic fills have no invented paid credit. No permanent lock, invented
callback, reconstructed item, synthetic backup proof or refusal-only rollout
completes issue26.

Java retains its production candidate, dedicated custody/world/journal adapters,
independent palette codec fix, flow/ABA hooks and authored recovery/IO GameTests.
Compilation/unit/server and own+combined source gates remain unrun on the current
candidate. Geometry, appearance IDs, UUIDs, main unions and old pending saves are
unchanged in stage3. Root reviews the new coherent source and admits the next
exact-head source/focused/native stages; readiness and merge remain withheld.
