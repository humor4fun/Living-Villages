#!/usr/bin/env python3
"""Capture explicitly selected file/symlink closures; no runtime discovery (stdlib)."""
import argparse
import hashlib
import json
import os
from pathlib import Path
import stat

import verify_inputs as verifier

MAX_HOPS = 40


def encoded(value):
    return (json.dumps(value, sort_keys=True, indent=2) + '\n').encode()


def identity(info):
    # atime is deliberately excluded: reading bytes can update it.
    return (info.st_dev, info.st_ino, info.st_mode, info.st_size,
            info.st_mtime_ns, info.st_ctime_ns)


def observe(path):
    verifier.no_link_parents(path)
    before = path.lstat()
    mode = before.st_mode
    row = {'path': str(path)}
    if stat.S_ISLNK(mode):
        row.update(kind='symlink', target=os.readlink(path))
    elif stat.S_ISREG(mode):
        # Never follow a link swapped in between lstat and open.
        fd = os.open(path, os.O_RDONLY | os.O_NOFOLLOW | os.O_NONBLOCK)
        with os.fdopen(fd, 'rb') as stream:
            if identity(os.fstat(stream.fileno())) != identity(before):
                raise ValueError('input changed before read: ' + str(path))
            sha = hashlib.sha256()
            for block in iter(lambda: stream.read(1024 * 1024), b''):
                sha.update(block)
            if identity(os.fstat(stream.fileno())) != identity(before):
                raise ValueError('input changed during read: ' + str(path))
        row.update(kind='file', sha256=sha.hexdigest())
    else:
        raise ValueError('unsupported input type: ' + str(path))
    verifier.no_link_parents(path)
    if identity(path.lstat()) != identity(before):
        raise ValueError('input changed during capture: ' + str(path))
    return row, identity(before)


def snapshot(selected):
    if not isinstance(selected, list) or not selected:
        raise ValueError('selected paths must be a nonempty list')
    for name in selected:
        verifier.path_name(name)
    rows, identities, metadata = {}, {}, {}
    for name in sorted(set(selected)):
        path = Path(name)
        chain, seen = [], set()
        while True:
            absolute = str(path.absolute())
            if absolute in seen:
                raise ValueError('symlink cycle: ' + str(path))
            seen.add(absolute)
            row, stamp = observe(path)
            key = str(path)
            if key in rows and (rows[key] != row or identities[key] != stamp):
                raise ValueError('inconsistent duplicate input: ' + key)
            rows[key], identities[key] = row, stamp
            chain.append(key)
            if row['kind'] == 'file':
                final = str(path.absolute())
                break
            if len(chain) > MAX_HOPS:
                raise ValueError('excessive symlink chain')
            target = Path(row['target'])
            target = target if target.is_absolute() else path.parent / target
            # Reject linked ancestors before collapsing '..', which could otherwise
            # change the meaning of traversal through a directory link.
            verifier.no_link_parents(target)
            path = verifier.path_name(os.path.normpath(str(target)))
        for key in chain:
            # Strict resolution is validation only, never node discovery. It also
            # rejects nonexistent/non-directory components hidden by lexical '..'.
            if str(Path(key).resolve(strict=True)) != final:
                raise ValueError('resolved target changed: ' + key)
            detail = dict(rows[key], mode=stat.S_IMODE(identities[key][2]), real_path=final)
            if key in metadata and metadata[key] != detail:
                raise ValueError('inconsistent duplicate metadata: ' + key)
            metadata[key] = detail
    names = sorted(rows)
    manifest = {'version': 1, 'roots': [], 'files': names,
                'inventory': [rows[name] for name in names]}
    return manifest, [metadata[name] for name in names], identities


def validate(selected, manifest, metadata):
    """Check full selected closure as well as unchanged v1 verifier semantics."""
    current, details, _ = snapshot(selected)
    if current != manifest or details != metadata:
        raise ValueError('capture changed or closure/metadata incomplete')
    verifier.verify(manifest)


def _capture(selected):
    manifest, metadata, stamps = snapshot(selected)
    validate(selected, manifest, metadata)
    # Include inode/timestamp identity across passes, even for same-byte rewrites.
    current, details, after = snapshot(selected)
    if (current, details, after) != (manifest, metadata, stamps):
        raise ValueError('input changed across capture validation')
    return manifest, metadata, stamps


def capture(selected):
    """Return the v1 manifest and supplemental metadata after stable validation."""
    manifest, metadata, _ = _capture(selected)
    return manifest, metadata


def publish(selected, output):
    """Own a new directory; incomplete/failed attempts never have status captured."""
    output = Path(output)
    verifier.no_link_parents(output)
    # Refuse existing attempts before reading inputs; mkdir remains the exclusive
    # ownership check if another publisher creates this path during capture.
    if os.path.lexists(output):
        raise FileExistsError('output already exists: ' + str(output))
    # Complete the stable closure while the output is still absent. Any direct
    # input, link hop or target depending on this directory must fail here. In
    # particular, publication cannot create an input that capture then accepts.
    # snapshot's strict traversal checks also reject output/../input bypasses.
    manifest, metadata, stamps = _capture(selected)
    verifier.no_link_parents(output)
    output.mkdir(mode=0o700)  # Exclusive ownership; never overwrite an attempt.
    status = output / 'status.json'
    status.write_bytes(encoded({'status': 'capturing'}))
    try:
        data = encoded(manifest)
        manifest_path = output / 'manifest.json'
        manifest_path.write_bytes(data)
        bound = verifier.load_bound(manifest_path, verifier.digest(data))
        validate(selected, bound, metadata)
        if snapshot(selected) != (manifest, metadata, stamps):
            raise ValueError('input changed before publication')
        receipt = {'status': 'captured', 'selected': sorted(set(selected)),
                   'manifest_sha256': verifier.digest(data), 'metadata': metadata}
        (output / 'receipt.json').write_bytes(encoded(receipt))
        status.write_bytes(encoded({'status': 'captured',
                                   'manifest_sha256': verifier.digest(data)}))
        # No publication writes follow this check: successful return means the
        # completed output did not invalidate any selected input or closure node.
        verifier.verify(bound)
        if snapshot(selected) != (manifest, metadata, stamps):
            raise ValueError('input changed during publication')
        return receipt
    except Exception:
        status.write_bytes(encoded({'status': 'failed'}))
        raise


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--paths', required=True, help='JSON array of explicit canonical file paths')
    parser.add_argument('--output', required=True, help='new, exclusively owned evidence directory')
    args = parser.parse_args()
    try:
        selected = json.loads(Path(args.paths).read_bytes(), object_pairs_hook=verifier.unique_object)
        receipt = publish(selected, args.output)
        print(json.dumps({'status': receipt['status'], 'manifest_sha256': receipt['manifest_sha256']}))
    except (ValueError, OSError, TypeError, RuntimeError) as error:
        parser.exit(1, 'capture failed: ' + str(error) + '\n')


if __name__ == '__main__':
    main()
