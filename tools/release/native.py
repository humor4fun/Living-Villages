"""Bind fresh native producer outputs to their actual Gradle archive/remap tasks.

Task boundary snapshots are execution records, not a second Java compiler or a
claim that named and remapped classes are byte-identical.
"""
from __future__ import annotations
import argparse
import json
import hashlib
from pathlib import Path
import shutil
from source_seal import head_inventory
from prepare import ROOT, archive_files, git, json_bytes, require, sha256

STATE = '.build-cache/release-native'
TREES = {'generated': 'java/src/generated/resources', 'resources': 'java/build/resources/main',
         'compiler': 'java/build/classes/java/main'}


def inventory(folder):
    require(not folder.is_symlink(), 'Native input symlink: ' + str(folder))
    if not folder.exists(): return {}
    require(folder.is_dir(), 'Native tree is not a directory')
    result = {}
    for path in sorted(folder.rglob('*')):
        require(not path.is_symlink(), 'Native input symlink: ' + str(path))
        if path.is_dir(): continue
        require(path.is_file(), 'Native input is not a file')
        result[path.relative_to(folder).as_posix()] = sha256(path.read_bytes())
    return result


def read(path): return json.loads(path.read_text())
def save(path, value): path.parent.mkdir(parents=True, exist_ok=True); path.write_bytes(json_bytes(value))


def reset(root, state):
    require(not state.exists(), 'Choose a fresh native evidence state/checkout')
    # No tracked entry may be removed by the controlled output cleanup.
    tracked = git(root, 'ls-tree', '-r', '--name-only', 'HEAD', '--', 'java/build', 'java/src/generated')
    require(not tracked, 'Refuse to clean tracked native inputs')
    for relative in TREES.values():
        path = root
        for part in Path(relative).parts:
            path = path / part
            require(not path.is_symlink(), 'Native consumed input ancestor is a symlink')
    initial = {kind: inventory(root / name) for kind, name in TREES.items()}
    for name in ('java/build', 'java/src/generated'):
        directory = root / name
        require(not directory.is_symlink(), 'Refuse native cleanup symlink')
        if directory.exists(): shutil.rmtree(directory)
    save(state / 'initial.json', {'commit': git(root, 'rev-parse', 'HEAD'), 'trees': initial})


def generated(root):
    expected = read(root / 'java/build/lv-generated.json')
    require(inventory(root / TREES['generated']) == expected, 'Unknown or changed canonical generated resource')
    return expected


def authored(root, path, head):
    relative = path.resolve().relative_to(root.resolve()).as_posix()
    data = path.read_bytes()
    return relative in head and head[relative][1] == hashlib.sha1(b'blob ' + str(len(data)).encode() + b'\0' + data).hexdigest()


def compiler_inputs(root, state, sources):
    head = head_inventory(root, git(root, 'rev-parse', 'HEAD'))
    require(sources and len(sources) == len(set(sources)), 'Missing or duplicate compiler source inputs')
    for source in sources:
        path = Path(source); relative = path.resolve().relative_to(root.resolve()).as_posix()
        require(relative.startswith('java/src/main/java/') and relative.endswith('.java') and authored(root, path, head),
                'Unexpected compiler source input: ' + relative)
    save(state / 'compiler-inputs.json', {str(Path(p).resolve()): sha256(Path(p).read_bytes()) for p in sources})


def snapshot(root, state, kind, expected=None):
    if kind == 'generated': rows = generated(root)
    elif kind == 'compiler':
        require((state / 'compiler-inputs.json').is_file(), 'Missing compiler source binding')
        rows = inventory(root / TREES[kind]); require(rows, 'Missing fresh native compiler output')
    else:
        require(expected is not None, 'Missing resource CopySpec source binding')
        rows = inventory(root / TREES[kind])
        require(rows, 'Missing fresh native producer output: ' + kind)
        if expected is not None:
            require(set(rows) == set(expected), 'Unknown native resource producer output')
            require(isinstance(expected, dict), 'Missing resource CopySpec source binding')
            head = head_inventory(root, git(root, 'rev-parse', 'HEAD'))
            canonical = generated(root)
            for name, source in expected.items():
                path = Path(source); relative = path.resolve().relative_to(root.resolve()).as_posix()
                prefix = TREES['generated'] + '/'
                allowed = (relative.startswith('java/src/main/resources/') and authored(root, path, head))
                if relative.startswith(prefix):
                    allowed = canonical.get(relative[len(prefix):]) == sha256(path.read_bytes())
                require(allowed, 'Unexpected resource CopySpec input: ' + relative)
    save(state / (kind + '.json'), rows)


def check_trees(root, state):
    head = head_inventory(root, git(root, 'rev-parse', 'HEAD'))
    for name, digest in read(state / 'compiler-inputs.json').items():
        path = Path(name)
        require(authored(root, path, head) and sha256(path.read_bytes()) == digest, 'Compiler source changed after producer')
    require(generated(root) == read(state / 'generated.json'), 'Generated resources changed after producer')
    for kind in ('resources', 'compiler'):
        require(inventory(root / TREES[kind]) == read(state / (kind + '.json')), 'Native producer output changed: ' + kind)


def pins(root, paths):
    expected = {p['artifact']: p for p in read(root / 'java/licenses/interpreter-dependencies.json')['artifacts']}
    require(len(paths) == len(expected) and {Path(p).name for p in paths} == set(expected), 'Included dependency set differs from pinned manifest')
    for name in paths:
        path = Path(name); record = expected[path.name]
        require(path.is_file() and not path.is_symlink() and path.stat().st_size == record['bytes']
                and sha256(path.read_bytes()) == record['sha256'], 'Included dependency differs from pinned bytes')
    return {str(Path(p).resolve()): sha256(Path(p).read_bytes()) for p in paths}


