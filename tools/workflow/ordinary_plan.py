#!/usr/bin/env python3
"""Prepare/validate new ordinary preflight data; no execution or admission authority."""
import argparse
import json
import math
from pathlib import Path
import sys

sys.dont_write_bytecode = True
ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / 'tools/test-runner'))
import canonical_plan as canonical
import host_metadata as host
import live_admission as admission

c = canonical.c
require = c.r.require
MAX_JSON_BYTES = 8 * 1024 * 1024
WORKFLOW = 'skills/living-villages-workflow/scripts/workflow.py'
HELPERS = (*canonical.HELPERS, 'tools/test-runner/canonical_plan.py',
           'tools/workflow/ordinary_plan.py', 'tools/workflow/host_metadata.py',
           'tools/workflow/live_admission.py', 'tools/workflow/worker_control.py',
           'tools/workflow/worktree_owners.py', WORKFLOW)
FIELDS = {'version', 'cwd', 'source', 'base', 'dependencies', 'python', 'node', 'npm_cli',
          'bindings', 'runtime', 'host', 'selection', 'groups', 'run_id', 'not_before', 'limits'}
LIMITS = {'timeout', 'cleanup_timeout', 'per_stream_limit_bytes', 'total_limit_bytes'}
LIMITATION = ('Static preparation and immutable input verification only; no tests, host qualification, '
              'admission or platform acceptance.')
CLOSING_RULE = ('Owner independently attempts both frozen final guards for each actually-started phase '
                'after every outcome; no fail-fast finally workflow.')
STAGES = ('source', 'canonical', 'source-runtime-final', 'source-host-final',
          'canonical-runtime-final', 'canonical-host-final')
PYTHON_SUITES = {'tools/workflow/tests', 'skills/living-villages-workflow/tests',
                 'tools/test-runner/tests', 'tools/java/tests'}


def load(path, expected):
    """Parsed control data is bounded separately from streaming immutable bindings."""
    p = canonical.regular(str(path))
    c.inputs.sha(expected)
    with p.open('rb') as stream:
        raw = stream.read(MAX_JSON_BYTES + 1)
    require(len(raw) <= MAX_JSON_BYTES, 'Parsed JSON exceeds byte limit')
    require(c.inputs.digest(raw) == expected, 'JSON binding changed: ' + str(p))
    return json.loads(raw, object_pairs_hook=c.inputs.unique_object,
                      parse_constant=lambda value: require(False, 'Nonfinite JSON: ' + value))


def write(path, value):
    with Path(path).open('x') as stream:
        json.dump(value, stream, indent=2, sort_keys=True, allow_nan=False)
        stream.write('\n')


def ref(row):
    c.inputs.keys(row, {'path', 'sha256'})
    canonical.regular(row['path'])
    c.inputs.sha(row['sha256'])
    require(c.r.digest(row['path']) == row['sha256'], 'Changed input reference')
    return row['path'], row['sha256']


def source_check(spec):
    root = Path(spec['cwd'])
    require(root.is_absolute() and str(root.resolve()) == str(root), 'Canonical source path required')
    require(c.r.source_identity(root) == spec['source'], 'Exact clean source mismatch')
    canonical.commit(spec['base'])
    require(type(spec['dependencies']) is dict, 'Dependencies must be an object')
    for row in spec['dependencies'].values():
        canonical.commit(row)
    return root


def selection_check(spec, live):
    path, sha = ref(spec['selection'])
    selected = load(path, sha)
    admission.validate(selected)
    require(selected['kind'] == 'ordinary' and selected['worktree'] == spec['cwd'] and
            selected['head'] == spec['source']['head'] and selected['tree'] == spec['source']['tree'],
            'Wrong ordinary selection/source')
    if live:
        admission.check(selected, spec['cwd'])
    return selected


