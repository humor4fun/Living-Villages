"""Bind filesystem build inputs to HEAD, independent of Git ignore/index flags."""
from __future__ import annotations
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
from prepare import require

# Output/runtime scopes, never exceptions for the same basename under packs or
# authored guide/native source. Tracked entries are still checked in all scopes.
OUTPUT_SCOPES = {
    '.git', '.build-cache', 'dist', 'node_modules', 'tools/guidebook/node_modules',
    'output/pdf', 'java/.gradle', 'java/build', 'java/run', 'java/src/generated',
    'java/logs', 'java/crash-reports', '.agents', '.codex', '.aws',
}
GENERATED_GUIDE = {
    'guidebook/index.html', 'guidebook/manifest.json', 'guidebook/print-proof.json',
    'guidebook/Living-Villages-Field-Guide.pdf', 'guidebook/assets/render-index.json',
    'guidebook/assets/render-provenance.json',
}
# These roots are recursively consumed by pack/guide/native inventories. Even an
# ignored Python cache inside them is an input, not an output allowance.
CONSUMED_ROOTS = ('packs/', 'guidebook/', 'java/src/', 'java/licenses/', 'tools/java/')


def head_inventory(root, commit):
    rows = subprocess.check_output(['git', '-C', str(root), 'ls-tree', '-rz', '--full-tree', commit])
    entries = {}
    for row in rows.split(b'\0'):
        if not row:
            continue
        metadata, name = row.split(b'\t', 1)
        mode, kind, digest = metadata.decode('ascii').split()
        require(kind == 'blob' and mode in {'100644', '100755'}, 'Unsupported source entry: ' + os.fsdecode(name))
        entries[os.fsdecode(name)] = (mode, digest)
    return entries


def generated_image(name):
    return bool(re.fullmatch(r'guidebook/assets/[a-z0-9_-]+\.png', name))


def output_scope(name):
    if name in OUTPUT_SCOPES:
        return True
    # Cache files outside recursive consumed input roots are interpreter outputs.
    if name.split('/')[-1] == '__pycache__' and not name.startswith(CONSUMED_ROOTS):
        return True
    # Root-only local credentials/settings are not inspected or build inputs.
    return '/' not in name and (name == '.env' or name.startswith('.env.')) and name != '.env.example'


def inspect_inputs(root, entries, allowed):
    """Read actual bytes/modes and enumerate extras, including ignored paths."""
    for name, (mode, digest) in entries.items():
        path = root / name
        require(not path.is_symlink(), 'Source symlink: ' + name)
        if name in allowed:
            require(not path.exists() or path.is_file(), 'Generated output is not a regular file: ' + name)
            continue
        require(path.is_file(), 'Missing source input: ' + name)
        data = path.read_bytes()
        def blob_hash(content):
            return hashlib.sha1(b'blob ' + str(len(content)).encode() + b'\0' + content).hexdigest()
        actual = blob_hash(data)
        # This repository explicitly materializes this one wrapper as CRLF.
        # Accept committed LF or the uniform declared checkout conversion only;
        # do not apply Git filters, global config, or general whitespace cleanup.
        if actual != digest and name == 'java/gradlew.bat' and '.gitattributes' in entries:
            declaration = b'java/gradlew.bat text eol=crlf'
            if declaration in (root / '.gitattributes').read_bytes().splitlines():
                normalized = data.replace(b'\r\n', b'\n')
                if b'\n' not in data.replace(b'\r\n', b''):
                    actual = blob_hash(normalized)
        require(actual == digest, 'Source input differs from HEAD: ' + name)
        executable = bool(path.stat().st_mode & 0o111)
        require(executable == (mode == '100755'), 'Source input mode differs from HEAD: ' + name)

    def walk(directory, prefix=''):
        with os.scandir(directory) as children:
            for entry in children:
                name = prefix + entry.name
                if output_scope(name) and name not in entries:
                    continue
                require(not entry.is_symlink(), 'Source symlink: ' + name)
                if entry.is_dir(follow_symlinks=False):
                    walk(Path(entry.path), name + '/')
                else:
                    require(entry.is_file(follow_symlinks=False), 'Unsupported source input: ' + name)
                    require(name in entries or name in allowed, 'Untracked or ignored source input: ' + name)
    walk(root)


def seal_inputs(root, commit, allowed=None):
    """Return the precise generated-output allowance for both endpoint checks.

    Inspect authored inputs before executing the already-sealed canonical model
    inventory. No models are exported, rendered or packaged by this observation.
    """
    root = Path(root)
    entries = head_inventory(root, commit)
    if allowed is None:
        # Defer only image candidates until their canonical keys are known.
        # Fonts, licenses, scripts and every non-generated asset are checked now.
        candidates = {n for n in entries if generated_image(n)}
        # Include on-disk candidates so genuinely new canonical art is permitted.
        assets = root / 'guidebook/assets'
        if assets.is_dir() and not assets.is_symlink():
            candidates.update('guidebook/assets/' + p.name for p in assets.iterdir()
                              if generated_image('guidebook/assets/' + p.name))
        inspect_inputs(root, entries, GENERATED_GUIDE | candidates)
        script = ("import {illustrationModels} from './tools/guidebook/data.mjs';"
                  "console.log(JSON.stringify(Array.from(illustrationModels(), m=>m.key)));")
        keys = json.loads(subprocess.check_output(['node', '--input-type=module', '-e', script], cwd=root))
        require(isinstance(keys, list) and all(isinstance(k, str) and re.fullmatch(r'[a-z0-9_-]+', k) for k in keys),
                'Unsupported canonical illustration inventory')
        allowed = GENERATED_GUIDE | {'guidebook/assets/' + key + '.png' for key in keys}
    inspect_inputs(root, entries, allowed)
    return allowed