def named_jar(root, state, jar, entries):
    check_trees(root, state)
    expected = {}
    head = head_inventory(root, git(root, 'rev-parse', 'HEAD'))
    for name, source in entries.items():
        path = Path(source).resolve(); relative = path.relative_to(root.resolve()).as_posix()
        allowed = False
        for kind in ('resources', 'compiler'):
            prefix = TREES[kind] + '/'
            if relative.startswith(prefix):
                allowed = read(state / (kind + '.json')).get(relative[len(prefix):]) == sha256(path.read_bytes())
        if relative == 'NOTICE' or relative.startswith('java/licenses/'):
            allowed = authored(root, path, head)
        require(allowed, 'Unexpected named JAR input: ' + relative)
        expected[name] = sha256(path.read_bytes())
    actual = {n: sha256(b) for n, b in archive_files(jar.read_bytes()).items()}
    manifest = actual.pop('META-INF/MANIFEST.MF', None)
    require(manifest is not None and actual == expected, 'Named JAR differs from fresh compiler/resource/license/NOTICE inputs: missing=' + str(sorted(set(expected)-set(actual))) + ', unexpected=' + str(sorted(set(actual)-set(expected))) + ', changed=' + str(sorted(n for n in set(actual)&set(expected) if actual[n] != expected[n])))
    save(state / 'named.json', {'path': str(jar.resolve()), 'sha256': sha256(jar.read_bytes())})


def nested(root, state, directory, dependencies):
    pinned = pins(root, dependencies)
    outputs = inventory(directory)
    require(len(outputs) == len(pinned) and all(n.endswith('.jar') for n in outputs), 'Unexpected included dependency producer outputs')
    save(state / 'nested.json', {'path': str(directory.resolve()), 'files': outputs, 'pinned': pinned})


def remap_inputs(root, state, input_jar, nested_files):
    check_trees(root, state)
    named = read(state / 'named.json'); included = read(state / 'nested.json')
    require(str(input_jar.resolve()) == named['path'] and sha256(input_jar.read_bytes()) == named['sha256'], 'Remapper input differs from verified named JAR')
    folder = Path(included['path'])
    require(inventory(folder) == included['files'], 'Included dependency outputs changed')
    require({str(Path(p).resolve()) for p in nested_files} == {str(folder / p) for p in included['files']}, 'Remapper included dependency inputs differ')
    require(pins(root, list(included['pinned'])) == included['pinned'], 'Pinned dependencies changed')
    save(state / 'remap-inputs.json', {'named': named, 'nested': included})


def remap_output(root, state, jar):
    require((state / 'remap-inputs.json').is_file(), 'Missing remap task input evidence')
    check_trees(root, state)
    # Loom is the transformer; bind its fresh output rather than comparing named
    # class names/bytes to intermediary namespace class names/bytes.
    archive_files(jar.read_bytes())
    save(state / 'remap.json', {'path': str(jar.resolve()), 'sha256': sha256(jar.read_bytes())})


def verify(root, state):
    initial = read(state / 'initial.json')
    require(initial['commit'] == git(root, 'rev-parse', 'HEAD'), 'Native source changed')
    check_trees(root, state)
    for kind, before in initial['trees'].items():
        after = read(state / (kind + '.json'))
        require(set(before) <= set(after), 'Unknown stale native input was present: ' + kind)
    named = read(state / 'named.json'); nested_record = read(state / 'nested.json')
    remap_inputs(root, state, Path(named['path']), [str(Path(nested_record['path']) / n) for n in nested_record['files']])
    final = read(state / 'remap.json'); jar = Path(final['path'])
    require(sha256(jar.read_bytes()) == final['sha256'], 'Final native artifact changed after remap task')
    return final


def main():
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('command', choices=['reset', 'empty', 'snapshot', 'check', 'named', 'nested', 'remap-inputs', 'remap-output', 'pins', 'compiler-inputs', 'verify'])
    p.add_argument('--root', type=Path, default=ROOT); p.add_argument('--state', default=STATE)
    p.add_argument('--kind', choices=TREES); p.add_argument('--input', type=Path); p.add_argument('--entries', type=Path)
    a = p.parse_args(); root = a.root.resolve(); state = root / a.state
    if a.command == 'reset': reset(root, state)
    elif a.command == 'empty': require(not inventory(a.input), 'Native producer output was not fresh')
    elif a.command == 'snapshot': snapshot(root, state, a.kind, read(a.entries) if a.entries else None)
    elif a.command == 'check': check_trees(root, state)
    elif a.command == 'named': named_jar(root, state, a.input, read(a.entries))
    elif a.command == 'compiler-inputs': compiler_inputs(root, state, read(a.entries))
    elif a.command == 'pins': print(json.dumps(pins(root, read(a.entries))))
    elif a.command == 'nested': nested(root, state, a.input, read(a.entries))
    elif a.command == 'remap-inputs': remap_inputs(root, state, a.input, read(a.entries))
    elif a.command == 'remap-output': remap_output(root, state, a.input)
    else:
        final = verify(root, state)
        print(json.dumps({'artifact': final, 'producerEvidence': {p.name: read(p) for p in sorted(state.glob('*.json'))}}))

if __name__ == '__main__': main()
