# Read-only payload and retirement verification

`tools/workflow/verify_inputs.py` is a standard-library CLI, with no discovery,
execution, admission, messaging, deletion or integration capability. Adopt it only
after tested normal merge. Existing immutable guards remain authoritative for
active freezes; do not rewrite their criteria or replace their copies.

Call from the same working directory used to declare relative paths:

```bash
python3 tools/workflow/verify_inputs.py --manifest /absolute/payload.json --manifest-sha256 DECLARED_SHA256
```

The caller must independently bind the exact manifest bytes and the complete
helper closure in its preflight (`--tool`/`--tool-binding`), and perform checks
before and after execution. A hash calculated from an untrusted manifest at check
time does not establish approved criteria. Keep manifests, host paths, worker
identifiers, credentials, logs and attempt plans in ignored evidence. The helper
is a point-in-time audit, not a lock or proof against edits restored between checks.

Manifest schema (unknown fields and duplicate keys/rows/selectors fail):

```json
{
  "version": 1,
  "roots": ["payload"],
  "files": [],
  "inventory": [
    {"path": "payload", "kind": "directory"},
    {"path": "payload/runtime", "kind": "file", "sha256": "64 lowercase hex digits"},
    {"path": "payload/link", "kind": "symlink", "target": "runtime"},
    {"path": "payload/worker.jar", "kind": "zip", "entries": {
      "Worker.class": "64 lowercase hex digits"
    }}
  ]
}
```

Every root must be a real directory. Include the root itself, every descendant
directory (including empty ones), regular file and symlink. Explicit `files`
select individual regular files or symlinks outside roots. Selectors cannot
overlap. Paths use canonical spelling, with no `..` or symlink ancestors. Symlink
target text is checked without traversal; declare target files/roots separately
when their content must be protected, including external targets. Dangling links
are accepted only when explicitly declared. Special files fail.

Raw `file` rows hash every byte, including archive metadata. Only individually
named `zip` rows compare exact entry names and uncompressed SHA-256 content,
allowing ZIP timestamps/container encoding to differ. Include directory entries
if present. Duplicate/missing/extra/changed entries fail. There is no archive
ignore pattern or known-content exemption: every new JAR under a selected root
is extra, even if its bytes match a known JAR. Declare all relevant payload roots;
files outside selectors are outside the audit. Do not claim global coverage.

Retirement is an audit, never a removal operation. Supply `--retirement PATH
--retirement-sha256 SHA256` alongside the current manifest binding. Its JSON has
exactly `prior` (prior manifest path), `prior_sha256`, `current_sha256` and
`removed` (full prior inventory rows). Both manifests are hash checked. Removed
and protected current rows must exactly partition prior rows, with identical
metadata/hashes; additions require a separate newly approved inventory. Every
removed path must be absent (dangling links count as present); current selectors
must still match the full protected inventory. Prior manifests must come from
recorded approved evidence: the audit cannot establish their historical truth.

Exit 0 reports unchanged protected paths; nonzero means verification failed.
No automatic approval is offered. Explicit-path capture is documented below. Offline fixtures:
`python3 -m unittest discover -s tools/workflow/tests -p test_verify_inputs.py`.

## Capture explicitly selected symlink closures (issue 260)

`tools/workflow/capture_inputs.py` is a standard-library CLI/library for **new**
plans after normal review, full gates and merge. It never changes historical
manifests, verifier semantics, native-profile requirements or active guards.
The #257/#258 missing-intermediate-row repair is independent of this tooling.

Put a JSON array of selected canonical path strings in ignored evidence, then
choose a **new** output directory beneath `.build-cache/` (or external ignored
evidence). No root inventory, host scan, import discovery, network dependency
resolution or complete language/runtime closure is provided. Only explicitly
selected files and the symlink nodes/regular targets they reach are read:

```bash
python3 tools/workflow/capture_inputs.py --paths .build-cache/selected-paths.json --output .build-cache/input-attempt-001
python3 tools/workflow/verify_inputs.py --manifest .build-cache/input-attempt-001/manifest.json --manifest-sha256 REVIEWED_MANIFEST_SHA256
```

Run capture and verification from the same directory for relative paths. Selected
paths use the verifier's canonical spelling; relative link text (including `..`)
is preserved exactly, while target node paths are normalized only after rejecting
linked ancestors. Directory targets, special files, cycles, dangling links,
symlink ancestors and chains exceeding 40 links fail closed. Repeated selections
are deduplicated; distinct lexical aliases remain selected. All intermediate
links and final regular files become sorted explicit `files` and `inventory`
rows. Shared nodes must have identical observations. Archives receive raw-byte
hashes, without ZIP-entry normalization.

`manifest.json` uses the existing strict v1 schema unchanged. Supplemental
`receipt.json` records selected paths, the manifest SHA-256 and `metadata` rows:
the same path/kind/target-or-sha256 fields plus integer permission `mode`
(`stat.S_IMODE`) and absolute final `real_path`. A symlink's link text is preserved;
its final file's raw-byte hash is in the regular-file row, not a hash of link text.
The v1 verifier does not check permission modes or discover symlink closure:
use `capture_inputs.validate(selected, manifest, metadata)` to recheck both the
complete selected closure and supplemental metadata, followed by its built-in
tracked verifier check. The library's `capture(selected)` returns that manifest
and metadata after repeated stable observations. Bind both tracked Python files
in future frozen tool bundles; this is not a relaxation of stricter native guards.

Publication refuses an existing output path before reading inputs, then captures
and validates the complete stable input closure **before creating any output**.
Dependencies on the absent output directory or its subtree (direct paths, outside
aliases, intermediate links, or otherwise-invalid `output/../input` targets) fail
without creating evidence. No requested input is silently skipped. After capture,
exclusive directory creation with private permissions rechecks ownership: a
concurrently created output is refused without overwrite. `status.json` starts as
`capturing`, becomes `failed` on a handled failure, and becomes `captured` only
after stable capture, hash-bound manifest loading and tracked verification.
After all output writes, the unchanged tracked verifier and stable-identity checks
run again before success is returned. Input-validation failures before directory
creation leave no output; handled failures after ownership leave `failed`. A
crash may leave `capturing` or partial files: those are failed/incomplete evidence,
never a valid receipt. Unchanged inputs yield deterministic manifest/receipt
bytes. Identity/mode/size/mtime/ctime checks bracket file reads and repeated
observations, detecting observed replacements and mutations. This is a point-in-
time audit, not a lock or proof against temporary changes restored between checks;
freeze inputs against concurrent editing. Review and independently bind the
manifest before a run; a newly calculated hash is not approved policy.

Keep raw selections, captures, receipts and logs ignored. Synthetic fixtures use
only temporary files and aliases; never substitute real host inventories, private
paths, settings or credentials. Capture grants no slot, readiness, merge or
publication. Focused offline checks:

```bash
python3 -m unittest discover -s tools/workflow/tests -p test_capture_inputs.py
python3 -m unittest discover -s tools/workflow/tests -p test_verify_inputs.py
```

## Native host metadata

For the separately qualified seventh original-eleven host comparison, see
[host metadata](../../../tools/workflow/HOST_METADATA.md). Its provisional tracked
verifier requires both approved policy and legacy snapshot hashes, preserves all
eleven targets and readable non-executable Gradle, and provides no slot or runtime
approval. Keep existing feature guards and all raw/ZIP inventories unchanged until
the new verifier is fully qualified, reviewed and merged.
