# Original eleven-target Native host metadata comparison (issue 286)

`host_metadata.py` is a provisional standard-library CLI/library for the seventh
host metadata guard. Adopt only in **new** plans after own exact-source full gates,
independent review and confirmed merge. Keep active/historical feature freezes,
their qualified original command and all raw-file/ZIP guards unchanged. This
verifier neither schedules nor admits jobs, provisions caches, runs the observed
binaries, repairs permissions nor changes settings. It never chmods Gradle.

The review reference is the manager's `bakery130-native-e1a6-host-guards/plan.json`,
SHA-256 `f8172280ff26b78eb8ddbcefbb46187ff582c1fbdc01d8beebcd1969d1e19ea6`.
Its unchanged frozen0a83 comparison code has SHA-256
`e81b087b051f37ae16e2e7fcfc96def5f33a580483451b086bc65eeba80982ac`;
the full B1 legacy snapshot has SHA-256
`b1c8f042f7bd6415bda5f91b353d64bfce2297626d2c07c02e033940cdb46775`.
These are finite review data, not implementation imports or permission to execute
another worker's helper. The B1 snapshot's `proposal_only_pending_root_review`
status is retained literally as provenance; the separately approved hash/manager
decision supplies authority, never that string or this tool's PASS.

## Explicit inputs

Both paths and both **previously approved** lowercase SHA-256 values are mandatory:

```text
/PINNED/python -B /CHECKOUT/tools/workflow/host_metadata.py \
  --manifest /IGNORED/legacy-snapshot.json --manifest-sha256 APPROVED_SNAPSHOT_SHA \
  --policy /IGNORED/target-policy.json --policy-sha256 APPROVED_POLICY_SHA
```

The policy is an exact JSON object with these fields:

| Field | Contract |
| --- | --- |
| `version` | Integer `1` |
| `contract` | Literal `native-original11-v1` |
| `manifest_sha256` | Same approved snapshot hash passed on the CLI |
| `targets` | Exactly eleven `{ "name": NAME, "path": ABSOLUTE_PATH, "role": ROLE }` rows in the order below |

| Ordered name | Required role |
| --- | --- |
| env | exec |
| uname | exec |
| xargs | exec |
| echo | exec |
| sed | exec |
| tr | exec |
| bash | exec |
| python | exec |
| node | exec |
| java | exec |
| gradle | bash-readable |

The manager independently reviews all eleven path spellings against the original
qualified command before approving the policy hash. Paths are explicit policy
data, never tracked private defaults or discovery results. Unique literal absolute
paths are required; row omission, duplication, reordering, renamed roles and a
weakened exec role fail even if the remaining rows are correct. The policy's
manifest hash binds the complete original snapshot too. Merely calculating a new
hash does not authorize changed inputs. Keep policies and snapshots ignored;
never place private paths in tracked settings. No policy capture/generation
subcommand is provided.

The legacy snapshot schema is accepted directly, without normalization. Required
top-level keys are `schema_version`, `selected_count`, `rows`, `namespace`,
`effective_uid`, `effective_gid`, `capture_inputs_manifest_sha256`,
`source_freeze_sha256`, `source_plan_command`, `status`, `corrected_prior_proposal`
and `corrected_ownership_rows`. Schema version is integer 1; count is integer 11.
The provenance paths/hashes are validated as data but are **not opened**. Correction
rows contain unique selected `path` and nonempty `ownership_diff` maps of
`uid`/`gid`/`target_uid`/`target_gid` to exact `old`/`corrected` nonnegative integers.

Each metadata row has exactly `path`, `role`, `mode`, `uid`, `gid`, `kind`,
`link_target`, `realpath`, `target_mode`, `target_uid`, `target_gid`, `readable`,
`executable`, `sha256`, `current_original_assertions_pass`. Path/role order must
match policy. Unknown/missing fields, duplicate JSON keys, nonfinite JSON numbers,
wrong types (including booleans used as integers), unknown versions and malformed
hashes fail closed. Inputs must be regular files, not symlinks.

## Preserved observations and boundaries

The tool reads exactly the selected paths; it does not scan SDKs or PATH. It checks
the literal `mnt`, `pid`, `user` `/proc/self/ns` identities and effective UID/GID
against the snapshot before any target observation and again afterward. Actual
host qualification must run through `require_escalated`, with approved host
namespaces and effective UID/GID 1000 for B1. Sandbox/other-identity observations
are not a substitute, and a mismatch must stop rather than rewrite the data.

