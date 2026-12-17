#!/usr/bin/env python3
"""Bind a NEW source-only javac proposal to an existing manager-qualified input plan.

Never runs javac, grants a slot, reuses old output, or changes qualification.
Client/mixin/runtime/full-suite acceptance remains separate.
"""
import argparse
import hashlib
import json
from pathlib import Path
import subprocess


def sha(path):
    digest = hashlib.sha256()
    with path.open('rb') as stream:
        for block in iter(lambda: stream.read(1024 * 1024), b''):
            digest.update(block)
    return digest.hexdigest()


def bind(path):
    return {'path': str(path), 'realpath': str(path.resolve()), 'sha256': sha(path)}


def prepare(root, prior, out):
    root = root.resolve()
    out = out.resolve()
    if out.exists():
        raise ValueError('Use a new exclusive proposal; old receipts are immutable')
    if not out.is_relative_to(root / '.build-cache/issue50'):
        raise ValueError('Proposal must stay inside owned issue50 evidence')
    if subprocess.check_output(['git', 'status', '--porcelain'], cwd=root, text=True).strip():
        raise ValueError('Commit coherent source before binding the new proposal')
    old = json.loads(prior.read_text())
    cp = old['classpath_rows']
    for row in cp:
        path = Path(row['path'])
        if path.suffix != '.jar' or str(path.resolve()) != row['realpath'] or sha(path) != row['sha256']:
            raise ValueError('Previously bound classpath input changed: ' + str(path))
    roots = [root / 'java/src' / part / 'java' for part in ['main', 'test', 'gametest']]
    source = sorted(roots[0].rglob('*.java'))
    source += [roots[1] / 'com/humor4fun/livingvillages' / name
               for name in ['RancherPolicyTest.java', 'RancherIndexTest.java']]
    source += [roots[2] / 'com/humor4fun/livingvillages/RancherGameTests.java']
    if any(p.is_symlink() or not p.is_file() for p in source):
        raise ValueError('Explicit native source must be regular files')
    argv = old['argv']
    cp_at = argv.index('-classpath')
    prefix = argv[:cp_at]
    prefix[prefix.index('-sourcepath') + 1] = ':'.join(map(str, roots))
    # The fresh output directory is only a proposed path, never created here.
    argv = prefix + ['-classpath', ':'.join(row['path'] for row in cp), '-d', str(out / 'classes')] + list(map(str, source))
    javac = Path(next(value for value in argv if value.endswith('/bin/javac')))
    result = {
        'status': 'PROPOSED_NOT_ADMITTED_NOT_EXECUTED',
        'source_head': subprocess.check_output(['git', 'rev-parse', 'HEAD'], cwd=root, text=True).strip(),
        'source_tree': subprocess.check_output(['git', 'rev-parse', 'HEAD^{tree}'], cwd=root, text=True).strip(),
        'literal_base': subprocess.check_output(['git', 'rev-parse', 'origin/main'], cwd=root, text=True).strip(),
        'prior_input_plan': bind(prior), 'helper': bind(Path(__file__).resolve()),
        'cwd': str(root), 'argv': argv, 'sources': [bind(p) for p in source],
        'classpath_rows': cp, 'tools': [bind(Path('/usr/bin/time')), bind(Path('/usr/bin/timeout')), bind(javac)],
        'environment': 'NOT_SEALED: manager must bind exact environment and complete JDK/runtime/tool closure in new pre/post guards',
        'resources': old['resources'],
        'remaining_admission': ['Fresh explicit executor and slot grant for this exact head/tree/base/input/tool/runtime/environment',
                                'Qualified owned-process launcher and terminal/reaped proof; complete source/input/output/log guards',
                                'No output or passing evidence reused from aee1; no automatic retries or raised bounds'],
        'scope': 'API type-check proposal only; excludes client compile, mixin application, unit execution, native engine/GameTests and full suites',
    }
    out.mkdir(parents=True, exist_ok=False)
    plan = out / 'plan.json'
    plan.write_text(json.dumps(result, indent=2) + '\n')
    return {'plan': str(plan), 'sha256': sha(plan), 'source_count': len(source), 'jar_count': len(cp), 'executed': False}


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--prior', type=Path, required=True)
    parser.add_argument('--out', type=Path, required=True)
    args = parser.parse_args()
    print(json.dumps(prepare(Path.cwd(), args.prior.resolve(), args.out), indent=2))