def check(spec, live=True):
    c.inputs.keys(spec, FIELDS)
    require(type(spec['version']) is int and spec['version'] == 1, 'Unsupported version')
    root = source_check(spec)
    selected = selection_check(spec, live)
    require(type(spec['bindings']) is dict and spec['bindings'], 'Explicit bindings required')
    for path, sha in spec['bindings'].items():
        canonical.regular(path)
        c.inputs.sha(sha)
        require(c.r.digest(path) == sha, 'Changed immutable binding: ' + path)
        require(Path(path).name not in {Path(x).name for x in HELPERS} or
                path in {str(root / x) for x in HELPERS}, 'Copied checkout helper')
    for key in ('python', 'node', 'npm_cli'):
        path = spec[key]
        require(spec['bindings'].get(str(canonical.regular(path))) == c.r.digest(path), 'Unbound ' + key)
    require(spec['python'] == str(Path(sys.executable).resolve()), 'Use the pinned Python interpreter')
    for key in ('runtime', 'selection'):
        path, sha = ref(spec[key])
        require(spec['bindings'].get(path) == sha, 'Unbound ' + key)
    # Bound parsing first, then delegate the original approved manifest verification.
    runtime = load(*ref(spec['runtime']))
    c.inputs.keys(runtime, {'version', 'roots', 'files', 'inventory'})
    rows = c.inputs.rows_by_path(runtime['inventory'])
    for key in ('python', 'node', 'npm_cli'):
        require(rows.get(spec[key]) == {'path': spec[key], 'kind': 'file',
                                       'sha256': spec['bindings'][spec[key]]},
                'Runtime manifest must bind pinned ' + key + ' bytes')
    c.inputs.keys(spec['host'], {'manifest', 'policy'})
    for row in spec['host'].values():
        path, sha = ref(row)
        require(spec['bindings'].get(path) == sha, 'Unbound host input')
    policy = load(*ref(spec['host']['policy']))
    snapshot = load(*ref(spec['host']['manifest']))
    host.validate_policy(policy, spec['host']['manifest']['sha256'])
    host.validate_snapshot(snapshot, policy)  # No live host observation during preparation.
    for key in ('python', 'node'):
        row = snapshot['rows'][host.TARGETS.index(key)]
        require(row['realpath'] == spec[key] and row['sha256'] == spec['bindings'][spec[key]],
                'Host policy/runtime mismatch: ' + key)
    c.inputs.keys(spec['limits'], LIMITS)
    for key, value in spec['limits'].items():
        require(type(value) in (int, float) and math.isfinite(value) and value > 0 and
                (key not in {'per_stream_limit_bytes', 'total_limit_bytes'} or type(value) is int),
                'Finite positive limits required')
    require(type(spec['groups']) is list and spec['groups'], 'Explicit source/Python groups required')
    names = set()
    for group in spec['groups']:
        c.inputs.keys(group, {'name', 'argv', 'platform'})
        require(type(group['name']) is str and group['name'] and group['name'] not in names,
                'Unique source group names required')
        names.add(group['name'])
        require(group['platform'] == 'linux-mock', 'Ordinary platform must be linux-mock')
        argv = group['argv']
        require(type(argv) is list and all(type(x) is str for x in argv), 'Invalid group argv')
        source = argv == [spec['node'], spec['npm_cli'], 'run', 'check:source']
        python = (len(argv) == 8 and argv[:6] == [spec['python'], '-B', '-m', 'unittest', 'discover', '-s']
                  and argv[6] in PYTHON_SUITES and argv[7:] == ['-v'])
        require(source or python, 'Unsupported source/Python group argv')
    require(any(g['argv'] == [spec['node'], spec['npm_cli'], 'run', 'check:source']
                for g in spec['groups']), 'Source-only group required')
    for rel in HELPERS:
        require(spec['source']['files'].get(rel) == c.r.digest(canonical.regular(str(root / rel))),
                'Untracked/changed checkout helper')
    return root, selected


def canonical_spec(spec):
    return {**{key: spec[key] for key in ('cwd', 'base', 'dependencies', 'node', 'npm_cli',
                                         'bindings', 'run_id', 'not_before')},
            **spec['limits'], 'guards': [{'manifest': spec['runtime']['path'],
                                         'sha256': spec['runtime']['sha256']}]}


