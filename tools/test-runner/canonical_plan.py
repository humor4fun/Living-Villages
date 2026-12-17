#!/usr/bin/env python3
"""Prepare new canonical plans and statically check frozen workflow argv; no admission."""
import argparse
import importlib.util
import json
import math
from pathlib import Path
import re
import sys
import time

sys.dont_write_bytecode = True
import canonical as c

HELPERS = ('tools/test-runner/canonical.py', 'tools/test-runner/observe.py',
           'tools/test-runner/runner.py', 'tools/workflow/verify_inputs.py')
DERIVED = {'source', 'inventory'}
FIELDS = {'cwd', 'source', 'base', 'dependencies', 'guards', 'inventory', 'node', 'npm_cli',
          'run_id', 'not_before', 'timeout', 'cleanup_timeout', 'per_stream_limit_bytes',
          'total_limit_bytes', 'bindings'}


def regular(value):
    p = c.inputs.path_name(value)
    c.inputs.no_link_parents(p)
    c.r.require(p.is_absolute() and p.is_file() and not p.is_symlink(), 'Nonregular absolute input: ' + value)
    return p


def commit(row):
    c.inputs.keys(row, ['ref', 'commit'])
    c.r.require(isinstance(row['ref'], str) and re.fullmatch('[0-9a-f]{40}', row['ref']) and
                row['ref'] == row['commit'], 'Use literal base/dependency commits')


def check(plan, path=None, sha=None):
    """Read-only checks; never invoke an interpreter, npm, or a test command."""
    c.inputs.keys(plan, FIELDS)
    root = Path(plan['cwd'])
    c.r.require(root.is_absolute() and str(root.resolve()) == str(root), 'Noncanonical checkout')
    commit(plan['base'])
    c.r.require(isinstance(plan['dependencies'], dict), 'Invalid dependencies')
    for label, row in plan['dependencies'].items():
        c.r.require(isinstance(label, str) and bool(label), 'Invalid dependency label')
        commit(row)
    c.r.require(isinstance(plan['guards'], list) and plan['guards'], 'Explicit approved guards required')
    seen = set()
    for row in plan['guards']:
        c.inputs.keys(row, ['manifest', 'sha256'])
        regular(row['manifest'])
        c.inputs.sha(row['sha256'])
        c.r.require(row['manifest'] not in seen, 'Duplicate guard')
        seen.add(row['manifest'])
    c.r.require(isinstance(plan['bindings'], dict), 'Invalid bindings')
    for p, h in plan['bindings'].items():
        regular(p)
        c.inputs.sha(h)
        c.r.require(c.r.digest(p) == h, 'Changed input: ' + p)
    expected = {str(root / rel) for rel in HELPERS}
    for rel in HELPERS:
        p = str(root / rel)
        c.r.require(plan['source']['files'].get(rel) == plan['bindings'].get(p) == c.r.digest(regular(p)),
                    'Unbound/changed checkout helper: ' + rel)
    # Even identical copies have different __file__ and import semantics.
    for p in plan['bindings']:
        c.r.require(Path(p).name not in {Path(x).name for x in HELPERS} or p in expected,
                    'Conflicting copied helper: ' + p)
    for key in ('node', 'npm_cli'):
        regular(plan[key])
        c.r.require(plan[key] in plan['bindings'], 'Unbound runtime: ' + key)
    for row in plan['guards']:
        c.r.require(plan['bindings'].get(row['manifest']) == row['sha256'], 'Unbound guard manifest')
    for key in ('not_before', 'timeout', 'cleanup_timeout'):
        v = plan[key]
        c.r.require(type(v) in (float, int) and math.isfinite(v) and v > 0, 'Invalid ' + key)
    c.r.require(plan['not_before'] <= time.time() and isinstance(plan['run_id'], str) and plan['run_id'],
                'Invalid freshness binding')
    for key in ('per_stream_limit_bytes', 'total_limit_bytes'):
        c.r.require(type(plan[key]) is int and plan[key] > 0, 'Invalid ' + key)
    c.r.require(str(Path(c.shutil.which('node') or '').resolve()) == plan['node'], 'npm script Node/PATH mismatch')
    c.guard(plan)
    if path is not None:
        regular(str(path))
        c.r.require(c.r.digest(path) == sha, 'Plan hash mismatch')
    return plan


def prepare(spec, output):
    c.inputs.keys(spec, FIELDS - DERIVED)
    plan = dict(spec)
    root = Path(spec['cwd'])
    plan['source'] = c.r.source_identity(root)
    plan['inventory'] = c.r.inventory(root, root / 'tests/inventory.json')
    plan['bindings'] = dict(spec['bindings'])
    for rel in HELPERS:
        p = str(root / rel)
        h = c.r.digest(regular(p))
        c.r.require(p not in plan['bindings'] or plan['bindings'][p] == h, 'Conflicting helper binding')
        plan['bindings'][p] = h
    check(plan)
    output = Path(output).absolute()
    c.inputs.no_link_parents(output)
    c.r.require(output == output.resolve() and not output.is_symlink(), 'Noncanonical/symlink output')
    workflow_module().stable_state(root, output)
    # Reserve the whole output set exclusively; partial failures are not reusable.
    output.mkdir(parents=False, exist_ok=False)
    path = output / 'canonical.json'
    with path.open('x') as f:
        json.dump(plan, f, indent=2); f.write('\n')
    sha = c.r.digest(path)
    argv = [str(Path(sys.executable).resolve()), str(root / HELPERS[0])]
    tail = ['--plan', str(path.resolve()), '--plan-sha256', sha, '--output', str((output / 'capture').resolve())]
    commands = [{'name': action, 'argv': argv + [action] + tail, 'platform': 'linux-mock'}
                for action in ('capture', 'verify')]
    with (output / 'workflow-plan.json').open('x') as f:
        json.dump(commands, f, indent=2); f.write('\n')
    return {'plan': str(path.resolve()), 'plan_sha256': sha,
            'workflow_plan_sha256': c.r.digest(output / 'workflow-plan.json'),
            'source': plan['source'], 'base': plan['base'], 'dependencies': plan['dependencies']}