For every target, compare lstat mode/uid/gid and file/symlink kind, raw readlink
text, strict resolved path, regular referent mode/uid/gid, SHA-256 bytes and exact
readability/executability booleans. As in the original command, `os.access` uses
real IDs; the separate effective-ID comparison is preserved, not silently
replaced by `effective_ids=True`. This is the original finite endpoint/alias
contract, not a new inventory of every symlink ancestor/intermediate link or
supplementary group/ACL/namespace. Existing typed raw/link/ZIP inventories still
own their complete runtime/support closure.

Every exec role must be readable and executable. Gradle must be readable and have
the reviewed regular Gradle 8.12.1 launcher SHA-256
`294480fb29076e476edd9b940ad60ec79930863572cf3a9a99b5721e349a4f7f`.
Its executable boolean and mode are compared exactly to the snapshot: readable
**NONEXEC 0664 is valid**, because pinned Bash reads it. There is no chmod or
unknown-launcher allowance. All `current_original_assertions_pass` values must be
boolean true, as well as satisfying the actual role observation.

Policy/snapshot hashes are rechecked after observation. PASS emits all eleven
actual rows, host identity and both approved hashes; failure exits nonzero with
no PASS. No files are intentionally written, including evidence (redirect stdout
outside source). Reads may advance filesystem atimes. This is not atomic attestation
or protection against concurrent temporary changes restored between observations;
the manager must keep selected inputs unchanged during checks/jobs. It does not
claim real-ID, supplementary-group or full runtime approval beyond the original
contract. No observed executable is launched, and no Minecraft/device/Java/Gradle
execution compatibility is established by metadata comparison.

## Frozen use and complete closure

The checker implementation/import closure is this one tracked
`tools/workflow/host_metadata.py` file plus the separately approved pinned Python
interpreter/stdlib/platform support closure. It has no repository imports or
third-party packages. Workflow already freezes its tracked source; retain its
checkout path. Bind both JSON files and literal hashes in **actual** frozen argv
and immutable tool data. Binding/copying data must preserve the argv's selected
hashes; any copy is a separately explicit input, never an implicit path rewrite.
The manager remains responsible for approving the full Python/runtime closure.

Before source assets/native execution, run the existing immutable guards and the
host comparison. In the owner/manager's independent `finally` route, attempt
**each** original six runtime/raw/ZIP closing configs and the seventh host check,
even after command failure, exception or another guard failure. Record every
exit/log hash; any failed/missing guard blocks success. Do not express independent
closing checks as an `&&` chain or rely on workflow's ordinary stop-on-failure
plan for finally semantics. The checker provides no orchestration or admission.

## Bounded fixtures and qualification

```text
timeout 60 bash -c 'ulimit -v 393216; exec /PINNED/python -B -m unittest discover -s tools/workflow/tests -p test_host_metadata.py -v'
```

Fixtures use real temporary files/symlinks and permissions/hashes, mocked host
identities and a test-only synthetic Gradle template hash. No fixture executable
is launched. Tests cover byte/mode/ownership/alias/realpath/role/identity drift,
missing/duplicate/changed inputs and schemas, selected-data hash drift during
comparison, CLI exit/result behavior and nonmutation (excluding atime). Ownership
failures are expected-row mutations, not privileged chown operations. Identity,
access-denial and synthetic-template mocks are **not** an actual-host comparison.

Required qualification remains: independent source/unit review, a separately
approved finite read-only actual-host comparison of the complete B1 snapshot,
own exact-source canonical full `npm test`, approved `npm run check:source` and
applicable Python suites under a manager slot, then review/combined exact-source
gates and confirmed merge. Record source head/tree/base, runtime/input hashes,
argv, exits and raw log hashes separately. This verifier-only change needs no
Native/Java/Gradle/BDS test jobs. No slot may be inferred from static preparation,
and current feature guards stay qualified independently of this proposal.

The tracked [issue 286 preflight contract](HOST_METADATA_PREFLIGHT.md) lists the
full canonical/source-only/Python commands, host launch requirements and separate
independent closing-guard route for the concrete exact-head handoff.