def source_bindings(spec):
    root = Path(spec['cwd'])
    return {**spec['bindings'], **{str(root / rel): sha for rel, sha in spec['source']['files'].items()}}


def command(name, argv):
    return {'name': name, 'argv': argv, 'platform': 'linux-mock'}


def observer(spec, argv, output, bindings):
    return dict(argv=argv, cwd=spec['cwd'], output=str(output), bindings=bindings,
                node=spec['node'], **spec['limits'], rss_limit_mib=None, measure_rss=False)


def freeze(spec, output, name, plan, inputs):
    """Reuse workflow snapshots, with explicit reference-only immutable inputs."""
    w = canonical.workflow_module()
    plan_path = output / (name + '-plan.json')
    write(plan_path, plan)
    args = argparse.Namespace(root=spec['cwd'], state=str(output / name), plan=str(plan_path),
        base=spec['base']['ref'], dependency=[k + '=' + v['ref'] for k, v in spec['dependencies'].items()],
        tool=[], tool_root=None, tool_binding=None, runtime=[], input=sorted(set(inputs)),
        admission_selection=spec['selection']['path'] if name in ('source', 'canonical') else None,
        admission_selection_sha256=spec['selection']['sha256'] if name in ('source', 'canonical') else None)
    w.freeze(args)
    return output / name / 'freeze.json'


def prepare(spec_path, spec_sha, output):
    spec = load(spec_path, spec_sha)
    root, selected = check(spec)
    require(str(root) == str(ROOT), 'Run the reviewed adapter from the selected checkout')
    output = Path(output).absolute()
    c.inputs.no_link_parents(output)
    require(output == output.resolve() and not output.is_symlink(), 'Canonical output required')
    canonical.workflow_module().stable_state(root, output)
    # Never reuse, overwrite or remove a partial or historical preparation.
    output.mkdir(exist_ok=False)
    write(output / 'spec.json', spec)
    sealed_spec = output / 'spec.json'
    common = source_bindings(spec)
    common[str(sealed_spec)] = c.r.digest(sealed_spec)
    result = canonical.prepare(canonical_spec(spec), output / 'npm')
    canonical_path = Path(result['plan'])
    common[str(canonical_path)] = result['plan_sha256']
    npm_plan = load(output / 'npm/workflow-plan.json', result['workflow_plan_sha256'])
    # The full primary command set is sealed before any closing configuration.
    primary = output / 'primary.json'
    write(primary, {'source': spec['groups'], 'canonical': npm_plan})
    common[str(primary)] = c.r.digest(primary)
    plans = {'canonical': npm_plan, 'source': []}
    configs = []
    for index, group in enumerate(spec['groups']):
        path = output / ('source-' + str(index) + '.json')
        write(path, observer(spec, group['argv'], output / ('source-result-' + str(index)), common))
        configs.append(path)
        plans['source'].append(command(group['name'], [spec['python'], str(root / 'tools/test-runner/observe.py'),
                                                       '--plan', str(path)]))
    runtime = [spec['python'], '-B', str(root / 'tools/workflow/verify_inputs.py'),
               '--manifest', spec['runtime']['path'], '--manifest-sha256', spec['runtime']['sha256']]
    host_argv = [spec['python'], '-B', str(root / 'tools/workflow/host_metadata.py'),
                '--manifest', spec['host']['manifest']['path'], '--manifest-sha256', spec['host']['manifest']['sha256'],
                '--policy', spec['host']['policy']['path'], '--policy-sha256', spec['host']['policy']['sha256']]
    # Each of the four closers has its own observer output and its own freeze.
    closing_bindings = {**common, **{str(path): c.r.digest(path) for path in configs}}
    for phase in ('source', 'canonical'):
        for kind, argv in (('runtime', runtime), ('host', host_argv)):
            name = phase + '-' + kind + '-final'
            path = output / (name + '.json')
            write(path, observer(spec, argv, output / (name + '-result'), closing_bindings))
            configs.append(path)
            plans[name] = [command(name, [spec['python'], str(root / 'tools/test-runner/observe.py'), '--plan', str(path)])]
    paths = [*common, *map(str, configs)]
    freezes = {}
    for name in STAGES:
        path = freeze(spec, output, name, plans[name], paths)
        freezes[name] = {'path': str(path), 'sha256': c.r.digest(path)}
    commands = handoff_commands(spec, output, selected, plans)
    handoff = {'version': 1, 'spec': {'path': str(sealed_spec), 'sha256': c.r.digest(sealed_spec)},
               'original_spec': {'path': str(spec_path), 'sha256': spec_sha},
               'primary': {'path': str(primary), 'sha256': c.r.digest(primary)},
               'freezes': freezes, 'owner': {key: selected[key] for key in
                   ('worker', 'owner_thread_id', 'execution_owner', 'worktree')},
               'commands': commands, 'limitations': LIMITATION, 'closing_rule': CLOSING_RULE}
    path = output / 'handoff.json'
    write(path, handoff)
    return validate(path, c.r.digest(path))


