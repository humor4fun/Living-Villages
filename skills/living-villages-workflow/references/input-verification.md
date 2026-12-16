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
No inventory capture or automatic approval is offered. Offline fixtures:
`python3 -m unittest discover -s tools/workflow/tests -p test_verify_inputs.py`.