def workflow_module():
    path = Path(__file__).resolve().parents[2] / 'skills/living-villages-workflow/scripts/workflow.py'
    spec = importlib.util.spec_from_file_location('canonical_plan_workflow', path)
    module = importlib.util.module_from_spec(spec)
    spec.loader.exec_module(module)
    return module


def validate(freeze_path, freeze_sha):
    """Inspect the exact post-rewrite workflow freeze, including copied config bytes."""
    frozen = c.load(regular(str(freeze_path)), freeze_sha)
    w = workflow_module()
    c.r.require(w.unchanged(frozen), 'Workflow freeze changed')
    root = Path(frozen['root'])
    helpers = {str(root / p) for p in HELPERS}
    copied = {}
    for row in (frozen.get('tool_bundle') or {}).get('closure', []):
        c.r.require(row['original'] not in copied, 'Duplicate copied tool')
        c.r.require(row['original'] not in helpers and Path(row['original']).name not in
                    {Path(p).name for p in HELPERS}, 'Copied checkout helper in workflow closure')
        copied[row['original']] = str(Path(frozen['bundle_directory']) / row['path'])
    commands = frozen['plan']
    c.r.require(len(commands) == 2, 'Expected capture then verify only')
    identity = None
    for command, action in zip(commands, ('capture', 'verify')):
        argv = command['argv']
        c.r.require(len(argv) == 9 and argv[1:3] == [str(root / HELPERS[0]), action] and
                    argv[3::2] == ['--plan', '--plan-sha256', '--output'], 'Wrong actual canonical argv/helper')
        python = regular(argv[0])
        c.r.require(str(python.resolve()) == frozen['environment']['python_path'] and
                    frozen['tools_sha256'].get(str(python)) == c.r.digest(python), 'Unbound Python interpreter')
        path, sha, output = argv[4], argv[6], argv[8]
        c.inputs.sha(sha)
        plan = check(c.load(regular(path), sha), path, sha)
        c.r.require(plan['cwd'] == str(root) and plan['source']['head'] == frozen['head_at_freeze'] and
                    plan['source']['tree'] == frozen['head_tree_at_freeze'] and
                    plan['base']['ref'] == frozen['base_ref'] and
                    {k: v['ref'] for k, v in plan['dependencies'].items()} == frozen['dependency_refs'],
                    'Canonical/workflow source/base/dependency mismatch')
        # Config must be bound directly or through the explicit frozen immutable bundle.
        c.r.require(frozen['tools_sha256'].get(path) == sha, 'Unbound actual config')
        runtimes = {row['path']: row['sha256'] for row in frozen['environment']['runtimes'].values()}
        for p, h in plan['bindings'].items():
            if p in helpers:
                continue  # Already bound to exact tracked source by check() and workflow snapshot.
            actual = copied.get(p, p)
            c.r.require((frozen['tools_sha256'].get(actual) == h or runtimes.get(p) == h) and
                        c.r.digest(regular(actual)) == h,
                        'Incomplete workflow binding closure: ' + p)
        c.inputs.no_link_parents(Path(output))
        c.r.require(Path(output).is_absolute() and Path(output) == Path(output).resolve() and
                    not Path(output).exists(), 'Capture output must be fresh and canonical')
        w.stable_state(root, Path(output))
        current = (path, sha, output)
        c.r.require(identity is None or identity == current, 'Capture/verify config or output mismatch')
        identity = current
    return {'status': 'static_validated', 'freeze_sha256': freeze_sha,
            'plan_sha256': identity[1], 'head': frozen['head_at_freeze'],
            'tree': frozen['head_tree_at_freeze'], 'admission': 'external; no tests executed'}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='action', required=True)
    p = sub.add_parser('prepare')
    p.add_argument('--spec', type=Path, required=True)
    p.add_argument('--spec-sha256', required=True)
    p.add_argument('--output', type=Path, required=True)
    p = sub.add_parser('validate')
    p.add_argument('--freeze', type=Path, required=True)
    p.add_argument('--freeze-sha256', required=True)
    args = parser.parse_args()
    try:
        result = (prepare(c.load(args.spec, args.spec_sha256), args.output) if args.action == 'prepare'
                  else validate(args.freeze, args.freeze_sha256))
        if args.action == 'prepare':
            result['spec_sha256'] = args.spec_sha256
        print(json.dumps(result, sort_keys=True))
        return 0
    except Exception as exc:
        print('FAIL CLOSED: ' + str(exc), file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())