def handoff_commands(spec, output, selected, plans):
    prefix = [spec['python'], '-B', str(Path(spec['cwd']) / WORKFLOW)]
    return {**{name: prefix + ['run', '--state', str(output / name), '--slot-grant', selected['grant'],
                               '--admission-selection', spec['selection']['path'],
                               '--admission-selection-sha256', spec['selection']['sha256']]
               for name in ('source', 'canonical')},
            **{name: plans[name][0]['argv'] for name in STAGES if name.endswith('-final')}}


def validate(handoff_path, handoff_sha):
    h = load(handoff_path, handoff_sha)
    c.inputs.keys(h, {'version', 'spec', 'original_spec', 'primary', 'freezes', 'owner', 'commands', 'limitations', 'closing_rule'})
    require(type(h['version']) is int and h['version'] == 1, 'Invalid handoff version')
    spec = load(*ref(h['spec']))
    root, selected = check(spec)
    require(h['owner'] == {key: selected[key] for key in ('worker', 'owner_thread_id', 'execution_owner', 'worktree')},
            'Wrong closing owner')
    require(load(*ref(h['original_spec'])) == spec, 'Original/sealed specification mismatch')
    primary = load(*ref(h['primary']))
    c.inputs.keys(primary, {'source', 'canonical'})
    require(primary['source'] == spec['groups'], 'Changed source primary plan')
    require(set(h['freezes']) == set(STAGES), 'Missing/extra independently frozen stage')
    output = Path(handoff_path).parent
    cp_path = output / 'npm/canonical.json'
    expected_plan = {**canonical_spec(spec), 'source': spec['source'],
                     'inventory': c.r.inventory(root, root / 'tests/inventory.json')}
    expected_plan['bindings'] = {**spec['bindings'], **{str(root / rel): c.r.digest(root / rel) for rel in canonical.HELPERS}}
    require(load(cp_path, c.r.digest(cp_path)) == expected_plan, 'Manual/changed canonical substitute')
    cp_commands = load(output / 'npm/workflow-plan.json', c.r.digest(output / 'npm/workflow-plan.json'))
    require(primary['canonical'] == cp_commands, 'Changed canonical primary plan')
    common = {**source_bindings(spec), h['spec']['path']: h['spec']['sha256'],
              str(cp_path): c.r.digest(cp_path), h['primary']['path']: h['primary']['sha256']}
    require(h['limitations'] == LIMITATION and h['closing_rule'] == CLOSING_RULE, 'Changed boundary contract')
    actual_plans = {}
    outputs = set()
    frozen_paths = set()
    for name in STAGES:
        path, sha = ref(h['freezes'][name])
        require(path == str(output / name / 'freeze.json') and path not in frozen_paths,
                'Duplicate/wrong freeze path')
        frozen_paths.add(path)
        f = load(path, sha)
        require(canonical.workflow_module().unchanged(f), 'Changed workflow freeze')
        require(f['root'] == spec['cwd'] and f['head_at_freeze'] == spec['source']['head'] and
                f['head_tree_at_freeze'] == spec['source']['tree'] and f['base_ref'] == spec['base']['ref'] and
                f['dependency_refs'] == {k: v['ref'] for k, v in spec['dependencies'].items()}, 'Wrong frozen source')
        actual_plans[name] = f['plan']
        require(not f['tool_bundle'], 'Copied checkout/data closure unsupported')
        for p, expected in common.items():
            require(f['tools_sha256'].get(p) == expected, 'Incomplete immutable freeze closure: ' + p)
        if name == 'canonical':
            require(f['plan'] == primary['canonical'], 'Wrong actual canonical commands')
            canonical.validate(path, sha)  # Actual merged capture/verify argv/config check.
            continue
        expected_groups = spec['groups'] if name == 'source' else [None]
        require(len(f['plan']) == len(expected_groups), 'Missing/extra actual observer')
        for index, (cmd, group) in enumerate(zip(f['plan'], expected_groups)):
            config_path = output / ('source-' + str(index) + '.json' if group else name + '.json')
            require(cmd == command(group['name'] if group else name,
                    [spec['python'], str(root / 'tools/test-runner/observe.py'), '--plan', str(config_path)]),
                    'Wrong actual observer argv')
            require(f['tools_sha256'].get(str(config_path)) == c.r.digest(config_path), 'Unbound actual observer config')
            config = load(config_path, f['tools_sha256'][str(config_path)])
            if group:
                argv = group['argv']
                result_path = output / ('source-result-' + str(index))
            elif '-runtime-' in name:
                argv = [spec['python'], '-B', str(root / 'tools/workflow/verify_inputs.py'), '--manifest',
                        spec['runtime']['path'], '--manifest-sha256', spec['runtime']['sha256']]
                result_path = output / (name + '-result')
            else:
                argv = [spec['python'], '-B', str(root / 'tools/workflow/host_metadata.py'), '--manifest',
                        spec['host']['manifest']['path'], '--manifest-sha256', spec['host']['manifest']['sha256'],
                        '--policy', spec['host']['policy']['path'], '--policy-sha256', spec['host']['policy']['sha256']]
                result_path = output / (name + '-result')
            bound = common if group else {**common, **{str(output / ('source-' + str(i) + '.json')):
                    c.r.digest(output / ('source-' + str(i) + '.json')) for i in range(len(spec['groups']))}}
            require(config == observer(spec, argv, result_path, bound), 'Changed nested argv/configuration/bindings')
            require(str(result_path) not in outputs and not result_path.exists(), 'Duplicate/stale observer output')
            outputs.add(str(result_path))
    require(h['commands'] == handoff_commands(spec, output, selected, actual_plans), 'Changed handoff commands')
    return {'status': 'static_validated', 'head': spec['source']['head'], 'tree': spec['source']['tree'],
            'base': spec['base'], 'dependencies': spec['dependencies'], 'owner': h['owner'],
            'handoff': str(handoff_path), 'handoff_sha256': handoff_sha, 'freezes': h['freezes'], 'commands': h['commands'],
            'limitations': h['limitations'], 'closing_rule': h['closing_rule']}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    sub = parser.add_subparsers(dest='action', required=True)
    p = sub.add_parser('prepare')
    p.add_argument('--spec', required=True)
    p.add_argument('--spec-sha256', required=True)
    p.add_argument('--output', required=True)
    p = sub.add_parser('validate')
    p.add_argument('--handoff', required=True)
    p.add_argument('--handoff-sha256', required=True)
    args = parser.parse_args()
    try:
        result = (prepare(args.spec, args.spec_sha256, args.output) if args.action == 'prepare'
                  else validate(args.handoff, args.handoff_sha256))
        print(json.dumps(result, sort_keys=True))
        return 0
    except Exception as error:
        print('FAIL CLOSED: ' + str(error), file=sys.stderr)
        return 1


if __name__ == '__main__':
    sys.exit(main())
